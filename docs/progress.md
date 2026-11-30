# Progress by phase

기록일: 2026-11-30. 표기: **SW** = 빌드·자동 테스트로 확인, **HW** = 실기기 확인.

| Phase | SW | HW | 주요 결과물 |
|---|---|---|---|
| 0 Repository Analysis | 완료 | — | 기반 커밋 `e08cc8d`, 원본 빌드 성공, docs/upstream-analysis.md, docs/architecture.md |
| 1 Bluetooth HID PoC | upstream 재사용 | Pending | Linkpad HidService·Descriptor 그대로. 권한 수정(BLUETOOTH_ADVERTISE) |
| 2 Presentation Controls | 완료 | Pending | 프로필 3종, Next/Prev/Black/Exit, Ctrl/Cmd 구분 |
| 3 Native Laser | 완료 | Pending | Press-and-Hold, 순서 보장, Slides 토글 상태, Calibration, 예외 경로 정리 |
| 4 Presenter UI & Settings | 완료 | Pending | Present 탭(기본), 설정 시트, DataStore, 햅틱, 화면 유지, 세로 고정 |
| 5 Stabilization & Release | 일부 | Pending | lint baseline, release 빌드 확인. Lifecycle·장시간·Latency·호환성 실기기 시험 미실시 |

## Definition of Done

| 항목 | 상태 |
|---|---|
| Android APK 빌드 성공 | ✅ debug·release(unsigned) |
| Windows Bluetooth HID 연결 | ⏳ Hardware Validation Pending |
| macOS Bluetooth HID 연결 | ⏳ Hardware Validation Pending |
| PC 측 별도 소프트웨어 불필요 | ✅ 설계상 (표준 HID만 사용) |
| PowerPoint Windows / macOS 슬라이드 제어 | ⏳ Pending |
| Google Slides 슬라이드 제어 | ⏳ Pending |
| Gyroscope 기반 Air Mouse | ✅ SW / ⏳ HW |
| Native Laser 활성화·비활성화 | ✅ SW / ⏳ HW |
| Press-and-Hold Laser | ✅ SW / ⏳ HW |
| Sensitivity·Calibration | ✅ SW / ⏳ HW |
| 연결 해제·재연결 처리 | ✅ SW / ⏳ HW |
| Stuck Key·Modifier 방지 | ✅ SW (tapChord NonCancellable release, releaseAll) |
| Unit Test·Lint 통과 | ✅ 74/74, lint 통과(upstream baseline) |
| 실기기 호환성 결과 문서화 | ⏳ 표만 준비, 전부 Not Tested |

## 수정 파일 (upstream 대비)

- 신규: `domain/**`, `infrastructure/**`, `presentation/presenter/**`, 테스트 8개 클래스, docs, AGENTS.md, THIRD_PARTY_NOTICES.md
- 수정: `HidReportSender`(tapChord·discard·releaseAll·상한·인코더 사용), `AirMouseController`(suppressed), `HomeScreen`(Present 탭), `MainActivity`·`AndroidManifest`(BLUETOOTH_ADVERTISE), `HidDescriptors`(SDP 문자열만), `strings.xml`, `build.gradle.kts`(lint baseline, coroutines-test), `libs.versions.toml`, README, LICENSE(저작권 줄 추가)
- 기계적 변경: 패키지 `com.btremote.app` → `io.github.gaebobman.slidegyro`

## 남은 문제

1. 실기기 테스트 전무 (P0 4개 조합부터).
2. Connection State가 요구사항의 10단계(Unsupported/BluetoothDisabled/PermissionRequired/Registering…)보다 거칠다. Present 탭은 연결/미연결만 표시하고 세부 원인은 Connect 탭에 의존.
3. `tapMouseButton` 성공 여부가 부정확(upstream `tapMouseClick`이 결과를 반환하지 않음).
4. upstream lint 오류 20건(특히 Android 13+ 알림 권한 미요청) 미해결, baseline으로 동결.
5. 발표와 무관한 upstream 기능(TV·Media·Keyboard 탭, BootReceiver, QS Tile, 볼륨키 매핑, 전역 Air Mouse) 제거 여부 결정 필요.
6. 한글 IME 환경에서 단일 문자 단축키(L, B) 동작 미확인.
7. Debug APK 약 58 MB(material-icons-extended, 축소 없음). Release는 약 5 MB.
8. 센서 실제 샘플링 주기는 기기마다 다름(100 Hz 요청). 측정 필요.
