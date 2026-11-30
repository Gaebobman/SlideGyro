# Architecture

## 계층

```
Presentation   presentation/presenter  PresenterScreen · PresenterViewModel · PresenterSettingsSheet
                       │ (StateFlow<SessionState>, 사용자 이벤트)
Domain         domain/session          PresentationSessionController  ← 순수 Kotlin, JVM 테스트
               domain/model            PresentationProfile · ShortcutMapper · KeyChord
               domain/motion           OrientationMath · MotionProcessor · DeltaAccumulator · BiasEstimator
                       │ ports: PresenterOutput, MotionSource
Infrastructure infrastructure/hid       HidPresenterOutput → bluetooth/HidReportSender → BluetoothHidDevice
               infrastructure/sensor    AndroidMotionSource → SensorManager (HandlerThread)
               infrastructure/persistence PresenterSettingsRepository (DataStore)
               infrastructure/PresenterSession  앱 단일 인스턴스, 연결 상태·설정을 컨트롤러에 공급
Upstream       bluetooth/ HidService · HidServiceController (등록·연결·콜백), ui/ 기존 탭
```

Domain은 Android 타입을 import하지 않는다. Bluetooth와 센서는 `PresenterOutput`, `MotionSource` 두 포트 뒤에 있다. 모듈 분리(multi-module)는 하지 않았다.

## Session controller

`PresentationSessionController`는 모든 사용자·시스템 이벤트를 **하나의 FIFO 채널**로 받아 **하나의 코루틴**에서 처리한다.

- 키 순서 보장: 레이저 ON 전송이 끝나야 추적이 시작되고, 추적 중지·대기 Motion 폐기가 끝나야 레이저 OFF가 나간다.
- 빠른 탭(down/up이 거의 동시)도 ON → OFF 쌍으로 처리된다.
- 예외 경로 두 개만 큐를 건너뛴다: `onConnectionChanged(false)`, `onHostPause()`. 이 둘은 즉시 센서를 멈추고 누적 Motion을 버린 뒤 정리 이벤트를 큐에 넣는다.
- 연결이 키 전송 도중 끊기면(`linkUp == false`) 추적을 시작하지 않는다.

### 상태

| 상태 | 값 |
|---|---|
| PresentationState | Idle, MouseTracking, LaserActivating, LaserTracking, LaserDeactivating, Error |
| HostLaserState (추정) | Unknown, AssumedOff, AssumedOn |
| Notice | None, NotConnected, LaserStateUnknown, KeySendFailed, MotionUnavailable |

Connection State는 Linkpad의 `ConnectionState`(Idle, Disconnected, Connecting, Connected, Error) + `appRegistered`를 그대로 쓴다. 요구사항의 10단계 모델(Unsupported, BluetoothDisabled, PermissionRequired, Registering, …)로의 세분화는 하지 않았다(남은 문제 참고).

### Host laser 규칙

| 상황 | PowerPoint (명시적 ON/OFF) | Google Slides (L 토글) |
|---|---|---|
| 앱 실행 후 첫 연결 | AssumedOff | AssumedOff (전제: 시작 시 레이저 꺼짐) |
| 재연결 | Unknown | Unknown + 안내 |
| 누름 | Ctrl/Cmd+L → AssumedOn | Off면 L → AssumedOn / On이면 안 보냄 / **Unknown이면 안 보냄**(추적만) |
| 놓음 | Ctrl/Cmd+A → AssumedOff | AssumedOn일 때만 L → AssumedOff |
| 전송 실패 | Unknown, Error, 재전송 없음 | Unknown, Error, **재전송 없음** |
| 프로필 변경 | 진행 중 레이저를 *이전* 프로필로 끈 뒤 AssumedOff로 초기화 | 동일 |
| 수동 | — | "Send L"(토글), "Laser is off/on"(재동기화) |

`true` 전송 결과는 "로컬 Bluetooth 스택이 Report를 받았다"는 뜻일 뿐, 프레젠테이션 앱이 반응했다는 뜻이 아니다. UI는 항상 "assumed"로 표시한다.

