# WebRTC 커스텀 빌드 패치

앱이 쓰는 `app/libs/webrtc-custom.aar`를 만든 WebRTC 수정 내용과 빌드 설정.

| 파일 | 내용 |
| --- | --- |
| `webrtc-custom.patch` | WebRTC 원본에 적용할 변경 13개 파일 |
| `args.gn` | 빌드 설정(arm64, debug). ABI별로 `target_cpu`, release는 `is_debug`만 다름 |
| `tests/` | 믹서와 큐의 호스트 테스트 |
| `LICENSE.webrtc` | WebRTC 원본 라이선스 |

## 기준 리비전

- 저장소: <https://webrtc.googlesource.com/src.git>
- 커밋: `66fb2492586d8bf74550541513bc7cc0e7b4c80b` (2026-02-16)

## 변경 내용

| 파일 | 변경 |
| --- | --- |
| `modules/audio_device/tts_mic_mixer.{h,cc}` | TTS 큐(고정 크기 링 버퍼), 믹싱, 마이크 음소거 |
| `modules/audio_device/audio_device_buffer.{h,cc}` | 마이크 입력을 받은 직후 믹서 호출 |
| `modules/audio_device/BUILD.gn` | 믹서 파일 등록 |
| `sdk/android/src/jni/audio_device/audio_device_module.cc` | 녹음 시작 전과 종료 후 TTS 큐와 믹서 상태 비우기 |
| `sdk/android/src/jni/audio_device/TtsAudioInjector_jni.cc` | TTS 주입과 마이크 음소거 JNI 함수 |
| `sdk/android/src/java/org/webrtc/audio/TtsAudioInjector.java` | 앱에서 호출하는 API |
| `sdk/android/src/jni/jni_onload.cc` | `TtsAudioInjector` 네이티브 메서드 등록 |
| `sdk/android/api/org/webrtc/AudioSink.java` | 음성 PCM을 받는 인터페이스 |
| `sdk/android/api/org/webrtc/AudioTrack.java` | `addSink`, `removeSink` 추가. `dispose` 때 남은 sink 해제 |
| `sdk/android/src/jni/pc/audio_track.cc` | 트랙의 PCM을 `AudioSink.onData`로 전달 |
| `sdk/android/BUILD.gn` | 새 파일 등록, JNI 함수 심볼 공개 |

### 믹싱 동작

- TTS 큐: 최대 96,000샘플(48kHz 모노 2초). 가득 차면 새로 넣는 쪽의 뒷부분을 버림
- TTS가 나오는 동안 마이크 음량 0.28배, TTS 0.92배, 70Hz 고역 필터, 리미터 적용
- TTS가 끝나면 마이크 음량을 100ms 동안 원래대로 복귀
- `nativeSetMicMuted(true)`: 10ms 페이드 후 마이크 성분만 제거. TTS는 계속 전송
  - 프로세스 전체에 적용되며 녹음 장치를 다시 시작해도 유지. 기본값은 `false`
  - 음소거 상태로 녹음을 시작하면 페이드 없이 첫 샘플부터 제거
  - `SamplesReadyCallback`으로 받는 마이크 데이터(로컬 STT, 에코 판정)에는 영향 없음

### 테스트

```sh
webrtc-patch/tests/run.sh
```

패치에서 믹서 소스를 꺼내 AddressSanitizer, UBSan, ThreadSanitizer로 실행. macOS 또는 Linux의 clang 필요.

## 빌드

저장소 최상위 폴더에서 실행. Docker(linux/amd64) 필요.

- 당시 빌드 환경: CPU 8개, 메모리 7.7GiB, ABI당 약 30분
- 패치 적용(3번)은 위 커밋에서 확인. 1, 2, 4번은 기존 스크립트 기준이며 이 문서의 순서로 다시 빌드해 보지는 않음

### 1. 빌드 이미지

```sh
docker build --platform linux/amd64 -f Dockerfile.webrtc -t webrtc-builder .
```

### 2. 소스 받기

`build-webrtc-step1.sh`는 최신 버전을 받으므로 리비전을 지정해서 받기.

