# HID protocol

## Descriptor

`HidDescriptors.COMBINED_DESCRIPTOR` — **Linkpad `e08cc8d`과 바이트 동일, 변경 없음.** 변경한 것은 SDP 문자열뿐이다.

| 항목 | 값 |
|---|---|
| SDP name / description / provider | SlideGyro / Presenter Keyboard & Mouse / SlideGyro (원본: Linkpad / Wireless Keyboard & Mouse / Linkpad) |
| Subclass | 0xC0 (Combo keyboard + pointing) |
| QoS | Best effort, token rate 6000, bucket 1024, peak 10000, latency/delay variation 11250 µs (원본 값) |

| Report ID | 용도 | Input 길이 | 형식 |
|---|---|---|---|
| 1 | Boot keyboard | 8 B | `[modifier][reserved][k1..k6]`, 키 usage 0–101 (array). LED output 5 bit + 3 bit pad |
| 2 | Mouse | 5 B | `[buttons:5 + pad:3][X][Y][Wheel][AC Pan]`, X/Y/Wheel/Pan 상대값 −127..127 |
| 3 | Consumer | 2 B | 12-bit usage (0..0x3FF) + 4-bit pad, little-endian |

`sendReport(device, id, payload)`의 payload에는 Report ID를 넣지 않는다. 길이는 `HidReportEncoder` 상수이며 `HidDescriptorLayoutTest`가 Descriptor를 파싱해 일치를 확인한다.

## Usage / modifier

| 키 | Usage | | Modifier | Bit |
|---|---|---|---|---|
| A | 0x04 | | Left Ctrl | 0x01 |
| B | 0x05 | | Left Shift | 0x02 |
| L | 0x0F | | Left Alt | 0x04 |
| Escape | 0x29 | | Left GUI (Cmd/Win) | 0x08 |
| Page Up | 0x4B | | | |
| Page Down | 0x4E | | | |
| Right Arrow | 0x4F | | | |
| Left Arrow | 0x50 | | | |

Modifier 바이트는 Descriptor의 Usage Min 0xE0 ~ Max 0xE7, 1 bit × 8 순서와 일치한다(테스트로 확인).

## 키 시퀀스 (`HidReportSender.tapChord`)

예: PowerPoint Windows 레이저 ON (Ctrl+L)

| # | Report 1 payload | 의미 |
|---|---|---|
| 1 | `01 00 00 00 00 00 00 00` | Ctrl down |
| 2 | `01 00 0F 00 00 00 00 00` | Ctrl + L down |
| — | 20 ms 유지 | OS 자동반복(약 500 ms)보다 훨씬 짧음 → 길게 눌러도 1회 |
| 3 | `01 00 00 00 00 00 00 00` | L up |
| 4 | `00 00 00 00 00 00 00 00` | 전부 up |

Modifier가 없으면 1·3단계를 생략한다. Release 단계는 `NonCancellable`로 실행돼 코루틴 취소 시에도 반드시 나간다. 하나라도 `sendReport`가 false면 결과는 false.

## Motion 전송

- 컨트롤러 ticker(기본 60 Hz, 30–120 Hz 설정)가 누적값의 정수부를 ±127로 잘라 `queueMouseMove`.
- `HidReportSender` coalesce 루프(8 ms)가 Report 2로 전송, 대기량 ±1016(127×8) 상한.
- 연결 유지용 빈 Mouse Report를 200 ms마다 보냄(Linkpad 원본 동작, 일부 칩셋 sniff mode 방지 목적).
- `discardPendingMotion`: 레이저 OFF 직전·연결 해제 시 미전송 이동량 폐기.
- `releaseAll`: 키보드 전부 up + 버튼 0 Mouse Report.

## Descriptor를 바꾸려면

1. `COMBINED_DESCRIPTOR`, `HidReportEncoder` 길이, `HidService.onGetReport` 길이 표를 함께 수정.
2. `./gradlew test` — `HidDescriptorLayoutTest` 통과 확인.
3. 이 문서 갱신.
4. **호스트에서 기존 페어링 삭제 후 재페어링**하여 테스트(호스트가 Descriptor를 캐시함).
