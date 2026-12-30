// tts_mic_mixer 단독 테스트. 실행: webrtc-patch/tests/run.sh
#include "modules/audio_device/tts_mic_mixer.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <memory>
#include <random>
#include <thread>
#include <vector>

using webrtc::TtsMicMixer;
using webrtc::TtsPcmRing;
using Pcm = std::vector<int16_t>;

#define CHECK(condition)                                              \
  do {                                                                \
    if (!(condition)) {                                               \
      std::printf("실패 %s:%d: %s\n", __FILE__, __LINE__, #condition); \
      std::exit(1);                                                   \
    }                                                                 \
  } while (0)

namespace {

// 수정 전 audio_device_buffer.cc의 믹싱 코드(모노 비교용).
struct LegacyMixer {
  float tts_envelope = 0.0f, hp_prev_x = 0.0f, hp_prev_y = 0.0f;

  void Process(Pcm& rec, const Pcm& tts, int sample_rate) {
    if (!tts.empty()) {
      const float env_step = 1.0f / static_cast<float>(sample_rate / 200);
      const float dt = 1.0f / static_cast<float>(sample_rate);
      const float rc = 1.0f / (2.0f * 3.14159265f * 70.0f);
      const float hp_alpha = rc / (rc + dt);
      for (size_t i = 0; i < tts.size(); ++i) {
        tts_envelope = std::min(tts_envelope + env_step, 1.0f);
        const float tts_term =
            static_cast<float>(tts[i]) * 0.92f * tts_envelope;
        const float mic_gain = 1.0f - (1.0f - 0.28f) * tts_envelope;
        const float pre_hp = static_cast<float>(rec[i]) * mic_gain + tts_term;
        float mixed = hp_alpha * (hp_prev_y + pre_hp - hp_prev_x);
        hp_prev_x = pre_hp;
        hp_prev_y = mixed;
        if (mixed > 27000.0f) {
          mixed = 27000.0f + (mixed - 27000.0f) * 0.2f;
        } else if (mixed < -27000.0f) {
          mixed = -27000.0f + (mixed + 27000.0f) * 0.2f;
        }
        rec[i] = static_cast<int16_t>(std::clamp(mixed, -32768.0f, 32767.0f));
      }
    } else if (tts_envelope > 0.0f) {
      tts_envelope -= 0.1f;
      if (tts_envelope < 0.0f) {
        tts_envelope = hp_prev_x = hp_prev_y = 0.0f;
      }
    }
  }
};

struct Rig {
  std::unique_ptr<TtsPcmRing> ring = std::make_unique<TtsPcmRing>();
  TtsMicMixer mixer{*ring};
  int rate;
  size_t channels;

  explicit Rig(int rate = 48000, size_t channels = 1)
      : rate(rate), channels(channels) {}
  size_t frames() const { return static_cast<size_t>(rate / 100); }
  size_t samples() const { return frames() * channels; }
  void Push(const Pcm& pcm) { CHECK(ring->Push(pcm.data(), pcm.size()) == pcm.size()); }
  Pcm Run(Pcm mic, bool muted) {
    mixer.Process(mic.data(), mic.size() / channels, channels,
                  static_cast<uint32_t>(rate), muted);
    return mic;
  }
};

Pcm Noise(size_t count, int amplitude, unsigned seed) {
  std::mt19937 rng(seed);
  std::uniform_int_distribution<int> dist(-amplitude, amplitude);
  Pcm pcm(count);
  for (auto& s : pcm) s = static_cast<int16_t>(dist(rng));
  return pcm;
}

Pcm Constant(size_t count, int value) {
  return Pcm(count, static_cast<int16_t>(value));
}

bool AllZero(const Pcm& pcm) {
  return std::all_of(pcm.begin(), pcm.end(), [](int16_t s) { return s == 0; });
}

int MaxStep(const Pcm& pcm) {
  int max_step = 0;
  for (size_t i = 1; i < pcm.size(); ++i) {
    max_step = std::max(max_step, std::abs(pcm[i] - pcm[i - 1]));
  }
  return max_step;
}

void TestPassthrough(int rate, size_t channels) {
  Rig rig(rate, channels);
  for (unsigned i = 0; i < 20; ++i) {
    const Pcm mic = Noise(rig.samples(), 32767, i);
    CHECK(rig.Run(mic, false) == mic);
  }
}

// 음소거로 시작하면 첫 샘플부터 마이크 성분이 없어야 한다.
void TestMutedFromStart(int rate, size_t channels) {
  Rig a(rate, channels), b(rate, channels);
  for (unsigned i = 0; i < 20; ++i) {
    CHECK(AllZero(a.Run(Noise(a.samples(), 32767, i), true)));
  }
  // TTS가 있으면 마이크 입력이 무엇이든 결과가 같아야 한다.
  b.Run(Pcm(b.samples()), true);
  bool heard = false;
  for (unsigned i = 0; i < 60; ++i) {
    if (i < 30) {
      const size_t count = i % 7 == 3 ? a.samples() / 2 / channels * channels : a.samples();
      const Pcm tts = Noise(count, 20000, 100 + i);
      a.Push(tts);
      b.Push(tts);
    }
    const Pcm with_mic = a.Run(Noise(a.samples(), 32767, 200 + i), true);
    CHECK(with_mic == b.Run(Pcm(b.samples()), true));
    heard |= !AllZero(with_mic);
    if (i >= 45) CHECK(AllZero(with_mic));
  }
  CHECK(heard);
}

void TestMuteFade(int rate, size_t channels) {
  Rig rig(rate, channels);
  const Pcm mic = Constant(rig.samples(), 20000);
  rig.Run(mic, false);
  Pcm out = rig.Run(mic, true);
  const Pcm second = rig.Run(mic, true);
  out.insert(out.end(), second.begin(), second.end());
  size_t last = 0;
  for (size_t i = 0; i < out.size(); ++i) {
    if (out[i] != 0) last = i / channels;
  }
  // 10ms 안에 사라지고 급격한 변화가 없다.
  CHECK(last >= rig.frames() * 9 / 10 && last <= rig.frames() + 1);
  for (size_t f = 1; f < out.size() / channels; ++f) {
    const int step = out[(f - 1) * channels] - out[f * channels];
    CHECK(step >= 0 && step <= 20000 / static_cast<int>(rig.frames()) + 2);
  }
  CHECK(AllZero(rig.Run(mic, true)));
  // 해제도 10ms 페이드 후 원본과 같아진다.
  out = rig.Run(mic, false);
  CHECK(std::abs(out[0]) <= 20000 / static_cast<int>(rig.frames()) + 2);
  rig.Run(mic, false);
  CHECK(rig.Run(mic, false) == mic);
}

// TTS가 이어지는 중 음소거하면 페이드 뒤에는 TTS만 남는다.
void TestMuteDuringTts() {
  Rig a, b;
  for (unsigned i = 0; i < 40; ++i) {
    const Pcm tts = Noise(a.samples(), 15000, i);
    a.Push(tts);
    b.Push(tts);
    const Pcm out = a.Run(Noise(a.samples(), 20000, 500 + i), i >= 10);
    const Pcm tts_only = b.Run(Pcm(b.samples()), true);
    // 10ms 페이드 뒤 필터에 남은 값(시정수 2.3ms)이 사라지면 같아진다.
    if (i >= 25) CHECK(out == tts_only);
  }
}

// 새 통화가 음소거로 시작하면 이전 통화의 열린 상태가 이어지지 않는다.
void TestReset() {
  Rig rig;
  rig.Push(Noise(rig.samples() + 100, 20000, 1));
  rig.Run(Noise(rig.samples(), 20000, 2), false);
  rig.ring->Clear();
  rig.mixer.Reset();
  CHECK(AllZero(rig.Run(Noise(rig.samples(), 32767, 3), true)));
  rig.mixer.Reset();
  const Pcm mic = Noise(rig.samples(), 32767, 4);
  CHECK(rig.Run(mic, false) == mic);
}

void TestMatchesLegacy(int rate) {
  Rig rig(rate);
  LegacyMixer legacy;
  for (unsigned i = 0; i < 100; ++i) {
    const Pcm mic = Noise(rig.samples(), 32767, i);
    const Pcm tts = i < 5 ? Pcm() : Noise(rig.samples(), 32767, 1000 + i);
    Pcm expected = mic;
    legacy.Process(expected, tts, rate);
    if (!tts.empty()) rig.Push(tts);
    CHECK(rig.Run(mic, false) == expected);
  }
  // 프레임 중간에 끝나면 TTS 구간까지는 같고, 그 뒤 100ms만 다르다.
  const size_t half = rig.samples() / 2;
  const Pcm tts = Noise(half, 20000, 7);
  const Pcm mic = Noise(rig.samples(), 20000, 8);
  Pcm expected = mic;
  legacy.Process(expected, tts, rate);
  rig.Push(tts);
  const Pcm out = rig.Run(mic, false);
  CHECK(std::equal(out.begin(), out.begin() + static_cast<long>(half), expected.begin()));
  for (unsigned i = 0; i < 11; ++i) rig.Run(mic, false);
  CHECK(rig.Run(mic, false) == mic);
}

void TestTtsEndsMidFrame() {
  // 낮은 음을 마이크로 넣고 무음 TTS가 프레임 중간에 끝나는 경우의 최대 변화량.
  Rig rig;
  LegacyMixer legacy;
  Pcm out, old;
  size_t phase = 0;
  for (int i = 0; i < 30; ++i) {
    Pcm mic(rig.samples());
    for (auto& s : mic) {
      s = static_cast<int16_t>(20000 * std::sin(2 * 3.14159265 * 200 * static_cast<double>(phase++) / 48000));
    }
    const Pcm tts(i < 10 ? 480u : i == 10 ? 137u : 0u, 0);
    if (!tts.empty()) rig.Push(tts);
    const Pcm result = rig.Run(mic, false);
    out.insert(out.end(), result.begin(), result.end());
    legacy.Process(mic, tts, 48000);
    old.insert(old.end(), mic.begin(), mic.end());
  }
  std::printf("  프레임 중간 종료 최대 변화량: 기존 %d, 수정 %d\n", MaxStep(old), MaxStep(out));
  CHECK(MaxStep(out) < 600);
  CHECK(MaxStep(old) > 3000);
}

void TestStereo() {
  // 채널별 결과가 같은 입력의 모노 결과와 같아야 한다.
  Rig stereo(48000, 2), left, right;
  for (unsigned i = 0; i < 60; ++i) {
    const Pcm ml = Noise(480, 30000, i), mr = Noise(480, 3000, 100 + i);
    const size_t n = i == 30 ? 101 : i < 30 ? 480 : 0;
    const Pcm tl = Noise(n, 25000, 200 + i), tr = Noise(n, 500, 300 + i);
    Pcm mic(960), tts(n * 2);
    for (size_t f = 0; f < 480; ++f) mic[2 * f] = ml[f], mic[2 * f + 1] = mr[f];
    for (size_t f = 0; f < n; ++f) tts[2 * f] = tl[f], tts[2 * f + 1] = tr[f];
    stereo.Push(tts), left.Push(tl), right.Push(tr);
    const bool muted = i >= 15 && i < 40;
    const Pcm out = stereo.Run(mic, muted);
    const Pcm ol = left.Run(ml, muted), orr = right.Run(mr, muted);
    for (size_t f = 0; f < 480; ++f) CHECK(out[2 * f] == ol[f] && out[2 * f + 1] == orr[f]);
  }
}

void TestUnexpectedFormat() {
  Rig rig;
  Pcm pcm = Constant(30, 1000);
  rig.mixer.Process(pcm.data(), 10, 3, 48000, true);
  CHECK(AllZero(pcm));
  pcm = Constant(1920, 1000);  // 한 번에 처리하는 크기보다 긴 입력
  rig.mixer.Reset();
  rig.mixer.Process(pcm.data(), 1920, 1, 0, true);
  CHECK(AllZero(pcm));
  rig.mixer.Process(nullptr, 0, 0, 0, true);
}

void TestRing() {
  auto ring = std::make_unique<TtsPcmRing>();
  Pcm out(TtsPcmRing::kCapacity + 10);
  CHECK(ring->Pop(out.data(), 480, 1) == 0);
  // 끝을 넘어가는 위치에서도 순서가 유지된다.
  int16_t next_in = 0, next_out = 0;
  for (int i = 0; i < 1000; ++i) {
    Pcm in(959);
    for (auto& s : in) s = next_in++;
    CHECK(ring->Push(in.data(), in.size()) == in.size());
    CHECK(ring->Available() == in.size());
    CHECK(ring->Pop(out.data(), 2000, 1) == in.size());
    for (size_t k = 0; k < in.size(); ++k) CHECK(out[k] == next_out++);
  }
  // 가득 차면 뒤쪽을 버리고 앞쪽을 유지한다.
  Pcm big(TtsPcmRing::kCapacity + 10);
  for (size_t i = 0; i < big.size(); ++i) big[i] = static_cast<int16_t>(i);
  CHECK(ring->Push(big.data(), 95999) == 95999);
  CHECK(ring->Push(big.data() + 95999, 11) == 1);
  CHECK(ring->Push(big.data(), 1) == 0);
  CHECK(ring->Available() == TtsPcmRing::kCapacity);
  CHECK(ring->Pop(out.data(), out.size(), 1) == TtsPcmRing::kCapacity);
  CHECK(std::equal(big.begin(), big.end() - 10, out.begin()));
  // 비운 직후 전체 용량을 다시 쓸 수 있다.
  ring->Push(big.data(), 96000);
  ring->Clear();
  CHECK(ring->Available() == 0);
  CHECK(ring->Pop(out.data(), 480, 1) == 0);
  CHECK(ring->Push(big.data(), 96000) == 96000);
  ring->Clear();
  // 스테레오는 짝이 맞는 만큼만 꺼낸다.
  ring->Push(big.data(), 5);
  CHECK(ring->Pop(out.data(), 480, 2) == 4);
  CHECK(ring->Available() == 1);
}

// 넣기, 비우기, 음소거 전환을 동시에 실행한다. TSan 검사 대상.
void TestThreads() {
  Rig rig;
  std::atomic<bool> stop{false};
  std::atomic<int> generation{0};
  std::thread producer([&] {
    Pcm chunk(960);
    while (!stop) {
      const int g = generation.load();
      std::fill(chunk.begin(), chunk.end(), static_cast<int16_t>(g % 30000));
      rig.ring->Push(chunk.data(), chunk.size());
    }
  });
  std::thread controller([&] {
    for (int i = 0; i < 3000; ++i) {
      ++generation;
      rig.ring->Clear();
      if (i % 7 == 0) rig.mixer.Reset();
      webrtc::SetTtsMixerMicMuted(i % 2 == 0);
      rig.ring->Available();
      std::this_thread::yield();
    }
    stop = true;
  });
  while (!stop) {
    rig.Run(Constant(480, 1000), webrtc::IsTtsMixerMicMuted());
  }
  producer.join();
  controller.join();

  // 순서와 개수가 유지되는지 확인한다.
  rig.ring->Clear();
  constexpr int kTotal = 2000000;
  std::thread writer([&] {
    Pcm chunk(777);
    int sent = 0;
    while (sent < kTotal) {
      const size_t n = std::min<size_t>(chunk.size(), static_cast<size_t>(kTotal - sent));
      for (size_t i = 0; i < n; ++i) chunk[i] = static_cast<int16_t>(sent + static_cast<int>(i));
      sent += static_cast<int>(rig.ring->Push(chunk.data(), n));
    }
  });
  Pcm out(480);
  int received = 0;
  while (received < kTotal) {
    const size_t n = rig.ring->Pop(out.data(), out.size(), 1);
    for (size_t i = 0; i < n; ++i) CHECK(out[i] == static_cast<int16_t>(received++));
  }
  writer.join();
  webrtc::SetTtsMixerMicMuted(false);
}

}  // namespace

int main() {
  CHECK(!webrtc::IsTtsMixerMicMuted());
  for (int rate : {8000, 16000, 44100, 48000, 96000}) {
    for (size_t channels : {1u, 2u}) {
      TestPassthrough(rate, channels);
      TestMutedFromStart(rate, channels);
      TestMuteFade(rate, channels);
    }
    TestMatchesLegacy(rate);
  }
  TestMuteDuringTts();
  TestReset();
  TestTtsEndsMidFrame();
  TestStereo();
  TestUnexpectedFormat();
  TestRing();
  TestThreads();
  std::puts("통과");
}
