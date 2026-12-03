# Resource efficiency — V1 engineering budget
Owner directive 2026-12-03: minimize client, infrastructure and storage demand without weakening safety, privacy or integrity. Targets below are proposed engineering budgets, not measured results or market claims.

| Metric | Initial target |
|---|---|
| Reference device | Physical Android, 3 GB RAM, supported OS |
| Cold/warm startup p95 | 2 s / 1 s |
| Local navigation/save p95 | 300 ms / 200 ms |
| Idle/active trip PSS | 100/150 MiB |
| Device-specific download / installed code footprint | 25/75 MiB |
| Idle network | No unnecessary requests |
| ANRs | Zero during controlled acceptance |
| Battery, GPS, storage growth | Measure per hour and per trip; establish budget before release |
| Backend | Measure p95, RSS, CPU/request, DB connections and cost per workload; define workload before numeric targets |
| AI | On-demand, bounded input/output, no background inference by default |

## Protocol
Use release-like acceptance build with synthetic empty and populated workspaces, representative physical devices, offline/online runs; at least 30 samples per startup/navigation/save scenario, report nearest-rank p95 and median, device/OS/build/thermal state and raw evidence. Separate first frame from usable workspace. PSS from dumpsys meminfo, sample steady idle and active trip; report peak separately. APK size is not installed footprint or Play download; report each separately. Measure GPS/battery over controlled comparable sessions, no extrapolated claim. Emulator diagnostics are not physical performance acceptance. No fixed host RAM prerequisite for fixture validity; responsiveness gate is an operational heuristic, not product budget.

## Implementation order
1. Measure existing artifact; inspect startup providers and lazy initialization, avoid main-thread disk and crypto.
2. Bound database pages, telemetry/event ingestion and retention; avoid unnecessary recomposition and background polling. Preserve emergency access and data integrity.
3. Audit dependencies, ABI packaging, assets and release shrinking; verify native compatibility before changing delivery.
4. Profile backend only under reproducible workloads; avoid paid infrastructure before approval.
5. Record regression evidence and unresolved budgets; no release-ready claim until qualified.

## P1 startup resource candidate — 2026-12-03
Operator receipt 4c5dcd6 DB-Controlled-20261203-165029: host free 2.27 GiB; service probes 906/775/998 ms; launch Status ok but UNKNOWN state, WaitTime 22967 ms, no TotalTime, pidof exit 1. No migration tests executed, 398 prior cumulative preserved. Stop repeated emulator recovery. Source candidate defers Room DAO initialization and all six workspace subscriptions until local access, constructs profile preferences lazily, initializes DAO on IO and maps records on Default; readiness includes plans. SOS before access remains independent. One debug navigation fixture checks workspace is not started on welcome/SOS then starts on local access. Candidate not built/tested; target 402 cumulative including 3 pending migration fixtures and 1 new startup fixture. No schema change or DB-C activation. Validate incrementally with scripts/Build-V1StartupCandidate.ps1, no install or emulator tests in build stage; prefer existing physical device for subsequent qualification if emulator remains unstable. No performance gain claimed.

## P1 startup build receipt — 2026-12-03
Operator receipt 38fec96: JDK25 launcher/daemon and Gradle9.7 PASS; environment probe 3m13s; debug assembly, test APK assembly and lint PASS in 14m58s, 19 executed/61 up-to-date of 80 tasks, one worker. Evidence Startup-Candidate-20261203-171642. No install or tests yet; 398 cumulative preserved, target 402. New scripts/Qualify-V1StartupCandidate.ps1 reuses exact built APKs, hashes them, uses non-streaming replacement install without data clearing, checks cold launch and process survival, captures package size and memory, runs focused startup fixture then migration class once. Bounded commands, no fixed RAM gate, no Gradle/reboot/wipe. Explicit device serial optional for existing authorized physical device; debug fixture data only. Stop on failure and retain evidence; no automatic retries. No production cutover or measured performance claim. Script not locally validated.

## P1 installation receipt — 2026-12-03
Operator receipt e316c4c, Startup-Runtime-20261203-181537: build source 38fec96; main debug APK 21695097 bytes SHA256 8646281FEDBC7970639DFFCCC8A936B43F8CBDE7112CAC57CE7889B3AFAFD348, test APK 1213856 bytes SHA256 E1BE6453F61DD07431DC4FB8EBE55483EE880B4B53AF0134DA818619FA02161E. Host free 2.33 GiB, Android system PASS, main replacement install PASS, test install timeout after 180s; actual test package state unknown, no launch or tests attempted. 398 cumulative, target 402. Separate app-only measurement from runner installation; new scripts/Measure-V1InstalledStartup.ps1 checks installed base APK hash against exact receipt, cold launch, PID survival and foreground, records PSS and existing exit/crash logs. No install/rebuild/reboot/wipe or test runner dependency. No retry of timed-out install. Debug APK size is not Play download or installed footprint. Physical device qualification and DB-B/DB-C remain open. New script locally unvalidated.
