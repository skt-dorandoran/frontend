# T.mate

청각장애인을 위한 AI 음성 통화 Android 앱입니다. SKT FLY AI 8기 도란도란 1팀이 만들었습니다.

상대방의 말은 자막으로 보여 주고, 입력한 글은 음성으로 바꿔 상대방에게 들려줍니다.

| 저장소 | 역할 |
| --- | --- |
| frontend (현재 저장소) | Android 앱 |
| [backend](https://github.com/skt-dorandoran/backend) | 추천 답변, 말 보정 API와 통화 시그널링, TURN 서버 |
| [ai](https://github.com/skt-dorandoran/ai) | 청각장애로 불분명해진 발음을 알아듣기 위한 음성 인식 모델의 학습 코드와 결과 (AI 보정에 사용) |

## 주요 기능

- **1:1 음성 통화**: T.mate끼리 WebRTC로 연결, 백그라운드 수신 지원. 일반 전화와 긴급 전화는 걸 수 없음
- **실시간 자막**: 내 말과 상대방의 말을 구분해 텍스트로 표시
- **직접 말하기**: 직접 말하거나 AI 추천 답변을 골라 음성으로 전달
- **AI 보정**: AI가 다듬은 문장을 확인 후 음성으로 전달. 상대방이 알아듣지 못하면 자동 전환 가능
- **텍스트 통화**: 입력한 글이나 저장해 둔 원클릭 답변을 음성으로 전달
- **침묵 안내**: 대화가 끊기면 "잠시만요"를 음성으로 전달
- **음성 클론**: 문장 3개를 녹음하면 휴대폰 안에서 목소리를 등록하고, 입력한 글을 그 목소리로 전달
- **전화 앱 기능**: 다이얼, 연락처 검색, 최근 기록, 기본 전화 앱 설정

## 시연 영상

[기능 시연 영상](https://www.youtube.com/watch?v=IDYq5XzOaw8) (2분 55초, 카드 분실 신고 전화 상황)

| 자막과 AI 추천 답변 | 텍스트 통화와 침묵 안내 | AI 보정 |
| :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/recommended-reply.gif" width="240" alt="상대방의 말이 자막으로 표시되고, 새로 받은 추천 답변 두 개 중 하나를 누르는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/text-call.gif" width="240" alt="잠시만요가 먼저 전달된 뒤, 입력한 문장을 보내는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/ai-correction.gif" width="240" alt="상대방이 되묻자 AI 보정 모드로 바뀌고, 스차벅스로 인식된 말을 스타벅스로 보정해 보내는 화면"> |

| 영상 위치 | 화면 | 사용 흐름 |
| --- | --- | --- |
| [0:04](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=4s) | 설정 | 통화 연결 시 상대방에게 들려줄 안내 멘트 선택 |
| [0:15](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=15s) | 음성 클론 | 안내 문장 3개를 읽어 내 목소리 등록 |
| [0:41](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=41s) | 다이얼, 모드 선택 | 발신 후 직접 말하기, AI 보정, 텍스트 통화 중 선택 |
| [0:56](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=56s) | 숫자 키패드 | 자막으로 ARS 안내 확인 후 번호 입력 |
| [1:12](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=72s) | 직접 말하기 | 새로고침 버튼으로 추천 답변 2개 받기, 하나를 누르면 음성으로 전달 |
| [1:36](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=96s) | 텍스트 통화 | 입력한 글을 음성으로 전달. 침묵이 3초 이상이면 "잠시만요" 먼저 전달 |
| [2:03](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=123s) | AI 보정 | 상대방이 두 번 되물으면 자동 전환(설정에서 켠 경우). **보정 시작** → 문장 확인 → **보내기** |

AI 보정 자동 전환은 기본으로 꺼져 있고 **설정 > 이해실패 AI 보정 자동 전환**에서 켤 수 있습니다. 전체 사용 순서는 [사용 방법](#사용-방법) 참고.

## 화면

| 약관 동의 | 다이얼 | 전화 수신 | 텍스트 통화 |
| :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-terms.png" width="180" alt="필수 약관 네 개에 동의하는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-dialer.png" width="180" alt="숫자 키패드와 통화 버튼이 있는 다이얼 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-incoming.png" width="180" alt="전화가 와서 거절과 응답 버튼이 표시된 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-text-call.png" width="180" alt="상대방의 말과 내가 보낸 말이 말풍선으로 표시된 텍스트 통화 화면"> |
| 필수 약관 동의 | 번호 입력 후 발신 | **응답**을 눌러 연결 | 대화 내용을 말풍선으로 표시 |

| 음성 클론 녹음 | 음성 클론 완료 | 안내 멘트 | 설정 |
| :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-voice-recording.png" width="180" alt="안내 문장을 읽고 녹음하는 음성 클론 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-voice-done.png" width="180" alt="목소리 등록이 완료됐다는 안내 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-intro-message.png" width="180" alt="통화 시작 안내 멘트를 네 가지 중에서 고르는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-settings.png" width="180" alt="음성 클론, 원클릭 답변, 침묵 안내, AI 보정 자동 전환이 있는 설정 화면"> |
| 안내 문장 3개 녹음 | 등록한 목소리로 글 읽기 | 통화 시작 멘트 선택 | 침묵 안내, AI 보정 자동 전환 켜고 끄기 |

자막, 추천 답변, AI 보정 화면은 [시연 영상](#시연-영상) 참고.

## 구성

```mermaid
flowchart LR
    A[T.mate 앱] <-->|통화 연결 정보| S[시그널링 서버]
    A <-->|음성| P[상대방 앱]
    A -.->|"직접 연결이<br/>안 될 때"| T["STUN/TURN<br/>서버"]
    A <-->|"추천 답변, 문장 보정"| B[backend]
    A <-->|"양쪽 음성, 자막"| C["기기 안 자막<br/>(TinyASR)"]
    A <-->|"AI 보정용<br/>음성, 글"| W["기기 안 Whisper<br/>(sherpa-onnx)"]
    A <-->|"입력한 글,<br/>내 목소리"| V["기기 안 음성 클론<br/>(MeloTTS,<br/>OpenVoice V2)"]
```

내 말과 상대방의 말은 앱에 든 [자막 모델](#기기-안-자막-모델)이 기기 안에서 글로 바꿉니다. 자막을 만들려고 통화 음성을 서버로 보내지 않고, 파일로 저장하지도 않습니다. 침묵과 되묻는 말도 이 자막을 보고 앱에서 판단합니다. 다만 추천 답변을 받을 때는 최근 대화 글이 backend를 거쳐 외부 AI(운영은 NVIDIA)로 전송됩니다.

AI 보정에서 말한 음성은 앱에 든 [받아쓰기 모델](#기기-안-받아쓰기-모델)이 기기 안에서 글로 바꿉니다. 바꾼 글은 상대방이 최근에 한 말의 자막과 함께 backend를 거쳐 같은 외부 AI로 보내 문장을 다듬습니다. 모델을 실행하지 못하면 실시간 자막의 글을 쓰고, 별도 음성 인식 서버를 설정한 빌드는 그 서버를 먼저 씁니다. 이때 말한 음성은 메모리에서만 다루고 파일로 저장하지 않습니다.

입력한 글은 등록한 목소리([음성 클론](#음성-클론-모델))나 기본 목소리(sherpa-onnx)로 기기 안에서 읽습니다. 만든 음성은 앱이 WebRTC의 녹음 버퍼에서 마이크 소리와 섞어 상대방에게 보냅니다.

| 경로 | 내용 |
| --- | --- |
| `app/src/main/java/.../webrtc` | 통화 연결, 시그널링, 오디오 경로, TTS 주입 |
| `app/src/main/java/.../stt`, `tts` | 음성 인식과 음성 합성 |
| `app/src/main/java/.../ai` | 추천 답변, 말 보정 API |
| `app/src/main/java/.../voiceclone` | 목소리 녹음과 등록, 한국어 발음 변환, 등록한 목소리로 합성 |
| `app/src/main/java/.../ui` | Compose 화면과 ViewModel |
| `app/src/main/cpp` | 자막 모델을 부르는 JNI와 라이브러리(`tinyasr`), 네이티브 오디오 믹서(지금은 `webrtc/TtsMicMixer.kt`가 믹싱하므로 앱에서 불러오지 않음) |
| `app/src/main/assets` | 자막, 음성 합성 모델 (AI 보정용 Whisper와 음성 클론 모델은 빌드할 때 받음) |
| `app/libs` | sherpa-onnx AAR, 이전에 쓰던 커스텀 WebRTC AAR |
| `webrtc-build` | 커스텀 WebRTC 빌드에 쓴 도구와 결과물 |

## 빌드

### 준비물

| 항목 | 버전 |
| --- | --- |
| JDK | 17 |
| Android SDK Platform | 37.2 |
| Android SDK Build Tools | 36.0.0 |
| NDK | 28.2.13676358 |
| CMake | 3.22.1 |

- 실행 기기: Android 13(API 33) 이상
- `compileSdk` 37.2 / `targetSdk` 36
- Gradle은 wrapper 사용(별도 설치 불필요)
- 저장소 용량이 큼(약 2.7GB). 앱만 빌드할 때는 아래처럼 `webrtc-build` 제외하고 clone

```sh
git clone --filter=blob:none --no-checkout https://github.com/skt-dorandoran/frontend.git
cd frontend
git sparse-checkout set --no-cone '/*' '!/webrtc-build/'
git checkout develop
```

### 설정

`.env.example`을 복사해서 값을 채웁니다. `.env`는 커밋 금지(`.gitignore`에 등록됨).

```sh
cp .env.example .env
```

| 이름 | 필수 | 설명 | 값을 얻는 방법 |
| --- | --- | --- | --- |
| `API_BASE_URL` | O | backend HTTP 주소. `https://`로 시작 | backend를 배포한 주소 |
| `SIGNALING_URL` | O | 통화 시그널링 WebSocket 주소. `wss://`로 시작 | backend의 `signaling` 서버를 배포한 주소. 기기를 등록해 받은 토큰으로 연결 |
| `WHISPER_X_BASE_URL` | | 별도 음성 인식 서버 주소(선택). 비우면 사용 안 함. 넣으면 기기 안에서 받아쓰지 못할 때 AI 보정 음성을 이 서버로 보냄. `http://`는 debug 빌드에서만 가능 | 비워 두면 됨. 직접 운영하는 서버가 있을 때만 입력. `POST /transcribe`로 WAV(`file`)를 받아 `{"text": "..."}`로 답해야 함 |
| `STUN_URL` | | 예비 STUN 서버. 예) `stun:호스트:3478` | 비워 두면 됨. 앱이 통화할 때 backend에서 받음 |
| `TURN_URLS` | | 예비 TURN 서버. 여러 개면 쉼표로 구분 | 비워 두면 됨. 앱이 통화할 때 backend에서 받음 |
| `TURN_USERNAME`, `TURN_PASSWORD` | | 예비 TURN 계정 | 비워 두면 됨. APK에서 추출될 수 있음 |

- 적용 순서: 같은 이름의 환경 변수 → `.env` → `local.properties`
- 필수 값이 비어 있으면 release 빌드 실패. debug는 빌드만 되고 서버 연결 안 됨
- **설정한 값은 APK에 들어가며 누구나 꺼내 볼 수 있습니다.** 공개되면 안 되는 키는 넣지 마세요.
- backend API는 등록한 기기만 사용 가능. 앱이 처음 켜질 때 알아서 등록하므로 따로 입력할 값은 없습니다.
- 발급받은 토큰은 Android Keystore로 암호화해 보관. 만료되거나 거부되면 앱이 다시 등록
- release 빌드는 `https://`, `wss://`만 허용. `http://`나 `ws://`면 빌드 실패하므로 로컬 HTTP 서버는 debug 빌드로 연결

### 실행

Android Studio로 열거나 명령줄에서 빌드합니다. 명령줄은 `ANDROID_HOME` 환경 변수나 `local.properties`의 `sdk.dir`에 SDK 경로 지정 필요.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # 단위 테스트
./gradlew lintDebug            # 정적 분석
```

### 기기 안 자막 모델

통화 자막은 [TinyASR](https://github.com/dkaraush/tinyasr)의 한국어 모델로 만듭니다. 모델(약 42MB)과 라이브러리가 저장소에 들어 있어 따로 받을 것은 없습니다.

- 모델은 통화할 때 한 번만 올려 내 말과 상대방의 말이 함께 쓰고, 통화가 끝나면 내림
- 모델을 올리지 못하거나 인식이 많이 밀리면 통화는 그대로 두고 "지금은 이 기기에서 자막을 쓸 수 없어요"라고 안내
- 처리 시간과 밀린 정도는 `adb logcat -s LiveCaptions`로 확인. 자막 글은 로그에 남기지 않음
- 라이브러리를 다시 만들 때는 `app/src/main/cpp/tinyasr/build.sh` 사용

공개 음성 120문장(21분)으로 잰 글자 오류율(CER)입니다. 낮을수록 좋습니다. 띄어쓰기와 문장부호는 빼고, 음량을 맞춰 쟀습니다.

| 음성 | 깨끗한 음성 | Opus 압축 | 전화 음질과 잡음 |
| --- | --- | --- | --- |
| [Zeroth-Korean](https://www.openslr.org/40/) | 6.77% | 7.08% | 10.09% |
| [FLEURS](https://huggingface.co/datasets/google/fleurs) 한국어 | 3.11% | 2.99% | 3.88% |

에뮬레이터에서 10분 동안 번갈아 말했을 때, 상대방 말의 첫 글은 말한 뒤 0.55초, 확정된 문장은 2.5초 만에 나왔습니다(중앙값).

갤럭시 S23 울트라(Android 17)와 에뮬레이터를 집 와이파이로 연결한 13초짜리 통화 두 번에서는 통화와 자막이 함께 동작했습니다.

**한계**: 모두 글을 읽은 음성이라 실제 대화와 주변 소음에서는 더 틀릴 수 있습니다. 실제 대화에서의 정확도와 휴대폰에서의 긴 통화는 아직 재지 않았습니다. 짧게 되묻는 "네?"를 "네."로 받아쓰면 되묻는 말로 세지 않습니다.

### 기기 안 받아쓰기 모델

AI 보정에서 쓰는 모델로, 청각장애로 발음이 불분명해진 말도 알아듣도록 [openai/whisper-small](https://huggingface.co/openai/whisper-small)을 다시 학습했습니다. 학습에는 AI 허브 "구음장애 음성인식 데이터"를 썼고, 쓸 수 있는 녹음 1,226개의 약 93%가 난청이 있는 사람의 음성입니다. 학습 과정과 결과는 [ai](https://github.com/skt-dorandoran/ai) 저장소에 있습니다.

파일이 커서(약 297MB) 저장소에 커밋하지 않고 [모델 릴리스](https://github.com/skt-dorandoran/frontend/releases/tag/model-dysarthria-whisper-small-v1)에 두었습니다. 처음 빌드할 때 Gradle이 받아 SHA-256을 확인하고 앱에 넣으므로 따로 할 일은 없습니다.

- 받은 파일은 Gradle 사용자 폴더(`~/.gradle/tmate-models`)에 두고 다시 쓰기 때문에, 한 번 받으면 오프라인에서도 빌드 가능
- 모델 없이 빌드하려면 `-PonDeviceStt=false`. AI 보정은 실시간 자막의 글로 동작
- 기기 하나에 설치할 APK는 `-Pabi=arm64-v8a`로 크기를 줄일 수 있음
- 받아쓰는 데 걸린 시간은 `adb logcat -s OnDeviceWhisper`로 확인. 음성과 받아쓴 글은 로그에 남기지 않음

다른 모델을 시험할 때는 저장소 밖에 아래처럼 두고 경로를 지정합니다. GitHub Actions에서는 쓸 수 없습니다.

```
모델폴더/on-device-stt/encoder.onnx
모델폴더/on-device-stt/decoder.onnx
모델폴더/on-device-stt/tokens.txt
```

```sh
./gradlew assembleDebug -PonDeviceSttDir=/절대/경로/모델폴더 -Pabi=arm64-v8a
```

학습에 없는 화자 16명이 학습에 없는 문장을 읽은 455조각의 글자 오류율(CER)입니다. 낮을수록 좋습니다.

| 모델 | 빔 5 | 빔 없음 |
| --- | --- | --- |
| 원래 whisper-small | 12.49% | 14.05% |
| 다시 학습한 모델 | 10.30% | 11.05% |
| 앱에 넣은 형식(int8) | - | 11.90% |

- 줄어든 폭의 화자 단위 95% 구간은 빔 5에서 1.05~3.60%p, 빔 없음에서 1.71~4.73%p입니다.
- 앱의 sherpa-onnx 1.12.24는 빔 서치를 지원하지 않아 빔 없이 씁니다.
- 이 455조각은 앞선 모델을 비교할 때도 쓴 적이 있습니다. 사실상 대본 하나이고 정답과 잘 맞는 조각만 골라, 실제 통화보다 쉽습니다.

**한계**: 시험에는 조음장애가 있는 사람도 들어 있어 청각장애인만의 결과는 아니며, 난청이 각 화자의 발음에 준 영향은 따로 확인하지 않았습니다. 하지 않은 말을 만들어 내거나 잘못 받아쓸 수 있습니다. 전화 음질과 소음, 뇌신경장애와 후두장애 음성에서는 확인하지 않았습니다. 의료용이 아니므로 진단이나 치료 판단에 쓰지 마세요.

### 음성 클론 모델

녹음한 문장 3개에서 음색 값을 뽑아 저장하고, 통화 중에는 기본 음성으로 글을 읽으면서 음색만 바꿉니다. 모두 휴대폰 안에서 하며 녹음과 음색 값을 서버로 보내지 않습니다. 녹음은 등록 화면을 닫을 때 지우고, 음색 값은 백업하지 않는 앱 전용 폴더에 둡니다. 설정에서 삭제하면 음색 값도 지웁니다.

| 단계 | 모델 | 파일 |
| --- | --- | --- |
| 글 읽기 | [MeloTTS 한국어](https://huggingface.co/myshell-ai/MeloTTS-Korean) (BERT 입력 제외) | `front.onnx` 57MB, `decoder.onnx` 29MB |
| 음색 값 뽑기 | [OpenVoice V2](https://huggingface.co/myshell-ai/OpenVoiceV2) | `tone.onnx` 4MB |
| 음색 바꾸기 | OpenVoice V2 | `convert.onnx` 66MB |

모델은 [model-voice-clone-ko-v1](https://github.com/skt-dorandoran/frontend/releases/tag/model-voice-clone-ko-v1) 릴리스에 있으며, 빌드할 때 Gradle이 받아 SHA-256을 확인하고 앱에 넣습니다. 한 번 받은 파일은 Gradle 사용자 폴더에 두고 다시 씁니다. 모델 없이 빌드하려면 아래처럼 합니다. 그러면 기본 목소리로만 읽습니다.

```sh
./gradlew assembleDebug -PonDeviceVoice=false
```

- 소리를 만드는 대로 이어서 들려줌. 전화를 거는 동안 휴대폰의 속도를 재고, 문장이 끊기지 않을 만큼 모은 뒤 시작
- 첫 소리까지 10초를 넘길 것 같거나 메모리가 모자라면 기본 목소리로 읽음. 한 문장을 읽는 도중에는 목소리를 바꾸지 않음
- 두 번 이어서 느리면 1분 동안 기본 목소리로 읽은 뒤 다시 시도
- 64비트 기기에서만 동작

걸린 시간은 `adb logcat -s OnDeviceVoice`로 봅니다. 음성, 음색 값, 입력한 글은 로그에 남기지 않습니다.

| 항목 | 뜻 |
| --- | --- |
| `firstMs`, `totalMs`, `audioMs` | 첫 소리까지, 다 만들 때까지 걸린 시간과 만든 소리의 길이 |
| `waitMs`, `frontMs`, `decodeMs`, `convertMs` | 모델 준비를 기다린 시간과 단계별 시간 |
| `gaps`, `gapMs` | 문장 중간에 소리가 끊긴 횟수와 시간 |
| `peakMb`, `fallbacks` | 앱이 가장 많이 쓴 메모리와 기본 목소리로 넘어간 횟수 |

갤럭시 S23 울트라(Android 17)로 한 13초짜리 통화 두 번에서 등록한 목소리로 말하는 것을 확인했습니다. 2초가 안 되는 말 두 번의 첫 소리는 2.3초와 3.9초 만에 나왔고, 3.9초에는 모델 준비를 기다린 2.3초가 들어 있습니다. 두 번뿐이라 참고값입니다.

**한계**: 음색만 바꾸므로 말투와 억양은 본인과 다르고, 듣기에 본인 목소리와 차이가 있습니다. 휴대폰에서 더 긴 말에 걸리는 시간은 아직 재지 않았습니다.

### Docker로 빌드

JDK와 Android SDK를 설치하지 않아도 됩니다.

- Docker 메모리 8GB, 디스크 20GB 이상 할당
- 이미지를 만들면 [Android SDK 라이선스](https://developer.android.com/studio/terms)에 동의한 것으로 처리

```sh
./build-app-docker.sh                     # debug APK 빌드
./build-app-docker.sh testDebugUnitTest   # 원하는 Gradle 작업 실행
```

## APK 자동 배포

`develop` 브랜치에 코드가 올라가면 GitHub Actions가 단위 테스트와 빌드를 거쳐 [Releases](https://github.com/skt-dorandoran/frontend/releases)에 서명된 APK를 올립니다. 문서만 바뀐 경우는 제외되고, Actions 화면에서 직접 실행할 수도 있습니다.

처음 한 번은 아래 설정이 필요합니다. 필수 값이 빠지면 워크플로가 실패하고 로그에 빠진 이름이 나옵니다.

### 1. 서명 키 만들기

업데이트 설치가 되려면 항상 같은 키로 서명해야 합니다. **키를 잃어버리면 기존 사용자는 앱을 지우고 다시 설치해야 하니** 키스토어 파일과 비밀번호는 저장소 밖에 따로 보관하세요.

```sh
keytool -genkeypair -v -storetype PKCS12 \
  -keystore ~/tmate-release.keystore -alias tmate \
  -keyalg RSA -keysize 4096 -validity 10000
```

### 2. GitHub에 값 등록

[GitHub CLI](https://cli.github.com)로 로그인한 뒤 저장소 폴더에서 실행하고, 값은 물어볼 때 입력합니다. 웹에서는 **Settings > Secrets and variables > Actions**에서 등록할 수 있습니다.

```sh
base64 < ~/tmate-release.keystore | tr -d '\n' | gh secret set RELEASE_KEYSTORE_BASE64
gh secret set RELEASE_KEYSTORE_PASSWORD
gh secret set RELEASE_KEY_ALIAS      # 위 명령대로 만들었다면 tmate

gh variable set API_BASE_URL
gh variable set SIGNALING_URL
```

| 종류 | 이름 | 필수 |
| --- | --- | --- |
| Secret | `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` | O |
| Secret | `TURN_USERNAME`, `TURN_PASSWORD` | |
| Variable | `API_BASE_URL`, `SIGNALING_URL` | O |
| Variable | `WHISPER_X_BASE_URL`, `STUN_URL`, `TURN_URLS` | |

`STUN_URL`, `TURN_URLS`, `TURN_USERNAME`, `TURN_PASSWORD`는 등록하지 않습니다. 앱이 통화할 때마다 backend(`GET /api/v1/call/ice-servers`)에서 서버 주소와 1시간짜리 TURN 계정을 받습니다. Release의 APK는 누구나 받을 수 있어서 **TURN 계정을 등록하면 그대로 공개됩니다.**

### 로컬에서 서명된 APK 만들기

`.env`에 아래 값을 추가하고 `./gradlew assembleRelease` 실행. 값이 없으면 서명 안 된 APK가 나옵니다.

```
RELEASE_KEYSTORE_FILE=/절대/경로/tmate-release.keystore
RELEASE_KEYSTORE_PASSWORD=
RELEASE_KEY_ALIAS=tmate
```

## 사용 방법

두 기기에 앱을 설치하고 같은 서버에 연결해야 통화할 수 있습니다. 통화는 T.mate끼리 WebRTC로만 연결하며, 일반 전화와 긴급 전화(112, 119)는 걸 수 없습니다.

1. 약관 동의 → 전화, 연락처, 마이크, 알림 권한 허용
2. **설정 > 내 번호 설정**에서 내 번호 확인 (이 번호로 걸려 온 전화만 수신)
3. 다이얼 화면에서 상대방 번호 입력 후 발신
4. 전화가 오면 수신 화면이나 알림에서 **응답** 누르기 (누르기 전에는 연결 안 됨)
5. 연결되면 **직접 말하기**, **AI 보정**, **텍스트 통화** 중 선택

- 기기 등록에는 인터넷 필요. 처음 켤 때 연결이 없으면 연결된 뒤 자동으로 등록
- 앱을 재설치하면 음성 클론에 쓸 목소리를 다시 녹음해야 함

글자 크기, 통화 시작 안내 멘트, 원클릭 답변, 음성 클론은 설정에서 변경할 수 있습니다.

## 주요 라이브러리

| 라이브러리 | 버전 | 용도 |
| --- | --- | --- |
| Kotlin | 2.5.0 | 언어, Compose 컴파일러 |
| Android Gradle Plugin / Gradle | 9.5.3 / 9.9.4 | 빌드 |
| Jetpack Compose BOM | 2026.12.00 | 화면 |
| AndroidX Core, Activity, Lifecycle, Navigation | 1.20.0, 1.13.1, 2.11.1, 2.10.2 | 앱 기반, 화면 이동 |
| OkHttp | 4.12.1 | HTTP, WebSocket |
| Kotlin Coroutines | 1.11.0 | 비동기 처리 |
| [WebRTC](https://github.com/webrtc-sdk/android) | 144.7559.15 | 통화, TTS 주입 |
| [TinyASR](https://github.com/dkaraush/tinyasr) | `82df8aa` | 기기 내 통화 자막 |
| sherpa-onnx | 1.12.24 | 기기 내 음성 합성, AI 보정 받아쓰기 |
| ONNX Runtime | 1.17.1 | 음성 클론. sherpa-onnx에 든 라이브러리를 함께 씀. sherpa-onnx를 올리면 `app/src/main/cpp/onnxruntime`의 헤더도 맞춰야 함 |

TTS는 `AudioBufferCallback`으로 녹음 버퍼에 섞습니다. 이 기능이 있는 버전만 쓸 수 있습니다. 커스텀 빌드(`webrtc-custom.aar`, `webrtc-patch`)는 되돌릴 때를 위해 남겨 두었고 앱에는 들어가지 않습니다.

## 역할 분담

| 작성자 | 작업 |
| --- | --- |
| [한재용](https://github.com/rigizer) | 프로젝트 구성, WebRTC 통화와 커스텀 빌드, STT/TTS, 음성 클론 연동, AI 보정과 침묵 안내, 전화 앱 기능 |
| [서채영](https://github.com/szzairong) | 온보딩, 설정, 음성 클론, 수신 화면, 추천 답변, 텍스트 통화 디자인 |
| [윤아영](https://github.com/azeroo0) | 다이얼 키패드, 원클릭 답변 화면, 전화번호 표시 |
| [윤수용](https://github.com/Richardyun01) | 텍스트 통화 키패드와 말풍선, AI 보정 모드 화면 |

## 문서

커스텀 WebRTC와 네이티브 믹싱 문서는 공개본 WebRTC로 바꾸기 전의 기록입니다.

- [커스텀 WebRTC 사용 가이드](WEBRTC_CUSTOM_BUILD_GUIDE.md)
- [커스텀 WebRTC 패치와 빌드 방법](webrtc-patch/README.md)
- [TTS WebRTC 네이티브 믹싱 문제 해결 기록](TTS_WebRTC_Mixing_Solution.md)
- [왜 커스텀 WebRTC에서만 TTS 믹싱이 동작하는가?](TTS_WebRTC_Mixing_Why_Custom_Works.md)
- [음성 병합(Voice Merge) 작업 히스토리](voice_merge_history.md)
- [STT 문장단위 개선 정리](STT_문장단위_개선_정리.md)
- [STT 에코 유입 차단 조치 정리](STT_에코_유입_차단_조치_정리.md)

## 라이선스

코드는 [MIT](LICENSE)입니다.

자막에 쓰는 TinyASR의 코드와 모델은 Apache License 2.0이고, 말소리를 찾는 Silero VAD는 MIT입니다. 모델은 주로 [YODAS v3](https://huggingface.co/datasets/espnet/yodas3)(CC BY 3.0)로 학습됐습니다. 전체 고지는 [captions.txt](app/src/main/assets/licenses/captions.txt)에 있고 앱에도 들어갑니다.

기기 안 받아쓰기 모델의 가중치는 바탕 모델과 같은 Apache License 2.0입니다. 전체 고지는 [on-device-stt.txt](app/src/main/assets/licenses/on-device-stt.txt)에 있고 앱에도 들어갑니다.

- 바탕 모델: [openai/whisper-small](https://huggingface.co/openai/whisper-small) (Hugging Face 배포본 Apache-2.0, [원본](https://github.com/openai/whisper) MIT, Copyright (c) 2022 OpenAI)
- AI 허브 음성: 이 연구는 과학기술정보통신부의 재원으로 한국지능정보사회진흥원의 지원을 받아 구축된 "구음장애 음성인식 데이터"를 활용하여 수행된 연구입니다. 본 연구에 활용된 데이터는 [AI 허브(aihub.or.kr)](https://aihub.or.kr/aihubdata/data/view.do?currMenu=115&topMenu=100&dataSetSn=608)에서 다운로드할 수 있습니다. 이 데이터는 한국지능정보사회진흥원의 사업결과입니다.
- 일반 한국어 음성: [Zeroth-Korean](https://www.openslr.org/40/), [FLEURS](https://huggingface.co/datasets/google/fleurs), [Simple Voice Questions](https://huggingface.co/datasets/google/mseb_svq) (모두 CC BY 4.0)

음성 클론 모델은 [MeloTTS](https://github.com/myshell-ai/MeloTTS), [OpenVoice V2](https://github.com/myshell-ai/OpenVoice)이며 모두 MIT입니다(Copyright (c) 2024 MyShell.ai). 배포자가 학습 음성의 출처를 밝히지 않았습니다. 발음 규칙과 사전까지 포함한 고지는 [on-device-voice.txt](app/src/main/assets/licenses/on-device-voice.txt)에 있습니다.
