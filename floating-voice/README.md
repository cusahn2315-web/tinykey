# 누르고 말하기 — 삼성 키보드 위 플로팅 받아쓰기

기본 키보드는 삼성 키보드 그대로 두고, 삼성 키보드가 올라오면 **작은 민트 `🎙` 캡슐 하나**만 화면에 띄워
누르고 말하면 온디바이스(tinyasr)로 받아써서 지금 포커스된 입력칸에 넣는 별도 앱입니다.

- 패키지: `com.saturnstudio.tinykey.voice` (앱 이름 `누르고 말하기`) — `com.saturnstudio.tinykey.cheonjiin`(tinykey 천지인)과 같이 설치 가능
- `minSdk 28`, `targetSdk 36`, `arm64-v8a`
- 인터넷 권한 없음. 모든 녹음·인식은 휴대폰 안에서만 처리합니다.

## 동작

| 단계 | 하는 일 | 코드 |
| --- | --- | --- |
| 키보드 감지 | `AccessibilityWindowInfo.TYPE_INPUT_METHOD` 창이 있을 때만 오버레이 표시, 사라지면 제거. 비밀번호 칸이면 숨김 | `FloatingVoiceService.kt` |
| 버튼 | `TYPE_ACCESSIBILITY_OVERLAY` 114×99dp 민트 캡슐(0.1.1의 88×76dp × 1.3, 아이콘·점·그림자도 같은 비율). 대기 `🎙`, 녹음 빨간색+● 펄스, 변환 `…`, 완료 체크 | `FloatingTalkButton.kt`, `OverlayPlacement.kt` |
| 위치 | 기본은 키보드 창 상단(툴바 포함) 10dp 위·오른쪽 12dp. 터치 슬롭 이상 끌면 버튼이 따라오고, 녹음은 끌기 시작할 때 끊지 않고 손을 뗄 때 취소됨(0.1.2). 손을 떼면 절대 좌표를 `SharedPreferences`에 저장해 화면 어디든(키보드·엔터 자리 위 포함) 그대로 다음에 표시 | `DragClassifier.kt`, `FloatingGesture.kt`, `OverlayPlacement.kt` |
| 녹음·인식 | `Engine.kt`·`Mic.kt`·`Talk.kt`·`cpp/tinykey.c`·`Models/`를 tinykey에서 그대로 재사용 | (복사) |
| 입력 | ① `ACTION_SET_TEXT`(커서/선택 영역 기준으로 새 글 조립 — 클립보드를 건드리지 않아 삼성 시스템의 '클립보드에 복사되었습니다/연결된 기기에 복사되었습니다' 팝업이 뜨지 않음, 필드 전체 글을 읽을 수 있을 때만) → ② 클립보드 + `ACTION_PASTE`(0.8초 뒤 원래 클립보드 복원) → ③ 둘 다 실패하면 클립보드 복사 + 안내 | `VoiceInserter.kt`, `InsertPlanner.kt`, `InsertPlan.kt` |
| 마이크 제약 | `foregroundServiceType="microphone"` FGS를 앱 화면(포그라운드)에서 시작해 유지. 백그라운드에서 필요해지면 1×1 투명 `MicProxyActivity`로 잠깐 앞에 나와 시작 (Android 14/15의 백그라운드 FGS 시작 금지 우회) | `VoiceForegroundService.kt`, `MicProxyActivity.kt` |

## 설정 (앱 열면 한 페이지)

1. **마이크 권한 허용**
2. **접근성 서비스 켜기** — 설정 → 접근성 → 설치된 앱 → 누르고 말하기 → 켜기
   (One UI에서 막히면: 앱 정보 → 오른쪽 위 ⋮ → 제한된 설정 허용)
3. **테스트 입력칸** — 눌러서 삼성 키보드를 띄우고 `🎙` 버튼을 눌러 확인

## 빌드·테스트

저장소 루트에 `Vendor/tinyasr/android/arm64-v8a/libtinyasr.a`와 `Models/` 4개(`ko.tzf`, `en-es-it-pt.tzf`, `silero_vad.onnx`, `tinylid.bin`)가 준비돼 있어야 합니다.

```sh
cd floating-voice
./gradlew :app:testDebugUnitTest :app:assembleDebug
# 기존 디버그 키스토어로 서명
VOICE_DEBUG_KEYSTORE=/path/to/debug.keystore ./gradlew :app:assembleDebug
```

단위 테스트(43개): `DragClassifierTest`(누름/끌기 판별 8), `FloatingGestureTest`(끌어도 손 뗄 때까지 녹음 유지 8), `OverlayPlacementTest`(1.3배 크기·기본/저장 위치·클램핑 13), `InsertPlannerTest`(커서/선택 삽입 8), `InsertPlanTest`(입력 경로 순서 6).

GPL-3.0-or-later. tinyasr와 모델은 저장소 루트 라이선스·`NOTICES.txt`를 따릅니다.
