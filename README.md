# tinykey

말로 쓰고, 손에 맞춰 치는 iPhone 키보드.

1. **구독 없는 받아쓰기.** 녹음도 인식도 전부 iPhone 안에서 합니다.
2. **손에 맞춰지는 자판.** 엄지가 실제로 닿는 자리를 배워 키 모양을 바꿉니다.

An iPhone keyboard with push-to-talk dictation that never leaves the device (no subscription, no server), and letter keys that reshape to where your thumbs land. Korean and English.

- **누르고 말하고, 떼면 입력.** 위로 밀면 취소.
- **클라우드 없음.** 네트워크 코드, 계정, 분석 도구가 없습니다. 비행기 모드에서도 똑같이 동작합니다.
- **마이크는 누르는 동안에만** 켜집니다. 소리는 메모리에만 있다가 받아쓴 뒤 지워집니다.
- **한국어·영어 자동 구분**, 또는 하나로 고정.
- **자판은 한글 두벌식과 영어 QWERTY.** 몇 줄만 쳐 보면 키가 손에 맞춰지고, 평소에 칠 때도 조금씩 배웁니다. 저장하는 것은 키마다 누른 자리의 평균뿐입니다.

iPhone 17e에서 잰 값: 5초 음성을 0.25초(모델 로딩 포함), 70초 음성을 1.7초에 인식. 키보드 최대 메모리 106 MB.

## 동작 방식

| 단계 | 하는 일 | 코드 |
| --- | --- | --- |
| 녹음 | 키보드 안의 보이지 않는 `WKWebView`가 `getUserMedia`로 마이크를 열고 16 kHz PCM을 넘김 | `Keyboard/WebMic.swift` |
| 언어 판별·인식 | [tinyasr](https://github.com/dkaraush/tinyasr) (Rust, C API) | `Shared/ASREngine.swift` |
| 입력 | `textDocumentProxy` | `Keyboard/KeyboardModel.swift` |
| 글자 자판 | 한글 조합, 키 배치와 손 맞춤, 터치 | `Shared/Hangul.swift`, `KeyLayout.swift`, `Typer.swift`, `LetterBoard.swift` |
| 앱 | 온보딩, 기록, 설정 | `App/` |

iOS는 키보드에서 일반 오디오 API로 녹음하는 것을 안정적으로 지원하지 않습니다. WebKit으로 녹음하는 방법은 [ios-keyboard-dictation](https://github.com/stephancill/ios-keyboard-dictation)에서 가져왔습니다. 공개 API만 쓰지만 Apple이 문서로 보장한 방법은 아니어서, iOS 업데이트로 막힐 수 있습니다.

**전체 접근 허용**이 필요합니다. 이 설정이 없으면 iOS가 키보드에 마이크를 주지 않습니다. 끈 상태에서도 글자 자판은 그대로 쓸 수 있습니다.

## 빌드

iOS 26 이상, Xcode, Rust, [XcodeGen](https://github.com/yonaskolb/XcodeGen)이 필요합니다.

```sh
git clone https://github.com/dkaraush/tinyasr
rustup target add aarch64-apple-ios aarch64-apple-ios-sim
TINYASR_SRC=$PWD/tinyasr ./scripts/build_tinyasr.sh   # 라이브러리와 모델 준비
xcodegen generate
open tinykey.xcodeproj
```

`Local.xcconfig` 파일을 만들어 `DEVELOPMENT_TEAM = 내팀ID` 한 줄을 넣고, `project.yml`의 번들 ID와 App Group을 자신의 것으로 바꾸세요. App Group은 `Shared/Shared.swift`와 두 `.entitlements`에도 있습니다.

## 개인정보

[PRIVACY.md](PRIVACY.md)

## 라이선스

GPL-3.0-or-later (`LICENSE`). tinyasr와 그 모델도 같은 라이선스입니다. 함께 쓴 오픈소스는 `NOTICES.txt`에 있습니다.
