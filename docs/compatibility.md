# Compatibility test report

기록일: 2026-11-30. 1차 실기기 테스트(Galaxy S26 Ultra × Windows 11)를 반영했다. 표시하지 않은 항목은 아직 `Not Tested`.

상태 표기: `Pass` / `Fail` / `Partial` / `Not Tested`

## Android 기기

| 기기 | Android | HID Device Profile | 센서 경로 | 결과 | 비고 |
|---|---|---|---|---|---|
| Galaxy S26 Ultra (SM-S948N) | 17 (API 37) | Pass (`registerApp` → registered=true) | GAME_ROTATION_VECTOR, 실측 약 100 Hz (Calibration 1초 99샘플) | Pass (설치·실행·크래시 없음) | 무선 디버깅으로 설치. 센서: LSM6DSV 가속도·자이로, QTI Rotation/Game Rotation Vector |

## Host × Application

| OS | Application | Priority | 페어링 | 슬라이드 이동 | 레이저 ON/OFF | Air Mouse | 결과 |
|---|---|---|---|---|---|---|---|
| Windows 11 | PowerPoint Desktop | P0 | Pass (조건부, 아래 1) | Not Tested | Not Tested | Pass (Air Mouse 커서 이동 확인) | Partial |
| macOS | PowerPoint Desktop | P0 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| Windows 11 | Google Slides / Chrome | P0 | Pass (조건부, 아래 1) | Not Tested | 사용자 시험 중, 개별 확인 기록 없음 | Pass (사용자 평가: 윗변 빔 방식 "훨씬 낫다") | Partial |
| macOS | Google Slides / Chrome | P0 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| Windows 10 | PowerPoint Desktop | P1 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| Windows 11 | Google Slides / Edge | P1 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| macOS | Google Slides / Safari | P2 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |

## 시나리오

| 시나리오 | 결과 |
|---|---|
| 신규 Bluetooth 페어링 | **Partial** — 앱을 떠난 상태로 시스템 설정에서 페어링하면 Windows가 일반 휴대폰으로 등록하고 HID 연결이 15초 후 타임아웃(2회). 기존 페어링 제거 후 앱을 연 채 검색 허용 → Windows에서 장치 추가 시 Pass |
| 기존 장치 재연결 | Pass — 앱 재설치 후 자동 재연결 약 1초 (4회) |
| Next / Previous Slide (길게 눌러도 1장) | Not Tested |
| Laser Activate / Deactivate | Not Tested |
| Air Mouse 이동 | Pass — Windows 커서 좌표 변화로 확인. 조작감은 아래 2 |
| 버튼을 놓은 뒤 커서 정지 | Not Tested |
| 장시간(60분) 사용 시 Drift | Not Tested |
| Bluetooth 연결 끊김 중 레이저 | Not Tested |
| Android 화면 잠금 중 레이저 | Not Tested |
| 발표 화면 포커스 변경 | Not Tested |
| Single Monitor | Not Tested |
| Dual Monitor + Presenter View | Not Tested (테스트 PC는 2560×1440 ×2, 커서가 보조 모니터로 넘어갈 수 있음) |
| 한글/영문 키보드 입력 환경 | Not Tested |
| 인터넷 차단 상태 Bluetooth 제어 | Not Tested |
| Google Slides 오프라인 문서 로딩 (Bluetooth와 별개) | Not Tested |

## 1차 테스트에서 나온 사항 (S26 Ultra × Windows 11)

1. **페어링 순서**: HID SDP 레코드는 SlideGyro가 HID 앱으로 등록된 동안만 존재한다. 앱을 뒤로 가기로 닫으면 Linkpad 원본 동작대로 서비스가 내려가 등록이 해제된다(`BTA_HdUnregisterApp` 로그 확인). 이때 페어링하면 Windows가 휴대폰을 오디오·핸즈프리 기기로만 등록한다. → Present 화면에 "Connect a computer" 안내와 검색 허용 버튼 추가.
2. **조작감**: 사람은 "폰 끝에서 레이저가 나간다"고 생각하고 스윙한다. 다음 세 방식은 차례로 실패했고, 마지막 방식에서 "훨씬 낫다"는 평가를 받았다.
   - 속도 기반 Dead Zone·가속: 천천히 조준하면 멈칫하고 원위치가 안 맞음 → Direct(각 변위 1:1) 모드로 변경
   - 세계 수직축 + 폰 가로축 분해: 폰을 5–30° 비틀어 쥐면 대각선으로 샘
   - 윗변/뒷면 자동 선택: 누를 때마다 기준이 바뀜
   - **현재**: 빔 축을 윗변으로 고정, 빔의 방위각·고도 변화를 그대로 사용
3. **세워 쥐는 그립에서 손을 떼지 않고 누르기**: 화면 버튼 대신 볼륨 아래 키(누르는 동안 레이저)·볼륨 위 키(다음)로 바꿈.
4. **Windows "포인터 정확도 향상" 켜짐**(`MouseSpeed=1`): HID 상대 이동에 PC가 가속을 덧씌워 1:1이 완전하지 않다. 앱에서 끌 수 없으며 사용자 판단 사항.

## 실기기에서 먼저 확인할 위험

1. **한글 입력 모드**: L, A, B는 호스트의 키보드 배열·IME를 거친다. Windows에서 한글 모드일 때 Google Slides(브라우저)의 단일 키 `L`/`B`가 IME에 먹힐 수 있다. Ctrl/Cmd 조합과 화살표·Esc는 영향이 적을 것으로 예상. 확인 필요.
2. **PowerPoint macOS 단축키**: Cmd+L / Cmd+A는 요구사항 표를 따른 값이며 PowerPoint for Mac 버전별 동작을 확인하지 않았다.
3. **Ctrl+A in Windows PowerPoint**: 슬라이드 쇼에서 포인터를 화살표로 되돌리는 단축키. 레이저 OFF로 충분한지 확인 필요.
4. **Windows 포인터 가속**("포인터 정확도 향상")이 감도에 곱해진다. 기본 감도 조정 필요 가능성.
5. **Android 12+ BootReceiver**: 부팅 시 Foreground Service 시작 후 승격하지 않아 예외가 날 수 있음(upstream 동작).
6. **Android 9–11 기기 검색**: 위치 권한을 요청하지 않으므로 앱 안 검색 목록이 비어 있을 수 있다. 호스트 쪽에서 페어링하면 무관.
