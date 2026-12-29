# T.mate

청각장애인을 위한 AI 음성 통화 Android 앱입니다. SKT FLY AI 8기 도란도란 1팀이 만들었습니다.

상대방의 말은 자막으로 보여 주고, 입력한 글은 음성으로 바꿔 상대방에게 들려줍니다. 이 저장소에는 Android 앱 코드가 있습니다.

| 저장소 | 역할 |
| --- | --- |
| frontend (현재 저장소) | Android 앱 |
| [backend](https://github.com/skt-dorandoran/backend) | 실시간 STT, 추천 답변, 말 보정, 음성 클론 API |
| [ai](https://github.com/skt-dorandoran/ai) | WhisperX 기반 STT 서버 |

## 주요 기능

- **1:1 음성 통화**: WebRTC로 통화하고, 앱이 백그라운드에 있어도 전화를 받을 수 있습니다.
- **실시간 자막**: 내 말과 상대방의 말을 각각 텍스트로 표시합니다.
- **직접 말하기**: 직접 말하거나 AI 추천 답변을 골라 음성으로 전달합니다.
- **AI 보정**: 말한 내용을 AI가 다듬으면 확인한 뒤 음성으로 전달합니다. 상대방이 알아듣지 못한 것으로 감지되면 이 모드로 자동 전환할 수 있습니다.
- **텍스트 통화**: 입력한 글이나 미리 저장한 원클릭 답변을 음성으로 전달합니다.
- **침묵 안내**: 대화가 끊기면 "잠시만요"를 음성으로 전달합니다.
- **음성 클론**: 세 문장을 녹음하면 내 목소리로 말할 수 있습니다.
- **전화 앱 기능**: 다이얼, 연락처 검색, 최근 기록을 제공하고 기본 전화 앱으로 설정할 수 있습니다.

## 시연 영상

카드 분실 신고 전화를 예로 든 [기능 시연 영상](https://www.youtube.com/watch?v=IDYq5XzOaw8)입니다. (2분 55초)

| 자막과 AI 추천 답변 | 텍스트 통화와 침묵 안내 | AI 보정 |
| :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/recommended-reply.gif" width="240" alt="상대방의 말이 자막으로 표시되고, 새로 받은 추천 답변 두 개 중 하나를 누르는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/text-call.gif" width="240" alt="잠시만요가 먼저 전달된 뒤, 입력한 문장을 보내는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/ai-correction.gif" width="240" alt="상대방이 되묻자 AI 보정 모드로 바뀌고, 스차벅스로 인식된 말을 스타벅스로 보정해 보내는 화면"> |

| 영상 위치 | 화면 | 사용 흐름 |
| --- | --- | --- |
| [0:04](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=4s) | 설정 | 통화가 연결되면 상대방에게 들려줄 안내 멘트를 고릅니다. |
| [0:15](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=15s) | 음성 클론 | 안내 문장 세 개를 읽어 내 목소리를 등록합니다. |
| [0:41](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=41s) | 다이얼, 모드 선택 | 전화를 걸고 직접 말하기, AI 보정, 텍스트 통화 중에서 고릅니다. |
| [0:56](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=56s) | 숫자 키패드 | 자막으로 ARS 안내를 읽고 번호를 누릅니다. |
| [1:12](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=72s) | 직접 말하기 | 새로고침 버튼을 누르면 대화에 맞는 추천 답변 두 개가 나오고, 하나를 누르면 음성으로 전달됩니다. |
| [1:36](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=96s) | 텍스트 통화 | 글을 입력해 음성으로 전달합니다. 침묵이 3초 이상 이어지면 "잠시만요"를 먼저 전달합니다. |
| [2:03](https://www.youtube.com/watch?v=IDYq5XzOaw8&t=123s) | AI 보정 | 자동 전환을 켜 두면 상대방이 두 번 되물을 때 이 모드로 바뀝니다. **보정 시작**을 누르고 바뀐 문장을 확인한 뒤 **보내기**를 누릅니다. |

영상과 화면은 2026년 2월 버전이며, 움직이는 화면은 시연에 쓴 화면 녹화를 자르고 이어 붙인 것입니다. 영상에는 이후 추가된 접속 코드 등록이 나오지 않습니다. AI 보정 자동 전환은 기본으로 꺼져 있으며, 사용하려면 **설정 > 이해실패 AI 보정 자동 전환**을 켭니다. 현재 사용 순서는 [사용 방법](#사용-방법)을 참고하세요.

## 화면

2026년 2월 화면입니다. 이후 접속 코드 입력 화면과 설정의 접속 코드 항목이 추가됐습니다.

| 약관 동의 | 다이얼 | 전화 수신 | 텍스트 통화 |
| :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-terms.png" width="180" alt="필수 약관 네 개에 동의하는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-dialer.png" width="180" alt="숫자 키패드와 통화 버튼이 있는 다이얼 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-incoming.png" width="180" alt="전화가 와서 거절과 응답 버튼이 표시된 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-text-call.png" width="180" alt="상대방의 말과 내가 보낸 말이 말풍선으로 표시된 텍스트 통화 화면"> |
| 처음 실행할 때 필수 약관에 동의합니다. | 번호를 눌러 전화를 겁니다. | **응답**을 누르면 연결됩니다. | 주고받은 말이 말풍선으로 쌓입니다. |

| 음성 클론 녹음 | 음성 클론 완료 | 안내 멘트 | 설정 |
| :---: | :---: | :---: | :---: |
| <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-voice-recording.png" width="180" alt="안내 문장을 읽고 녹음하는 음성 클론 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-voice-done.png" width="180" alt="목소리 등록이 완료됐다는 안내 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-intro-message.png" width="180" alt="통화 시작 안내 멘트를 네 가지 중에서 고르는 화면"> | <img src="https://raw.githubusercontent.com/skt-dorandoran/.github/main/profile/assets/screen-settings.png" width="180" alt="음성 클론, 원클릭 답변, 침묵 안내, AI 보정 자동 전환이 있는 설정 화면"> |
| 안내 문장 세 개를 읽습니다. | 등록한 목소리로 글을 읽어 줍니다. | 통화를 시작할 때 들려줄 말을 고릅니다. | 침묵 안내와 AI 보정 자동 전환을 켜고 끕니다. |

통화 중 자막, 추천 답변, AI 보정 화면은 [시연 영상](#시연-영상)에 있습니다.

## 구성

```mermaid
flowchart LR
    A[T.mate 앱] <-->|통화 연결 정보| S[시그널링 서버]
    A <-->|음성| P[상대방 앱]
    A -.->|"직접 연결이<br/>안 될 때"| T["STUN/TURN<br/>서버"]
    A <-->|음성, 자막| B[backend]
    A -->|WAV| W["WhisperX 서버<br/>(선택)"]
```

내장 TTS는 sherpa-onnx로 기기 안에서 음성을 만듭니다. 만든 음성은 커스텀 WebRTC 라이브러리가 마이크 소리와 섞어 상대방에게 보냅니다.

| 경로 | 내용 |
| --- | --- |
| `app/src/main/java/.../webrtc` | 통화 연결, 시그널링, 오디오 경로, TTS 주입 |
| `app/src/main/java/.../stt`, `tts` | 음성 인식과 음성 합성 |
| `app/src/main/java/.../ai`, `voiceclone` | 추천 답변, 말 보정, 음성 클론 API |
| `app/src/main/java/.../ui` | Compose 화면과 ViewModel |
| `app/src/main/cpp` | 네이티브 오디오 믹서 (JNI). 현재 믹싱은 커스텀 WebRTC가 처리하므로 앱에서 불러오지 않음 |
| `app/src/main/assets` | 음성 인식, 음성 합성 모델 |
| `app/libs` | 커스텀 WebRTC, sherpa-onnx AAR |
| `webrtc-build` | 커스텀 WebRTC 빌드에 쓴 도구와 결과물 |

## 빌드

### 준비물

| 항목 | 버전 |
| --- | --- |
| JDK | 17 |
| Android SDK Platform | 37.1 |
| Android SDK Build Tools | 36.0.0 |
| NDK | 28.2.13676358 |
| CMake | 3.22.1 |

앱은 Android 13(API 33) 이상에서 실행됩니다. `compileSdk`는 37.1, `targetSdk`는 36입니다. Gradle은 저장소의 wrapper가 내려받습니다.

저장소가 약 2.7GB입니다. 앱만 빌드한다면 `webrtc-build`를 빼고 받을 수 있습니다.

```sh
git clone --filter=blob:none --no-checkout https://github.com/skt-dorandoran/frontend.git
cd frontend
git sparse-checkout set --no-cone '/*' '!/webrtc-build/'
git checkout develop
```

### 설정

`.env.example`을 복사해 값을 채웁니다. `.env`는 커밋되지 않습니다.

```sh
cp .env.example .env
```

| 이름 | 필수 | 설명 | 값을 얻는 방법 |
| --- | --- | --- | --- |
| `API_BASE_URL` | O | backend HTTP 주소. `https://`로 시작 | backend를 배포한 주소 |
| `WS_BASE_URL` | O | 실시간 STT WebSocket 주소. `wss://`로 시작 | backend와 같은 도메인 |
| `SIGNALING_URL` | O | 통화 시그널링 WebSocket 주소. `wss://`로 시작 | 시그널링 서버를 배포한 주소 |
| `WHISPER_X_BASE_URL` | | WhisperX 서버 주소. 비우면 실시간 STT 결과만 사용. release 빌드는 `https://`만 가능하고 `http://`는 debug 빌드에서만 가능 | ai 저장소의 서버를 실행한 주소. 이 서버는 HTTP만 제공하므로 release에는 앞에 HTTPS 프록시(nginx, Caddy 등)를 둔 주소 |
| `STUN_URL` | | STUN 서버. 예) `stun:호스트:3478` | [coturn](https://github.com/coturn/coturn)을 설치한 서버 주소 |
| `TURN_URLS` | | TURN 서버. 여러 개면 쉼표로 구분 | coturn 서버 주소에 `?transport=udp` 또는 `?transport=tcp`를 붙임 |
| `TURN_USERNAME`, `TURN_PASSWORD` | | TURN 계정 | coturn 설정의 `user=이름:비밀번호` |

- 같은 이름의 환경 변수, `.env`, `local.properties` 순서로 값을 찾습니다.
- 필수 값이 비어 있어도 debug 빌드는 되지만 서버에 연결되지 않습니다. release 빌드는 실패합니다.
- **설정한 값은 APK에 들어가며 누구나 꺼내 볼 수 있습니다.** 외부에 공개하면 안 되는 키는 넣지 마세요.
- backend의 API는 접속 코드로 등록한 기기만 쓸 수 있습니다. 접속 코드는 앱 설정 값이 아니라 backend 운영자가 정해 사용자에게 알려 주는 값이므로 `.env`에 넣지 않습니다. 앱은 코드를 저장하지 않고, 등록 후 받은 토큰만 Android Keystore로 암호화해 보관합니다.
- release 빌드는 `https://`와 `wss://`만 허용합니다. 서버 주소가 `http://`나 `ws://`이면 빌드가 실패합니다. 로컬 HTTP 서버는 debug 빌드에서만 연결됩니다.

### 실행

Android Studio에서 저장소를 열어 실행하거나 명령줄에서 빌드합니다. 명령줄에서는 `ANDROID_HOME` 환경 변수나 `local.properties`의 `sdk.dir`에 SDK 경로를 지정합니다.

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest    # 단위 테스트
./gradlew lintDebug            # 정적 분석
```

### Docker로 빌드

JDK와 Android SDK를 설치하지 않고 빌드할 수 있습니다. Docker에 메모리 8GB, 디스크 20GB 이상을 할당하세요. 이미지를 만들 때 [Android SDK 라이선스](https://developer.android.com/studio/terms)에 동의하게 됩니다.

```sh
./build-app-docker.sh                     # debug APK 빌드
./build-app-docker.sh testDebugUnitTest   # 원하는 Gradle 작업 실행
```

## APK 자동 배포

`develop` 브랜치에 코드가 올라가면 GitHub Actions가 단위 테스트와 빌드를 거쳐 [Releases](https://github.com/skt-dorandoran/frontend/releases)에 서명된 APK를 올립니다. 문서만 바뀌면 실행되지 않으며, Actions 화면에서 직접 실행할 수도 있습니다.

처음 한 번 아래 설정이 필요합니다. 값이 빠지면 APK를 만들지 않고 필요한 이름을 알려 주며 실패합니다.

### 1. 서명 키 만들기

앱을 덮어써서 업데이트하려면 항상 같은 키로 서명해야 합니다. **키를 잃어버리면 기존 사용자는 앱을 지우고 다시 설치해야 하므로** 키스토어 파일과 비밀번호를 저장소 밖의 안전한 곳에 보관하세요.

```sh
keytool -genkeypair -v -storetype PKCS12 \
  -keystore ~/tmate-release.keystore -alias tmate \
  -keyalg RSA -keysize 4096 -validity 10000
```

### 2. GitHub에 값 등록

[GitHub CLI](https://cli.github.com)로 로그인한 뒤 저장소 폴더에서 실행합니다. 값은 실행 후 묻는 창에 입력합니다. 웹에서는 **Settings > Secrets and variables > Actions**에서 등록합니다.

```sh
base64 < ~/tmate-release.keystore | tr -d '\n' | gh secret set RELEASE_KEYSTORE_BASE64
gh secret set RELEASE_KEYSTORE_PASSWORD
gh secret set RELEASE_KEY_ALIAS      # 위 명령대로 만들었다면 tmate

gh variable set API_BASE_URL
gh variable set WS_BASE_URL
gh variable set SIGNALING_URL
```

| 종류 | 이름 | 필수 |
| --- | --- | --- |
| Secret | `RELEASE_KEYSTORE_BASE64`, `RELEASE_KEYSTORE_PASSWORD`, `RELEASE_KEY_ALIAS` | O |
| Secret | `TURN_USERNAME`, `TURN_PASSWORD` | |
| Variable | `API_BASE_URL`, `WS_BASE_URL`, `SIGNALING_URL` | O |
| Variable | `WHISPER_X_BASE_URL`, `STUN_URL`, `TURN_URLS` | |

Release의 APK는 누구나 받을 수 있어 **TURN 계정을 등록하면 그대로 공개됩니다.** 서버가 짧게 쓰는 TURN 계정을 발급하도록 바꾸기 전에는 등록하지 않는 것을 권장합니다. 등록하지 않으면 두 기기가 직접 연결되지 않는 네트워크에서는 통화가 안 될 수 있습니다.

### 로컬에서 서명된 APK 만들기

`.env`에 아래 값을 추가하고 `./gradlew assembleRelease`를 실행합니다. 값이 없으면 서명되지 않은 APK가 만들어집니다.

```
RELEASE_KEYSTORE_FILE=/절대/경로/tmate-release.keystore
RELEASE_KEYSTORE_PASSWORD=
RELEASE_KEY_ALIAS=tmate
```

## 사용 방법

통화하려면 두 기기에 앱을 설치하고 같은 서버에 연결해야 합니다.

1. 약관에 동의하고 운영자에게 받은 접속 코드를 입력한 뒤 전화, 연락처, 마이크, 알림 권한을 허용합니다.
2. **설정 > 내 번호 설정**에서 내 번호를 확인합니다. 이 번호로 걸려 온 전화만 받습니다.
3. 다이얼 화면에서 상대방 번호를 입력해 전화를 겁니다.
4. 전화가 오면 수신 화면이나 알림에서 **응답**을 눌러 받습니다. 누르기 전에는 연결되지 않습니다.
5. 통화가 연결되면 **직접 말하기**, **AI 보정**, **텍스트 통화** 중에서 고릅니다.

접속 코드를 건너뛰어도 전화는 되지만 자막과 AI 기능은 쓸 수 없습니다. 나중에 **설정 > 접속 코드**에서 등록할 수 있습니다. 통화 화면에 접속 코드를 다시 입력하라는 안내가 나오면 등록이 만료됐거나 취소된 것입니다. 통화가 끝난 뒤 **설정 > 접속 코드**에서 다시 입력하세요. 코드를 다시 등록하거나 앱을 다시 설치하면 서버가 다른 기기로 보므로 음성 클론은 새로 학습해야 합니다.

글자 크기, 통화 시작 안내 멘트, 원클릭 답변, 음성 클론은 설정에서 바꿀 수 있습니다.

## 주요 라이브러리

| 라이브러리 | 버전 | 용도 |
| --- | --- | --- |
| Kotlin | 2.5.0 | 언어, Compose 컴파일러 |
| Android Gradle Plugin / Gradle | 9.4.1 / 9.8.1 | 빌드 |
| Jetpack Compose BOM | 2026.12.00 | 화면 |
| AndroidX Core, Activity, Lifecycle, Navigation | 1.20.0, 1.13.1, 2.11.1, 2.10.2 | 앱 기반, 화면 이동 |
| OkHttp | 4.12.1 | HTTP, WebSocket |
| Kotlin Coroutines | 1.11.0 | 비동기 처리 |
| WebRTC | 커스텀 빌드 (`webrtc-custom.aar`) | 통화, TTS 주입 |
| sherpa-onnx | 1.12.24 | 기기 내 음성 합성 |

WebRTC는 TTS 주입 기능을 추가한 커스텀 빌드이므로 공개 배포판으로 바꾸면 동작하지 않습니다.

## 역할 분담

git 커밋 이력에서 확인되는 작업만 적었습니다.

| 작성자 | 작업 |
| --- | --- |
| [한재용](https://github.com/rigizer) | 프로젝트 구성, WebRTC 통화와 커스텀 빌드, STT/TTS, 음성 클론 연동, AI 보정과 침묵 안내, 전화 앱 기능 |
| [서채영](https://github.com/szzairong) | 온보딩, 설정, 음성 클론, 수신 화면, 추천 답변, 텍스트 통화 디자인 |
| [윤아영](https://github.com/azeroo0) | 다이얼 키패드, 원클릭 답변 화면, 전화번호 표시 |
| [윤수용](https://github.com/Richardyun01) | 텍스트 통화 키패드와 말풍선, AI 보정 모드 화면 |

## 문서

- [커스텀 WebRTC 사용 가이드](WEBRTC_CUSTOM_BUILD_GUIDE.md)
- [TTS WebRTC 네이티브 믹싱 문제 해결 기록](TTS_WebRTC_Mixing_Solution.md)
- [왜 커스텀 WebRTC에서만 TTS 믹싱이 동작하는가?](TTS_WebRTC_Mixing_Why_Custom_Works.md)
- [음성 병합(Voice Merge) 작업 히스토리](voice_merge_history.md)
- [STT 문장단위 개선 정리](STT_문장단위_개선_정리.md)
- [STT 에코 유입 차단 조치 정리](STT_에코_유입_차단_조치_정리.md)

## 라이선스

[MIT](LICENSE)
