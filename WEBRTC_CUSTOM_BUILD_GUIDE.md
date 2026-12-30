# Custom WebRTC Android SDK 사용 가이드

> 지금 앱은 공개 배포판과 `AudioBufferCallback`을 씁니다. 이 문서는 커스텀 빌드로 되돌릴 때 참고합니다.

본 SDK는 표준 WebRTC에 **TTS 주입(Injection)** 및 **오디오 가로채기(STT용)** 기능이 추가된 커스텀 빌드 버전입니다.

수정한 소스와 빌드 방법: [webrtc-patch](webrtc-patch/README.md)

## 1. 주요 기능
- **Remote Audio Interception**: 상대방의 목소리를 PCM 데이터로 추출하여 STT에 전달.
- **Local Audio Interception**: 내가 말하는 목소리(순수 마이크 입력)만 추출하여 STT에 전달.
- **TTS Injection**: 내가 생성한 TTS PCM 데이터를 마이크 스트림에 주입하여 상대방에게 전달 (내 목소리와 합성됨).

---

## 2. 상세 구현 방법

### 오디오 데이터 흐름 (Data Flow)
1. **Mic Input** -> **WebRtcAudioRecord** 캡처
2. **SamplesReadyCallback**으로 복사본 전달 (TTS 섞이기 전 순수 음성)
3. **AudioDeviceBuffer**(C++)에서 `TtsAudioInjector` 큐의 TTS PCM과 믹싱
4. **WebRTC Native Engine**으로 전달 -> **상대방에게 전송**

이 구조 덕분에 "내 STT 엔진"은 내가 말하는 것만 인식하고, "상대방"은 내 목소리와 TTS가 합쳐진 소리를 듣게 됩니다.

---

## 3. 상세 구현 방법 (계속)
상대방의 `AudioTrack`에 `AudioSink`를 추가하여 PCM 데이터를 실시간으로 받습니다.

```java
AudioTrack remoteAudioTrack = ...; // RtcReceiver로부터 획득
AudioSink remoteSttSink = (data, bitsPerSample, sampleRate, channels, frames) -> {
    // 여기서 data(PCM 16bit, byte[])를 STT 엔진으로 전달
    sttEngine.pushAudio(data);
};

remoteAudioTrack.addSink(remoteSttSink);
```

### 2.2 내 목소리 STT (SamplesReadyCallback)
로컬 `AudioTrack`의 `addSink`는 동작하지 않으므로(`LocalAudioSource::AddSink`가 빈 함수) `JavaAudioDeviceModule`의 콜백을 사용합니다. **TTS가 믹싱되기 전의 순수 마이크 데이터**가 전달됩니다.

```java
JavaAudioDeviceModule.builder(context)
    .setSamplesReadyCallback(samples -> {
        // 내가 말하는 음성만 STT 처리 (주입된 TTS는 포함되지 않음)
        localSttEngine.pushAudio(samples.getData());
    })
    .createAudioDeviceModule();
```

### 2.3 TTS 데이터 주입 (TTS Audio Injector)
`TtsAudioInjector`를 통해 PCM 데이터를 주입하면, WebRTC가 마이크 데이터를 처리할 때 자동으로 믹싱하여 상대방에게 전송합니다.

```java
// TTS 엔진에서 생성된 PCM 데이터(short[])를 실시간 주입
void onTtsGenerated(short[] pcmData) {
    TtsAudioInjector.nativePushPcm(pcmData);
}

TtsAudioInjector.nativeGetAvailable(); // 큐에 남은 샘플 수
TtsAudioInjector.nativeClear();        // 큐 비우기
```

---

## 3. 오디오 포맷 규격
- **Type**: Linear PCM 16-bit
- **Sampling Rate**: 마이크 캡처와 같은 값 (보통 48,000Hz). 주입한 TTS는 리샘플링하지 않음
- **Channels**: 마이크 캡처와 같은 채널 수 (보통 Mono)

## 4. 주의사항
- `TtsAudioInjector`에 너무 큰 버퍼를 한꺼번에 넣으면 지연이 생기고 큐 한도(96,000샘플)를 넘은 데이터는 버려지므로, 20ms 단위로 쪼개서 넣는 것을 권장합니다.
- `AudioSink`의 `data`는 호출마다 새로 만든 배열이라 복사 없이 비동기로 처리할 수 있습니다. 콜백은 오디오 스레드에서 실행되므로 오래 걸리는 작업은 다른 스레드로 넘기십시오.
