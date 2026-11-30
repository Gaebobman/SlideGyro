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
OrientationMath — 가상 레이저 빔 (실기기 테스트 후 확정)
  빔 축 d = 기기 +Y(윗변, 기본) 또는 −Z(뒷면), 설정으로 고정
  ├ 쿼터니언: d_w = q·d·q⁻¹ (기기→ENU)
  │   수평 = Δazimuth(d_w)  (반시계 = 왼쪽 +, 고도로 축소하지 않음 — 평면 벽 위 점처럼)
  │          빔이 73°보다 가파르면 cos(고도)/0.3 비율로 서서히 0
  │   수직 = Δelevation(d_w) (+ = 위)
  │   → 빔 축을 중심으로 비트는 회전(roll)은 정확히 0: 쥐는 각도와 무관
  └ 자이로: d' = ω×d, 고도율 = d'·û / cosθ, 방위율 = ((û×h)·d') / cos²θ  (û = 저역통과 가속도 = 위)
MotionProcessor (센서 스레드)
  DIRECT (기본): 누른 뒤 누적 각 변위 → EMA → 0.08° 위치 히스테리시스 → px (각도에 정비례,
                 되돌리면 원위치, 속도 Dead Zone·가속 없음)
  ACCELERATED: rate = Δ/dt − bias → EMA → 반경 Dead Zone(deg/s) → 감도 → 가속(1 + a·clamp((v−20)/60,0,2))
  공통: 감도 px/deg = level × 5, 반전, dx = −수평·k, dy = −수직·k
DeltaAccumulator (동기화)   소수부 보존, 대기량 ±1024 px 상한, 꺼낼 때 ±127로 분할
Report ticker (컨트롤러 코루틴, 기본 60 Hz)   센서 주기와 무관하게 정수부만 꺼내 전송
HidReportSender coalesce 루프 (8 ms)          Report ID 2 전송, 대기 Motion ±1016 상한
```

- 쥐는 각도와 무관: `OrientationMathTest.topEdgeSwingIndependentOfRaiseAndTwist`(들기 0–45° × 비틀기 4종), `resultIndependentOfTwistInHand`(뒷면 빔 15종), 자이로 경로와 쿼터니언 경로 일치는 `gyroProjectionAgreesWithQuaternionPath`(무작위 자세 100개 이상)로 검증.
- 볼륨 키: `PresenterKeyRouter`가 Present 화면이 보이고 연결된 동안만 볼륨 아래(누르는 동안 레이저)·위(다음)를 가로챈다. 그 외에는 Linkpad의 볼륨 키 처리로 넘긴다.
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
