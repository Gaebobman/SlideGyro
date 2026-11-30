# Progress by phase

기록일: 2026-11-30. 표기: **SW** = 빌드·자동 테스트로 확인, **HW** = 실기기 확인 (Galaxy S26 Ultra, Android 17 × Windows 11).

| Phase | SW | HW | 주요 결과물 |
|---|---|---|---|
| 0 Repository Analysis | 완료 | — | 기반 커밋 `e08cc8d`, 원본 빌드 성공, docs/upstream-analysis.md, docs/architecture.md |
| 1 Bluetooth HID PoC | upstream 재사용 | Windows 11 Pass | Linkpad HidService·Descriptor 그대로. 권한 수정(BLUETOOTH_ADVERTISE) |
| 2 Presentation Controls | 완료 | Pending | 프로필 3종, Next/Prev/Black/Exit, Ctrl/Cmd 구분 |
| 3 Native Laser | 완료 | Pending | Press-and-Hold, 순서 보장, Slides 토글 상태, Calibration, 예외 경로 정리 |
| 4 Presenter UI & Settings | 완료 | Pending | Present 탭(기본), 설정 시트, DataStore, 햅틱, 화면 유지, 세로 고정 |
| 5 Stabilization & Release | 일부 | Pending | lint baseline, release 빌드 확인. Lifecycle·장시간·Latency·호환성 실기기 시험 미실시 |

## Definition of Done

| 항목 | 상태 |
|---|---|
| Android APK 빌드 성공 | ✅ debug·release(unsigned) |
| Windows Bluetooth HID 연결 | ✅ Windows 11 (앱을 연 채 페어링하는 조건) |
| macOS Bluetooth HID 연결 | ⏳ Hardware Validation Pending |
| PC 측 별도 소프트웨어 불필요 | ✅ 설계상 (표준 HID만 사용) |
| PowerPoint Windows / macOS 슬라이드 제어 | ⏳ Pending |
| Google Slides 슬라이드 제어 | ⏳ Pending |
| Gyroscope 기반 Air Mouse | ✅ SW / ✅ HW (Windows 11, 조작감은 사용자 평가) |
| Native Laser 활성화·비활성화 | ✅ SW / ⏳ HW |
| Press-and-Hold Laser | ✅ SW / ⏳ HW |
| Sensitivity·Calibration | ✅ SW / ⏳ HW |
| 연결 해제·재연결 처리 | ✅ SW / ⏳ HW |
| Stuck Key·Modifier 방지 | ✅ SW (tapChord NonCancellable release, releaseAll) |
| Unit Test·Lint 통과 | ✅ 80/80, lint 통과(upstream baseline) |
| 실기기 호환성 결과 문서화 | ⏳ 표만 준비, 전부 Not Tested |

## 수정 파일 (upstream 대비)

- 신규: `domain/**`, `infrastructure/**`, `presentation/presenter/**`, 테스트 8개 클래스, docs, AGENTS.md, THIRD_PARTY_NOTICES.md
- 수정: `HidReportSender`(tapChord·discard·releaseAll·상한·인코더 사용), `AirMouseController`(suppressed), `HomeScreen`(Present 탭), `MainActivity`·`AndroidManifest`(BLUETOOTH_ADVERTISE), `HidDescriptors`(SDP 문자열만), `strings.xml`, `build.gradle.kts`(lint baseline, coroutines-test), `libs.versions.toml`, README, LICENSE(저작권 줄 추가)
- 기계적 변경: 패키지 `com.btremote.app` → `io.github.gaebobman.slidegyro`

## 실기기 테스트 후 변경 (2026-11-30)

- 디자인: 따뜻한 중립색 + 클레이 포인트, 세리프 제목, 하단 탭 단일 강조색, Present 화면 재구성 (세그먼트 프로필, 한 줄 상태, 동심원 레이저 버튼)
- 볼륨 키: 아래 = 누르는 동안 레이저, 위 = 다음 슬라이드 (`PresenterKeyRouter`, Present 화면·연결 상태에서만)
- 앱 안 페어링 안내 + 검색 허용 버튼
- 포인터: Direct(각 변위 1:1) 기본, Accelerated 선택 가능
- 빔 기하: 윗변(기본) 또는 뒷면에서 나가는 빔의 방위각·고도 변화 사용, 비틀어 쥐어도 축이 섞이지 않음

## 남은 문제

1. 실기기 테스트: 슬라이드 이동·레이저 ON/OFF·Blank·한글 IME·macOS 개별 확인 미기록.
1. HidService(upstream)가 로그에 호스트 MAC 주소 전체를 남긴다(`Log.i`). 요구사항(식별 정보 노출 최소화) 위반 — 마스킹 필요.
1. 뒤로 가기로 앱을 닫으면 HID 등록이 해제됨(upstream 동작). 페어링 중 혼동의 원인.
2. Connection State가 요구사항의 10단계(Unsupported/BluetoothDisabled/PermissionRequired/Registering…)보다 거칠다. Present 탭은 연결/미연결만 표시하고 세부 원인은 Connect 탭에 의존.
3. `tapMouseButton` 성공 여부가 부정확(upstream `tapMouseClick`이 결과를 반환하지 않음).
4. upstream lint 오류 20건(특히 Android 13+ 알림 권한 미요청) 미해결, baseline으로 동결.
5. 발표와 무관한 upstream 기능(TV·Media·Keyboard 탭, BootReceiver, QS Tile, 볼륨키 매핑, 전역 Air Mouse) 제거 여부 결정 필요.
6. 한글 IME 환경에서 단일 문자 단축키(L, B) 동작 미확인.
7. Debug APK 약 58 MB(material-icons-extended, 축소 없음). Release는 약 5 MB.
8. 센서 실제 샘플링 주기는 기기마다 다름(100 Hz 요청). 측정 필요.
