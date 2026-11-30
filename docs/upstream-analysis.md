# Upstream analysis — Linkpad

| 항목 | 값 |
|---|---|
| 저장소 | https://github.com/Devdas-gupta/linkpad |
| 기반 커밋 | `e08cc8daa8db87dba74f8e823f7dd84443ca6788` (main HEAD, 2026-07-02) |
| 라이선스 | MIT, Copyright (c) 2026 Devdas Kumar — 확인 완료, LICENSE에 고지 유지 |
| 빌드 도구 | Gradle 8.9 wrapper, AGP 8.5.2, Kotlin 1.9.23, Compose BOM 2024.04.01, Hilt 2.51.1 |
| SDK | compileSdk/targetSdk 35, minSdk 28 (요구사항 API 28+와 일치) |
| 원본 빌드 결과 | `./gradlew assembleDebug testDebugUnitTest` **성공** (JDK 17.0.21, 2026-11-30). JDK 25에서는 AGP 8.5가 동작하지 않음 |
| 원본 테스트 | `HidDescriptorTests` 4건, 통과 |
| 원본 lint | 오류 20건 (아래 "기존 문제") |

## 구조

```
com.btremote.app (→ io.github.gaebobman.slidegyro 로 패키지명만 변경)
├─ bluetooth/   HidService(Foreground Service, registerApp/connect/콜백), HidServiceController(바인딩),
│               HidReportSender(Report 전송·마우스 coalesce 루프), HidDescriptors(Report Descriptor),
│               BluetoothManager(스캔·페어링 목록), ConnectionState, BootReceiver, QS Tile
├─ sensor/      AirMouseSensor(GAME_ROTATION_VECTOR/GYRO → dx,dy), AirMouseController(앱 전역 Air Mouse)
├─ data/        PreferencesRepository, HostProfileRepository, PairedDeviceRepository (DataStore)
└─ ui/          Home(탭), Connect, Touchpad, Keyboard, AirMouse, Media, TV, Settings, Onboarding
```

## 재사용 / 수정 / 제외

| 모듈 | 판단 | 근거 |
|---|---|---|
| `HidService` (등록·연결·콜백·자동 재연결·Discoverable 요청) | **그대로 재사용** | 콜백 기반 상태 확인, onGetReport/onSetReport 응답, ACL 끊김 감지가 이미 구현됨 |
| `HidDescriptors.COMBINED_DESCRIPTOR` | **그대로 재사용 (바이트 무변경)** | Keyboard(ID 1, 8 B) / Mouse(ID 2, 5 B, 상대 ±127) / Consumer(ID 3) 분리. 요구사항 충족. SDP 이름 문자열만 변경 |
| `HidReportSender` | **수정** | 키 Press/Release·Mouse coalesce 재사용. 추가: `tapChord`(항상 Release, 성공 여부 반환), `discardPendingMotion`, `releaseAll`, 대기 Motion 상한(원본은 ±127 초과분을 무한 재적재) |
| `AirMouseSensor` | **참고만, 재사용 안 함** | Euler 각 차분(azimuth/pitch)은 짐벌락·롤 의존이 있고 센서 주기 = 전송 주기. 요구사항(쿼터니언 상대 회전, 주기 분리, 보정)에 맞춰 `domain/motion` 새로 작성 |
| `AirMouseController` | **수정(최소)** | 앱 전역 Air Mouse가 발표 중 이중 입력하지 않도록 `suppressed` 플래그 추가 |
| `BluetoothManager`, Connect 화면, ConnectionBar | **그대로 재사용** | 페어링 목록·검색·연결·해제·Forget 제공 |
| DataStore 저장소들 | **재사용** + 발표 전용 `PresenterSettingsRepository` 추가 | 기존 AppPreferences(30여 필드)를 건드리지 않음 |
| Touchpad/Keyboard/Media/TV/AirMouse 탭 | **유지(미사용)** | 동작 중인 기능 삭제는 이번 범위 밖. 제거 후보로 기록 |
| BootReceiver, QS Tile, 볼륨키 매핑 | **유지(미사용)** | 발표 MVP와 무관. 제거 후보 |
| Onboarding | 유지 | 문구가 Linkpad 기준 — 후속 정리 대상 |

## 기존 문제 (upstream에서 물려받음)

1. **lint 오류 20건**: `MissingPermission` 17건(HidService, ConnectionState.deviceName, QS Tile), `NotificationPermission`(Android 13+ POST_NOTIFICATIONS 미요청), `StartActivityAndCollapseDeprecated`, `FlowOperatorInvokedInComposition`(MainActivity). → `app/lint-baseline.xml`로 동결, 새 오류만 실패.
2. **BLUETOOTH_ADVERTISE 제거**: 원본은 "BLE 광고와 무관"이라며 제거했으나 API 31+에서 `ACTION_REQUEST_DISCOVERABLE`에 필요. → 복원.
3. **대기 Motion 무한 증가**: coalesce 루프가 클램프 초과분을 다시 더함. → 상한 추가.
4. 키 상태 로그(`sendKeyboardState`의 Log.d)가 입력 키를 로그에 남김. → 제거.
5. Android 9~11에서 앱 내 기기 검색은 위치 권한이 필요하지만 요청하지 않음. 호스트 쪽에서 페어링하면 문제없음. → 미수정, 문서화.
6. `BootReceiver`가 부팅 시 Foreground Service를 시작하지만 연결 전에는 startForeground를 호출하지 않음(Android 12+에서 예외 가능성). → 미수정, 실기기 확인 필요.