```sh
docker run --rm --platform linux/amd64 \
  -v "$(pwd)/webrtc-build:/workspace/webrtc" webrtc-builder \
  gclient sync --no-history --shallow \
  --revision src@66fb2492586d8bf74550541513bc7cc0e7b4c80b
```

### 3. 패치 적용

```sh
git -C webrtc-build/src apply --check ../../webrtc-patch/webrtc-custom.patch
git -C webrtc-build/src apply ../../webrtc-patch/webrtc-custom.patch
```

`trailing whitespace` 경고 1건은 정상. `webrtc-build/src`는 커밋 금지.

### 4. ABI별 빌드와 AAR 묶기

```sh
rm -f webrtc-build/aar/webrtc-custom.aar
./build-webrtc-step2.sh
```

| ABI | `target_cpu` |
| --- | --- |
| `arm64-v8a` | `arm64` |
| `armeabi-v7a` | `arm` |
| `x86_64` | `x64` |

- 스크립트가 ABI마다 `gn gen`, `ninja` 실행 후 `libjingle_peerconnection_so.so`, `classes.jar`, `AndroidManifest.xml`을 `zip`으로 묶음
- 결과: `webrtc-build/aar/webrtc-custom.aar`. 앱에 적용하려면 `app/libs`로 복사
- 기존 AAR을 지우지 않으면 `zip`이 예전 파일을 그대로 남김

## GitHub Actions로 빌드

- 워크플로: [`webrtc-aar.yml`](../.github/workflows/webrtc-aar.yml)
- 실행: Actions → `WebRTC AAR 빌드` → `Run workflow` → `debug` 또는 `release` 선택
- 명령: `gh workflow run webrtc-aar.yml -f build_type=debug`
- 결과: 실행 화면의 `webrtc-aar-<종류>` artifact, 7일 보관
  - `webrtc-custom-<종류>.aar`, SHA-256, ABI별 `args.gn`, 라이선스 고지
- 설정: `args.gn` 기준. `release`는 `is_debug = false`로 변경
- `app/libs/webrtc-custom.aar` 교체는 수동. 교체 전 실기기 통화 확인 필요

## 현재 AAR

- 출처: [release 빌드](https://github.com/skt-dorandoran/frontend/actions/runs/52659361477), 커밋 `f755a147`
- 크기: 76,309,673바이트. Git LFS는 쓰지 않으며 GitHub의 파일 제한은 100MB
- 심볼이 포함된 파일. 앱을 빌드할 때 제거됨

| 파일 | SHA-256 | build-id |
| --- | --- | --- |
| `webrtc-custom.aar` | `4e061edfa50a0fdc0992dc71ace2d941fcfa876f332bff63a662b338be4b16f5` | |
| `classes.jar` | `6052811165c95159f7b409c9c0d6ae8ba1fb50dc1343cd39f9beb042bd116dd1` | |
| `jni/arm64-v8a/libjingle_peerconnection_so.so` | `314348b7ca1c7631e90c26ae7b8927574943b66485c6a65921d83c47bf45ef83` | `97d2864430524489` |
| `jni/armeabi-v7a/libjingle_peerconnection_so.so` | `c56951cbd7eea5b6bf1b82cea31c61d4bf60cd2bce450dbdb526dc285f4b5925` | `560e8766fce9637d` |
| `jni/x86_64/libjingle_peerconnection_so.so` | `e8df4c77dfb013c0fbb1745dec4db696bb544f56e8083e4e240fb7d3e668bfb2` | `065ead1dd97a122e` |

### debug 빌드와 다른 점

- `RTC_DCHECK` 검사가 꺼짐. debug에서 앱이 종료되던 WebRTC 내부 오류가 release에서는 그대로 진행됨
- 컴파일러 최적화 적용
- 이전 AAR(2026-02-19)은 debug 빌드. 문제를 찾을 때는 같은 커밋의 [debug 빌드](https://github.com/skt-dorandoran/frontend/actions/runs/52659357597) 또는 새로 실행한 debug 빌드 사용

## 라이선스

WebRTC 코드는 BSD 3-Clause. 전문은 [LICENSE.webrtc](LICENSE.webrtc), 특허 조항은 원본 저장소의 [PATENTS](https://webrtc.googlesource.com/src/+/66fb2492586d8bf74550541513bc7cc0e7b4c80b/PATENTS) 참고.
