# WebRTC 커스텀 빌드 패치

앱이 쓰는 `app/libs/webrtc-custom.aar`를 만든 WebRTC 수정 내용과 빌드 설정.

| 파일 | 내용 |
| --- | --- |
| `webrtc-custom.patch` | WebRTC 원본에 적용할 변경 9개 파일 |
| `args.gn` | 빌드 설정(arm64). ABI별로 `target_cpu`만 다름 |
| `LICENSE.webrtc` | WebRTC 원본 라이선스 |

## 기준 리비전

- 저장소: <https://webrtc.googlesource.com/src.git>
- 커밋: `66fb2492586d8bf74550541513bc7cc0e7b4c80b` (2026-02-16)

## 변경 내용

| 파일 | 변경 |
| --- | --- |
| `modules/audio_device/audio_device_buffer.cc` | 마이크 입력에 TTS 믹싱. TTS가 나오는 동안 마이크 음량을 낮추고 클리핑 방지 |
| `sdk/android/src/jni/audio_device/TtsAudioInjector_jni.{h,cc}` | TTS PCM 큐와 JNI 함수. 최대 96,000샘플(48kHz 모노 2초) |
| `sdk/android/src/java/org/webrtc/audio/TtsAudioInjector.java` | 앱에서 호출하는 TTS 주입 API |
| `sdk/android/src/jni/jni_onload.cc` | `TtsAudioInjector` 네이티브 메서드 등록 |
| `sdk/android/api/org/webrtc/AudioSink.java` | 음성 PCM을 받는 인터페이스 |
| `sdk/android/api/org/webrtc/AudioTrack.java` | `addSink`, `removeSink` 추가 |
| `sdk/android/src/jni/pc/audio_track.cc` | 트랙의 PCM을 `AudioSink.onData`로 전달 |
| `sdk/android/BUILD.gn` | 새 파일 등록, JNI 함수 심볼 공개 |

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
- `use_libcxx_modules`는 이 리비전에 없는 설정이라 워크플로에서 제외
- `app/libs/webrtc-custom.aar` 교체는 수동. 교체 전 실기기 통화 확인 필요

## 현재 AAR

| 파일 | SHA-256 | build-id |
| --- | --- | --- |
| `webrtc-custom.aar` | `887c73455b7bb9586aefe5df5b01551b01546a5a9ba54290f3e25d430fdb39e9` | |
| `classes.jar` | `a8eb11a817c1421f7901aec8901581e1a287e0e5c022086acb18702864085fa4` | |
| `jni/arm64-v8a/libjingle_peerconnection_so.so` | `7257715a1447d1076617561b7dbdcc8227ee11fae59e2db374adbf8ff2ef7f61` | `673d2f137df6eb58` |
| `jni/armeabi-v7a/libjingle_peerconnection_so.so` | `a5b5f126765e460a48e947b78945a54f8c818db9f3c4dbae7a0d8a8f65a8c35b` | `ce27c56c468d5d3e` |
| `jni/x86_64/libjingle_peerconnection_so.so` | `2ac971156990f5609ecf47422d7091d0a57122006fb4717fb36f3c0f62bd79f3` | `dc2c9de86624f327` |

- 2026-02-19 빌드 결과물과 해시 일치
- AAR 안의 `libtts_audio_injector_so.so`, `AudioSink.java`, `AudioTrack.java`, `org/`는 이전 빌드에서 남은 파일. 이 패치로는 생성되지 않으며 앱에서 불러오지 않음

## 라이선스

WebRTC 코드는 BSD 3-Clause. 전문은 [LICENSE.webrtc](LICENSE.webrtc), 특허 조항은 원본 저장소의 [PATENTS](https://webrtc.googlesource.com/src/+/66fb2492586d8bf74550541513bc7cc0e7b4c80b/PATENTS) 참고.
