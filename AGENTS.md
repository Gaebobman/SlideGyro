# AGENTS.md — rules for coding agents working on SlideGyro

## Project in one paragraph
Android app (Kotlin, Jetpack Compose, Hilt, DataStore) that registers the phone as a
Bluetooth Classic HID keyboard+mouse and drives the *native* laser pointer of
PowerPoint / Google Slides. Forked from Linkpad `e08cc8d` (MIT).
No INTERNET permission, no analytics, no PC-side software — ever.

## Build & check (run all three after every change)
```bash
export JAVA_HOME=<JDK 17>          # JDK 21+/25 will not run AGP 8.5 / Gradle 8.9
./gradlew assembleDebug test lint
```
`lint` fails only on findings not in `app/lint-baseline.xml`. Do **not** regenerate the
baseline to hide a new error; fix it. Regenerate only after *fixing* baselined upstream issues.

## Where things live
| Path (under `app/src/main/java/io/github/gaebobman/slidegyro/`) | What |
|---|---|
| `domain/` | Pure Kotlin, no Android imports. Profiles, shortcut table, motion math, session controller. Unit-tested on the JVM. |
| `infrastructure/` | Android adapters: sensors, DataStore, HID output port, app-scoped `PresenterSession`. |
| `presentation/presenter/` | Presenter Compose screen, ViewModel, settings sheet. |
| `bluetooth/`, `sensor/`, `data/`, `ui/` | Upstream Linkpad code (HID service, connection, other tabs). Change minimally. |

## Rules
1. Read the code before writing; reuse Linkpad's HID service/sender instead of duplicating it.
2. Keep Android types out of `domain/`. New logic goes in `domain/` with a JVM test.
3. **Any change to `HidDescriptors.COMBINED_DESCRIPTOR` must** update docs/hid-protocol.md,
   `HidReportEncoder` lengths and `HidDescriptorLayoutTest`, and be re-tested after
   *removing the old pairing on the host* (hosts cache descriptors).
4. Every key press must be released on every path (use `tapChord`, never raw keyDown).
5. Never auto-resend a toggle shortcut (Google Slides `L`) whose result is uncertain.
6. Hardware results go to docs/compatibility.md. Never mark a row Pass without a real
   phone + host test; use `Not Tested`.
7. Don't add dependencies, permissions or features outside the MVP scope in the project
   instructions (no overlays, companion apps, Wi-Fi, cloud, accounts).
8. Don't log Bluetooth MAC addresses or typed keys in new code.
9. Never commit `local.properties`, keystores or signing passwords.
10. If you use a deprecated API, write why next to it.
