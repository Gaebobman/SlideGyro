# SlideGyro

안드로이드 스마트폰을 Bluetooth 프레젠테이션 리모컨으로 쓰는 앱. 휴대폰의 자이로·가속도 센서로 Air Mouse를 만들고, 표준 Bluetooth HID(키보드 + 마우스)로 PowerPoint와 Google Slides의 **자체 레이저 포인터**를 켜고 움직인다.

**No Dongle. No Desktop Software. No Wi-Fi. Just Bluetooth.**

- PC 쪽 설치 프로그램·드라이버·서버 없음 (OS 기본 HID 드라이버만 사용)
- 인터넷 권한 없음, 분석·텔레메트리 없음, 설정은 기기 안 DataStore에만 저장
- Root·USB 동글 불필요

> 상태: **1차 실기기 검증 중.** Galaxy S26 Ultra(Android 17) × Windows 11에서 HID 연결·재연결·Air Mouse 동작 확인. macOS와 슬라이드 명령 개별 확인은 아직. 결과표는 [docs/compatibility.md](docs/compatibility.md).

## 기능

| 기능 | 내용 |
|---|---|
| Presentation Profile | PowerPoint · Windows / PowerPoint · macOS / Google Slides 중 직접 선택, 마지막 선택 저장 |
| 슬라이드 이동 | Next(→) / Previous(←), 탭 1회 = Press/Release 1쌍, 150 ms 터치 바운스 제거 |
| Black Screen / Exit | B / Esc. Exit는 확인 대화상자 거침 |
| 볼륨 키 | Present 화면에서 **볼륨 아래 = 누르는 동안 레이저**, 볼륨 위 = 다음 슬라이드 |
| 포인터 | 폰 **윗변에서 빔이 나간다**고 보고 빔이 가리키는 방향 변화만큼 이동(Direct, 1:1). 비틀어 쥐어도 축이 섞이지 않음. 뒷면 빔·Accelerated 모드 선택 가능 |
| Native Laser (Press-and-Hold) | 누르는 순간 기준 방향 재설정 → 레이저 ON 단축키 → Air Mouse 추적. 놓으면 추적 중지 → 대기 중 Motion 폐기 → 레이저 OFF → 전체 Release |
| Google Slides 토글 처리 | L은 토글이므로 Host 상태를 *추정값*(Unknown / AssumedOff / AssumedOn)으로만 표시. 재연결 후 Unknown, 전송 실패 시 재전송 안 함, 수동 토글·재동기화 버튼 제공 |
| Mouse Mode | 레이저 없이 Air Mouse로 커서 이동, Left Click, 터치패드 |
| 센서 없는 기기 | 레이저 버튼이 탭 토글로 바뀌고 터치패드로 포인터 이동 |
| 설정 | 감도, 스무딩, Dead Zone, 가속, X/Y 반전, Motion Report Rate(30/60/90/120 Hz), 햅틱, 화면 켜짐 유지, 세로 고정, 정지 상태 Bias 보정(Calibration) |

Linkpad에서 물려받은 Touchpad·Keyboard·Media·TV·Connect 탭도 그대로 남아 있다. 기본 탭은 **Present**.

## 단축키

| Action | PowerPoint Windows | PowerPoint macOS | Google Slides |
|---|---|---|---|
| Next / Previous | → / ← | → / ← | → / ← |
| Laser ON | Ctrl+L | Cmd+L | L (토글) |
| Laser OFF | Ctrl+A | Cmd+A | L (토글) |
| Black Screen | B | B | B |
| Exit | Esc | Esc | Esc |

슬라이드 쇼(Present) 모드에서 발표 창이 입력 포커스를 가진 상태를 전제로 한다. HID 코드 값은 [docs/hid-protocol.md](docs/hid-protocol.md).

## 사용법

1. 앱 실행 → Bluetooth 권한 허용(Android 12+: 근처 기기).
2. **SlideGyro를 연 채로** Present 화면의 *Make visible* → PC의 Bluetooth 설정 → 장치 추가 → 휴대폰 선택. 앱을 닫은 상태로 페어링하면 PC가 일반 휴대폰으로 등록하므로, 그 경우 PC에서 장치를 제거하고 다시 한다.
3. **Present** 탭에서 프로필 선택 → 발표 프로그램을 슬라이드 쇼로 시작.
4. 휴대폰 윗변을 화면 쪽으로 향하게 들고 **볼륨 아래 키**(또는 화면의 Laser)를 누른 채 스윙한다.
5. 포인터가 저절로 흐르면 휴대폰을 책상에 내려놓고 **Calibrate**.

## 빌드

요구사항: **JDK 17** (AGP 8.5 / Gradle 8.9는 JDK 25에서 동작하지 않음), Android SDK Platform 35, Build-Tools 34.

```bash
export JAVA_HOME=/path/to/jdk-17
echo "sdk.dir=/path/to/Android/Sdk" > local.properties   # 커밋 금지(.gitignore 포함)

./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew test                 # JVM 단위·통합 테스트
./gradlew lint                 # 신규 오류만 실패 (upstream 기존 지적은 app/lint-baseline.xml)
```

### Release APK

```bash
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release-unsigned.apk (R8 적용)
${ANDROID_HOME}/build-tools/34.0.0/zipalign -p -f 4 app-release-unsigned.apk app-release-aligned.apk
${ANDROID_HOME}/build-tools/34.0.0/apksigner sign --ks /secure/path/release.jks --out app-release.apk app-release-aligned.apk
```

서명 키(`*.jks`, `*.keystore`)와 비밀번호는 저장소에 넣지 않는다(`.gitignore`에 포함). 비밀번호는 명령행 인자 대신 `apksigner`의 대화형 입력이나 `--ks-pass env:VAR`를 쓴다.

## 문서

- [docs/upstream-analysis.md](docs/upstream-analysis.md) — Linkpad 분석, 재사용/수정/제외 구분, 기반 커밋
- [docs/architecture.md](docs/architecture.md) — 계층 구조, 세션 컨트롤러, Motion pipeline, 스레드 모델
- [docs/hid-protocol.md](docs/hid-protocol.md) — Report Descriptor, Report 형식, 키 시퀀스
- [docs/compatibility.md](docs/compatibility.md) — 기기·OS·앱 호환성 결과표 (현재 전부 Not Tested)
- [docs/testing.md](docs/testing.md) — 테스트 목록·결과, 실기기 테스트 절차, Latency 측정 방법
- [docs/progress.md](docs/progress.md) — Phase별 구현 내역과 남은 문제
- [AGENTS.md](AGENTS.md) — 코딩 에이전트 작업 규칙

## 라이선스

MIT. [Linkpad](https://github.com/Devdas-gupta/linkpad) (MIT, Copyright (c) 2026 Devdas Kumar) 커밋 `e08cc8d`을 기반으로 한다. [LICENSE](LICENSE), [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) 참고.
