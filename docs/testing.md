# Testing

## 자동 테스트 (JVM, 2026-11-30)

`./gradlew test` → **80 tests, 0 failures** (JDK 17.0.21, Gradle 8.9). 물리 Bluetooth·센서 없이 Fake 포트로 실행한다. 이 결과는 소프트웨어 검증이며 하드웨어 검증이 아니다.

| 클래스 | 건수 | 검증 내용 |
|---|---|---|
| `HidDescriptorTests` (upstream) | 4 | Descriptor 비어 있지 않음, Report ID 고유, 문자→키코드 |
| `HidDescriptorLayoutTest` | 6 | Descriptor 파싱: Report 1/2/3 길이 = 8/5/2 B, 상대축 −127..127, modifier bit 순서, domain usage = upstream HidKeyCode |
| `HidReportEncoderTest` | 7 | Ctrl+L / Cmd+A 인코딩, Release = 전부 0, Mouse 클램프·2의 보수, 버튼 마스크, Consumer LE |
| `ShortcutMapperTest` | 5 | 3개 프로필 × 6개 명령, Ctrl/Cmd 구분, Slides 토글, 저장 키 왕복 |
| `OrientationMathTest` | 10 | 빔 방위각·고도 부호, 비틀어 쥐기·들기 무관(실기기 회귀), roll 무시, 방위각 ±180° 래핑, 수직 근처 감쇠, **자이로 투영 = 쿼터니언 경로** |
| `MotionProcessorTest` | 14 | Direct: 각도 정비례, 느린 이동 보존, 원위치 복귀, 떨림 억제 / Accelerated: 아래 | px/deg 감도, 축 방향, 반전, Dead Zone(0.5°/s drift 10초 → 0 px), 스케일 Dead Zone, Low-pass, 가속, bias, 비정상 dt |
| `DeltaAccumulatorTest` | 6 | 소수부 보존, 음수 절삭, ±127 분할(300 → 127,127,46), 대기량 상한, clear, NaN |
| `BiasEstimatorTest` | 3 | 평균, 움직임 거부, 샘플 부족 |
| `PresentationSessionControllerTest` | 24 | 아래 통합 시나리오 |

### 통합 시나리오 (Fake Bluetooth transport)

| 요구 시나리오 | 테스트 |
|---|---|
| Laser Activate → Motion → Deactivate 순서 | `laserActivateMotionDeactivateOrdering`, `noMotionAfterRelease` |
| Activate 중 연결 해제 | `disconnectWhileActivatingDoesNotStartTracking` |
| Tracking 중 연결 해제 / Queue 초기화 | `disconnectDuringTrackingStopsAndClears` |
| Tracking 중 Touch Cancel | `touchCancelDeactivates` |
| Tracking 중 Activity Pause | `activityPauseStopsSensorImmediatelyThenDeactivates` |
| Keyboard Report 전송 실패 | `keyboardFailureMarksUnknownAndNeverRetries` |
| Bluetooth 재연결 | `googleSlidesUnknownAfterReconnectDoesNotToggle` |
| Profile 변경 시 상태 초기화 | `profileChangeDuringLaserDeactivatesWithOldProfile` |
| 중복 Touch Event | `duplicateLaserDownIsIgnored`, `quickTapStillPairsOnAndOff` |
| Google Slides Toggle 상태 | `googleSlidesToggleTracksAssumedState`, `googleSlidesManualToggle` |
| 슬라이드 1탭 = 1회, 바운스 | `slideNavigationOneReportPairPerTapAndDebounced` |
| 센서 주기 ≠ Report 주기 | `reportRateIsIndependentOfSensorRate`, `largeMotionIsSplitAcrossReports` |
| 센서 없는 기기 | `touchpadFallbackWithoutSensor` |
| Calibration | `calibrationStoresBiasAndRejectsWhileTracking` |

## Lint

`./gradlew lint` 통과. upstream 기존 지적 77건(오류 20, 경고 57)은 `app/lint-baseline.xml`에 동결. 새로 작성한 `domain/`, `infrastructure/`, `presentation/` 코드의 lint 오류·경고는 0건.

## Release 빌드

`./gradlew assembleRelease` 성공(R8 축소, 서명 안 됨, 약 5 MB). R8 결과물을 기기에서 실행해 보지는 않았다.

## 실기기 테스트 절차

1. 호스트에서 기존 "SlideGyro"/"Linkpad" 페어링 삭제.
2. 휴대폰: 앱 설치 → 권한 허용 → Connect 탭 → 호스트 선택 (또는 호스트 Bluetooth 설정에서 휴대폰 추가).
3. 호스트: 메모장 등에서 Present 탭의 Next/Previous로 화살표 입력 확인 → Mouse 모드로 커서 이동 확인.
4. PowerPoint/Slides 슬라이드 쇼 시작, 발표 창 클릭해 포커스.
5. docs/compatibility.md 시나리오를 순서대로 수행하고 결과·기기·OS 버전을 표에 기록.

## Latency 측정 방법 (미측정)

목표: Motion-to-Pointer P95 ≤ 100 ms, Slide Command ≤ 150 ms. **측정하지 않았으므로 달성 여부를 주장하지 않는다.**

- 장비: 240 fps 이상 촬영 가능한 카메라 1대.
- Slide: 휴대폰 화면 터치와 호스트 화면 전환을 한 화면에 담아 촬영 → 프레임 차 × (1000/fps) ms. 30회 이상, P95 산출.
- Motion: 휴대폰을 책상 위 고정 → 손가락으로 툭 쳐서 회전 시작 프레임과 포인터 움직임 시작 프레임 차. 30회 이상.
- 기록 항목: 휴대폰 모델, Android 버전, 호스트, Report Rate 설정, Smoothing 값.