## Motion pipeline

```
SensorManager (100 Hz 요청, HandlerThread)
  └ GAME_ROTATION_VECTOR → ROTATION_VECTOR → GYROSCOPE+ACCELEROMETER → NONE(터치패드)
OrientationMath
  ├ 쿼터니언: q_Δ(world) = q_cur · q_prev⁻¹  (= q_prev · [q_prev⁻¹ · q_cur] · q_prev⁻¹, 즉 body delta의 world 표현)
  │   회전벡터 r = 2·atan2(|v|, w)·v/|v|
  │   yaw   = r · up(0,0,1)                       (+ = 왼쪽으로 돌림)
  │   pitch = r · normalize(pointing × up)        (pointing = 기기 +Y, + = 윗변 들기)
  │   pointing이 거의 수직이면 pitch 축 = 기기 +X
  └ 자이로: yawRate = ω·ĝ, pitchRate = ω·normalize(ŷ×ĝ)  (ĝ = 저역통과한 가속도 = 위쪽)
MotionProcessor (센서 스레드)
  1 rate = Δ/dt − bias      (dt ≤ 0 또는 > 100 ms 샘플은 버림)
  2 EMA low-pass            (smoothing 0–0.9)
  3 반경 Dead Zone          (deg/s, 임계값에서 0부터 선형 증가)
  4 감도                    (px/deg = level × 5)
  5 가속                    (1 + a·clamp((v−20°/s)/60, 0, 2))
  6 축 부호·반전            (dx = −yaw·k, dy = −pitch·k)
DeltaAccumulator (동기화)   소수부 보존, 대기량 ±1024 px 상한, 꺼낼 때 ±127로 분할
Report ticker (컨트롤러 코루틴, 기본 60 Hz)   센서 주기와 무관하게 정수부만 꺼내 전송
HidReportSender coalesce 루프 (8 ms)          Report ID 2 전송, 대기 Motion ±1016 상한
```

- 롤(손에 쥔 각도)과 무관: yaw·pitch를 세계 좌표계 축으로 정의하기 때문. `OrientationMathTest.yawIsIndependentOfRollGrip`, 자이로 경로와 쿼터니언 경로의 일치는 `gyroProjectionAgreesWithQuaternionPath`(무작위 자세 200개)로 검증.
- 추적 시작마다 `MotionSource.start()`가 새 기준 방향을 잡는다(첫 샘플은 기준만 설정, 이동 없음). 이전 세션 방향을 재사용하지 않는다.
- Calibration: 1초 정지 상태에서 각속도 평균을 bias로 저장. 6°/s 이상 움직이면 실패.

## 스레드 모델

| 스레드 | 하는 일 |
|---|---|
| Main | Compose, 사용자 이벤트 → 채널 `trySend` (블로킹 없음) |
| `slidegyro-motion` HandlerThread | 센서 콜백, OrientationMath, MotionProcessor, Accumulator.add |
| Dispatchers.Default | 세션 이벤트 루프, Report ticker |
| Dispatchers.IO | HidReportSender coalesce 루프, `sendReport` |

UI는 `SessionState`(상태 전이 시에만 변경)만 구독하므로 센서 샘플마다 recomposition이 일어나지 않는다.

## Lifecycle

| 이벤트 | 처리 |
|---|---|
| Presenter 화면 ON_PAUSE / 화면 이탈 | `onHostPause()`: 센서 즉시 중지 → 레이저 OFF → releaseAll |
| 터치 취소 / 제스처 코루틴 취소 | `laserCancel()` (정상 해제와 같은 경로) |
| Bluetooth 끊김 | 센서·ticker 중지, 누적 Motion 폐기, Host laser = Unknown, Snackbar + 햅틱 |
| 프로세스 백그라운드 | 기본은 Foreground 사용 전제. Linkpad의 HidService는 연결 중 Foreground Service(connectedDevice)로 승격 |
