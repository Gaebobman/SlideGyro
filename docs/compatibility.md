# Compatibility test report

기록일: 2026-11-30. **실기기 테스트를 아직 하지 않았다.** 아래 결과는 전부 `Not Tested`이며, 실제 휴대폰과 호스트로 시험하기 전에는 바꾸지 않는다.

상태 표기: `Pass` / `Fail` / `Partial` / `Not Tested`

## Android 기기

| 기기 | Android | HID Device Profile | 센서 경로 | 결과 | 비고 |
|---|---|---|---|---|---|
| (미정) | — | — | — | Not Tested | 앱이 런타임에 확인: HID Device 프록시 획득 실패 시 Error 표시, 센서는 GAME_RV → RV → GYRO → 터치패드 |

## Host × Application

| OS | Application | Priority | 페어링 | 슬라이드 이동 | 레이저 ON/OFF | Air Mouse | 결과 |
|---|---|---|---|---|---|---|---|
| Windows 11 | PowerPoint Desktop | P0 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| macOS | PowerPoint Desktop | P0 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| Windows 11 | Google Slides / Chrome | P0 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| macOS | Google Slides / Chrome | P0 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| Windows 10 | PowerPoint Desktop | P1 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| Windows 11 | Google Slides / Edge | P1 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |
| macOS | Google Slides / Safari | P2 | Not Tested | Not Tested | Not Tested | Not Tested | Not Tested |

## 시나리오

| 시나리오 | 결과 |
|---|---|
| 신규 Bluetooth 페어링 | Not Tested |
| 기존 장치 재연결 | Not Tested |
| Next / Previous Slide (길게 눌러도 1장) | Not Tested |
| Laser Activate / Deactivate | Not Tested |
| Air Mouse 이동 | Not Tested |
| 버튼을 놓은 뒤 커서 정지 | Not Tested |
| 장시간(60분) 사용 시 Drift | Not Tested |
| Bluetooth 연결 끊김 중 레이저 | Not Tested |
| Android 화면 잠금 중 레이저 | Not Tested |
| 발표 화면 포커스 변경 | Not Tested |
| Single Monitor | Not Tested |
| Dual Monitor + Presenter View | Not Tested |
| 한글/영문 키보드 입력 환경 | Not Tested |
| 인터넷 차단 상태 Bluetooth 제어 | Not Tested |
| Google Slides 오프라인 문서 로딩 (Bluetooth와 별개) | Not Tested |

## 실기기에서 먼저 확인할 위험

1. **한글 입력 모드**: L, A, B는 호스트의 키보드 배열·IME를 거친다. Windows에서 한글 모드일 때 Google Slides(브라우저)의 단일 키 `L`/`B`가 IME에 먹힐 수 있다. Ctrl/Cmd 조합과 화살표·Esc는 영향이 적을 것으로 예상. 확인 필요.
2. **PowerPoint macOS 단축키**: Cmd+L / Cmd+A는 요구사항 표를 따른 값이며 PowerPoint for Mac 버전별 동작을 확인하지 않았다.
3. **Ctrl+A in Windows PowerPoint**: 슬라이드 쇼에서 포인터를 화살표로 되돌리는 단축키. 레이저 OFF로 충분한지 확인 필요.
4. **Windows 포인터 가속**("포인터 정확도 향상")이 감도에 곱해진다. 기본 감도 조정 필요 가능성.
5. **Android 12+ BootReceiver**: 부팅 시 Foreground Service 시작 후 승격하지 않아 예외가 날 수 있음(upstream 동작).
6. **Android 9–11 기기 검색**: 위치 권한을 요청하지 않으므로 앱 안 검색 목록이 비어 있을 수 있다. 호스트 쪽에서 페어링하면 무관.
