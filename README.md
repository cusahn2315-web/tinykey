# tinykey

> **천지인 포크 (`cusahn2315-web/tinykey`)** — 안드로이드 앱에 천지인(10키) 한글 자판을 더한 개인용 포크입니다. Play 스토어의 tinykey와 같이 설치할 수 있게 패키지 이름이 `com.saturnstudio.tinykey.cheonjiin`, 앱 이름이 `tinykey 천지인`이고, 설정 → 한글 자판에서 천지인과 두벌식을 오가요. 영문·숫자·기호는 그대로 쿼티입니다. 원본과 같이 GNU GPL v3.0 이상 라이선스를 따릅니다.
> APK는 GitHub Actions가 만들어 `tinykey-cheonjiin-debug-apk` artifact로 올립니다. 워크플로 파일은 `ci/android-apk.yml`에 있고, GitHub 웹에서 `.github/workflows/android-apk.yml`로 옮기면 Actions가 돌아요. 천지인 조합은 `android/app/src/main/java/com/saturnstudio/tinykey/Cheonjiin.kt`, 테스트는 `android/app/src/test/java/com/saturnstudio/tinykey/CheonjiinTest.kt`.

말로 쓰고, 손에 맞춰 치는 키보드. iPhone(iOS 18 이상)과 안드로이드(9 이상, arm64)에서 씁니다.

<p>
  <a href="https://testflight.apple.com/join/VsRWQfsf"><img src="docs/badges/testflight.png" alt="TestFlight에서 iPhone 베타 다운로드" height="80"></a>
  <a href="https://play.google.com/store/apps/details?id=com.saturnstudio.tinykey"><img src="https://play.google.com/intl/en_us/badges/static/images/badges/ko_badge_web_generic.png" alt="Google Play에서 다운로드" height="80"></a>
</p>

1. **구독 없는 받아쓰기.** 녹음도 인식도 전부 휴대폰 안에서 합니다.
2. **손에 맞춰지는 자판.** 엄지가 실제로 닿는 자리를 배워 키 모양을 바꿉니다.

A keyboard for iPhone and Android with push-to-talk dictation that never leaves the device (no subscription, no server), and letter keys that reshape to where your thumbs land. Korean and English.

- **누르고 말하고, 떼면 입력.** 위로 밀면 취소.
- **클라우드 없음.** 네트워크 코드, 계정, 분석 도구가 없습니다. 비행기 모드에서도 똑같이 동작합니다.
- **마이크는 누르는 동안에만** 켜집니다. 소리는 메모리에만 있다가 받아쓴 뒤 지워집니다. 더 빨리 시작하고 싶으면 설정에서 키보드가 열려 있는 동안 켜 두게 할 수 있습니다(기본은 꺼짐). 이때도 누르지 않는 동안의 소리는 쓰지 않습니다.
- **한국어·영어 자동 구분**, 또는 하나로 고정.
- **자판은 한글 두벌식과 영어 QWERTY.** 몇 줄만 쳐 보면 키가 손에 맞춰지고, 평소에 칠 때도 조금씩 배웁니다. 저장하는 것은 키마다 누른 자리의 평균뿐입니다.
- **붙여넣기 버튼(안드로이드).** 누르면 방금 복사한 글을 붙여넣고, 꾹 누르면 최근에 복사한 글 50개에서 고릅니다. 이 휴대폰에만 저장하고, 그 목록에서 지울 수 있습니다.

iPhone 17e에서 잰 값: 5초 음성을 0.25초(모델 로딩 포함), 70초 음성을 1.7초에 인식. 키보드 최대 메모리 106 MB.
갤럭시 S10+(2019)에서 잰 값: 5.3초 음성을 1.1초(모델 로딩 포함), 13초 음성을 1.4초에 인식.

## 동작 방식 (iPhone)

| 단계 | 하는 일 | 코드 |
| --- | --- | --- |
| 녹음 | 키보드 안의 보이지 않는 `WKWebView`가 `getUserMedia`로 마이크를 열고 16 kHz PCM을 넘김 | `Keyboard/WebMic.swift` |
| 언어 판별·인식 | [tinyasr](https://github.com/dkaraush/tinyasr) (Rust, C API) | `Shared/ASREngine.swift` |
| 입력 | `textDocumentProxy` | `Keyboard/KeyboardModel.swift` |
| 글자 자판 | 한글 조합, 키 배치와 손 맞춤, 터치 | `Shared/Hangul.swift`, `KeyLayout.swift`, `Typer.swift`, `LetterBoard.swift` |
| 앱 | 온보딩, 기록, 설정 | `App/` |

iOS는 키보드에서 일반 오디오 API로 녹음하는 것을 안정적으로 지원하지 않습니다. WebKit으로 녹음하는 방법은 [ios-keyboard-dictation](https://github.com/stephancill/ios-keyboard-dictation)에서 가져왔습니다. 공개 API만 쓰지만 Apple이 문서로 보장한 방법은 아니어서, iOS 업데이트로 막힐 수 있습니다.

**전체 접근 허용**이 필요합니다. 이 설정이 없으면 iOS가 키보드에 마이크를 주지 않습니다. 끈 상태에서도 글자 자판은 그대로 쓸 수 있습니다.

## 동작 방식 (안드로이드)

`android/`에 따로 있는 Kotlin 앱입니다. iPhone 앱과 코드를 나눠 쓰지는 않고, 인식 엔진과 모델, 화면과 동작이 같습니다. **인터넷 권한이 없어서** 앱이 무엇도 보낼 수 없습니다.

| 단계 | 하는 일 | 코드 (`android/app/src/main/java/com/saturnstudio/tinykey/`) |
| --- | --- | --- |
| 녹음 | `AudioRecord`, 16 kHz | `Mic.kt`, `Talk.kt` |
| 언어 판별·인식 | tinyasr (JNI) | `Engine.kt`, `../../../../cpp/tinykey.c` |
| 입력 | `InputMethodService`, `InputConnection` | `KeyboardService.kt` |
| 글자 자판 | 한글 조합, 키 배치와 손 맞춤, 터치 | `Hangul.kt`, `KeyLayout.kt`, `Typer.kt`, `LetterBoard.kt` |
| 앱 | 온보딩, 기록, 설정 (Compose) | `MainActivity.kt`, `Onboarding.kt`, `Home.kt` |

## 빌드 (iPhone)

Xcode, Rust, [XcodeGen](https://github.com/yonaskolb/XcodeGen)이 필요합니다.

```sh
git clone https://github.com/dkaraush/tinyasr
rustup target add aarch64-apple-ios aarch64-apple-ios-sim
TINYASR_SRC=$PWD/tinyasr ./scripts/build_tinyasr.sh   # 라이브러리와 모델 준비
xcodegen generate
open tinykey.xcodeproj
```

`Local.xcconfig` 파일을 만들어 `DEVELOPMENT_TEAM = 내팀ID` 한 줄을 넣고, `project.yml`의 번들 ID와 App Group을 자신의 것으로 바꾸세요. App Group은 `Shared/Shared.swift`와 두 `.entitlements`에도 있습니다.

## 빌드 (안드로이드)

Android Studio(SDK 36, NDK 27)와 Rust가 필요합니다.

```sh
rustup target add aarch64-linux-android
TINYASR_SRC=$PWD/tinyasr ./scripts/build_tinyasr_android.sh   # 라이브러리와 모델 준비
cd android && ./gradlew :app:installDebug
```

스토어용 빌드에 서명하려면 `android/signing.properties`(커밋하지 않음)가 필요합니다. 항목은 `android/app/build.gradle.kts`에 있습니다.

## 삼성 키보드 위 플로팅 '누르고 말하기' (`floating-voice/`)

기본 키보드는 삼성 키보드 그대로 두고, 삼성 키보드(`TYPE_INPUT_METHOD`)가 올라오면 작은 민트 `🎙` 캡슐 하나만 `TYPE_ACCESSIBILITY_OVERLAY`로 띄워 누르고 말해 지금 입력칸에 넣는 별도 앱입니다(패키지 `com.saturnstudio.tinykey.voice`, 앱 이름 `누르고 말하기`). 기존 `android/` 앱과는 별도 Gradle 프로젝트이며 `Vendor/tinyasr`와 `Models/`를 그대로 재사용합니다.

- 버튼: 114×99dp 알약(0.1.1의 88×76dp × 1.3). 대기 `🎙` / 녹음 빨간색+● 펄스 / 변환 `…` / 완료 체크.
- 기본 자리: 키보드 창 상단(툴바 포함) 10dp 위, 오른쪽 12dp 안쪽. 끌어서 화면 어디든(키보드·엔터 자리 위 포함) 옮길 수 있고, 마지막 자리를 절대 좌표로 기억합니다.
- 입력: `ACTION_SET_TEXT`(커서 자리에 끼워 넣기, 클립보드 미사용) 우선 → `ACTION_PASTE`(클립보드) 보조 → 실패하면 클립보드 복사 안내. 비밀번호 칸에서는 버튼을 숨기고 입력하지 않습니다.
- 온디바이스: `Engine.kt`·`Mic.kt`·`Talk.kt`·`tinykey.c`를 tinykey에서 그대로 가져왔고, 인터넷 권한이 없습니다.

```sh
cd floating-voice && ./gradlew :app:testDebugUnitTest :app:assembleDebug
# 기존 디버그 키스토어로 서명하려면
VOICE_DEBUG_KEYSTORE=/path/to/debug.keystore ./gradlew :app:assembleDebug
```

설치 후 앱을 열어 ① 마이크 권한 허용 → ② 접근성 서비스 켜기(One UI에서 막히면 앱 정보 → ⋮ → 제한된 설정 허용) 순서로 켜면 됩니다.

## 개인정보

[PRIVACY.md](PRIVACY.md)

## 라이선스

GPL-3.0-or-later (`LICENSE`). tinyasr와 그 모델도 같은 라이선스입니다. 함께 쓴 오픈소스는 `NOTICES.txt`(iPhone)와 `android/NOTICES.txt`에 있습니다.

Google Play 및 Google Play 로고는 Google LLC의 상표입니다. Apple 로고와 TestFlight는 Apple Inc.의 상표입니다.
