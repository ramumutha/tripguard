# TripGuard V1.0 — Offline-first release decision and tracker
Decision date: 2026-12-02. Product direction approved to record and continue independent release work. Public release itself requires Product Owner acceptance.
## Why
Deliver useful trip preparation, vehicle records and travel assistance without mandatory identity, hosted backend, paid routing APIs or AI services. Reduce recurring cost, accelerate manual acceptance and preserve connected investments separately. Never describe external handoff as embedded navigation or offline maps.
## Release inventory
| ID | Capability | Dependency | V1 decision | Current evidence / remaining gate |
|---|---|---|---|---|
| R01 | Local onboarding/profile | Device | Include | Production entry, privacy disclosure, restart/reset qualification |
| R02 | Home, five-tab navigation | Device | Include | Preview automated tests; manual UX |
| R03 | Vehicle registration/passport/default | Device | Include | Preview tests; lifecycle acceptance |
| R04 | Trip planning/stops, planned/active/completed history | Device | Include | Preview tests; lifecycle acceptance |
| R05 | Pre-trip inspection and evidence | Device | Include | Checklist refinement, retention/export |
| R06 | Saved itinerary and personal facility notes | Device | Include | Airplane mode/restart; no offline maps |
| R07 | Service, insurance, PUC, fitness dates | Device | Include | Date policy tests; real notification and reboot qualification |
| R08 | GPS, external map handoff and facility searches | Device/external app | Include | Explicit consent, no service availability guarantee; road/device tests |
| R09 | SOS, contacts, dialer | Device/phone network | Include | No automatic dispatch; physical device acceptance |
| R10 | Deterministic trip preparation recommendations | Device | Include | Integrate rules with inputs and evidence; no AI claim |
| R11 | Local privacy/export/storage security | Device | Include | Preview cleanup partial; encryption scope, retention, export and restart tests |
| R12 | OBD read-only snapshots | Physical adapter/vehicle | Conditional | Fixture tests only; hide from public release unless physical qualification passes |
| R13 | On-device voice | Device TTS | Conditional | Actual speech and distraction acceptance; no embedded turn-by-turn claim |
| R14 | Social/OTP/email sign-in and cloud sync | Live identity/backend | Defer | Connected fixture baseline preserved |
| R15 | Live routes/traffic/places/turn-by-turn | Map provider | Defer | External handoff only |
| R16 | Downloadable offline maps | Licensed map data/SDK | Defer | Saved notes only |
| R17 | Generative AI | AI provider/on-device model | Defer | Deterministic recommendations instead |
| R18 | Bookings, insurance purchase, commerce, dispatch | Partners | Defer | No simulated transactions |
| R19 | Paid subscriptions | Billing/entitlements | Defer | Safety not paywalled |
| R20 | Production signing, policy, store submission | Play Console | Include | Pending; verify current requirements and account-specific testing |
## Execution order
R1 local onboarding; R2 remove unavailable production paths; R3 deterministic preparation; R4 privacy/security/offline; R5 GPS/SOS; R6 reminders; R7 optional hardware; R8 signed release; R9 manual acceptance and defect closure. No release date guaranteed.
## Release evolution
V1.0 offline-first, V1.1 qualified connected vehicle (earlier only if gate passes), V1.2 connected travel/accounts, V2 AI and commercial features. Future features stay in source, not misleading public UI.
## Acceptance gates
Non-debug build usable without login/network; offline cold restart with existing records; local privacy and export; real device GPS/dialer/notification permission and delivery; no fake telemetry, route or coverage; visual/accessibility/manual journey acceptance; release signing and store declarations; no main merge/submission without explicit approval.
## Baseline
Connected branch feat/core-completion at f12d109: 183 domain +80 instrumentation +113 backend =376/376, fixture-based; build/lint/runtime PASS, visual acceptance pending. Sole active branch feat/core-completion. Preserve connected functionality in source and use release capability gates; no separate release branch needed. Historical branches remain archives. Update this tracker and STATUS.md for every significant batch; statuses represent evidence, not estimated percent.

## R1–R3 candidate
R01: local onboarding and persistent acknowledgement implemented for non-debug build; restart/reset acceptance pending. R02/R12/R14/R19: public paths for unqualified OBD, capture previews, future features and subscription hidden; debug retained; full release UI audit pending. R10: deterministic rules integrated in planner and planned trips; tests authored, not run. Target 387 cumulative; release work packages not closed until qualification. R4 next: local privacy/export/security and offline qualification.

## R1–R3 regression receipt and R4–R6 candidate
891997e qualified 387/387 (debug fixtures, no production acceptance). R11: logical bounded export and active-trip clear guard implemented; storage encryption and retention remain open. R07: scheduler improvements authored; device delivery/reboot pending. R08/R09: existing external maps/SOS preserved, connected route panel hidden in public mode; physical GPS/dialer qualification pending. Target 392 cumulative; no new tests executed yet. Next R8 non-debug acceptance build and R9 manual release qualification, plus outstanding R4/R6 gates.

## R4–R6 first receipt / R8–R9 candidate
Export test compilation defect corrected; regression pending (393 target). Transactional active-trip erase guard added. Non-debug acceptance variant is isolated from debug data and signed with test key only. Manual cases: docs/V1_MANUAL_ACCEPTANCE.md (20, NOT RUN). Full local database encryption and retention remain open; release build/signing/store compliance and device acceptance not qualified.

## Acceptance receipt and security candidate — 2026-12-03
cfea8ea 393/393 PASS, non-debug acceptance build/lint/install/launch PASS, unsigned AAB generated; manual cases not executed. R11 candidate: encrypted local profile migration, explicit completed trip history deletion, asynchronous profile I/O; 396 target, not run. Full database encryption remains open; no automatic expiry. Startup script measures five cold launches; compare real device, no speed claim from emulator. Public release remains blocked pending qualification.

## Security receipt / startup blocker
c112907 396/396 PASS; profile encryption and completed history controls qualified in debug fixtures. Acceptance build/lint/install and unsigned AAB PASS; launch timeout 39823ms. R8/R9 blocked for latest candidate pending startup diagnostics; no benchmark or real-device performance claim. Use scripts/Diagnose-V1Startup.ps1 without rerunning passed tests. Full DB encryption remains a separate unresolved release gate.

## Startup recovery / isolated SQLCipher candidate
Existing acceptance APK startup 5/5 PASS, median 3770ms max 9122ms; no repeat timeout, real-device performance pending. R11: isolated encrypted Room candidate and wrapped passphrase added, 398 cumulative test target NOT RUN. Production database remains unchanged; migration/cutover and native compatibility qualification pending. No release approval.

## DB-A focused receipt and pre-commercial closure
172d568 SQLCipher fixture 2/2 PASS after ADB recovery; 398 cumulative across receipts, not a consolidated latest run. DB migration/cutover still pending. See docs/PRE_COMMERCIAL_CLOSURE.md for owner-directed no-cost gates and commercial dependency register; docs/CONTINUATION.md for restart-safe handover. No release or purchasing authorization.

## DB-B migration fixture candidate — 2026-12-03
Implemented typed transactional copying of all eight V7 tables, sqlite_sequence preservation, integrity/foreign-key checks, row-by-row verification and reopen verification. Three instrumentation fixtures authored: all eight populated tables, interrupted copy rollback/retry, and refusal of nonempty destination. No real database touched; production cutover still disabled. Source must be quiescent and exclusively owned. Target 401 cumulative after 3 new tests pass; not run. Focused script Validate-V1DbMigration.ps1; preserve prior 398 receipts. Next qualify fixtures then implement background provider, durable cutover and legacy cleanup. No purchase, schema change, CI or main merge.

## DB-B build receipt — 2026-12-03
Operator receipt aab7931: environment PASS, assembleDebug/assembleDebugAndroidTest/lintDebug PASS (7m09s, 19 executed /61 up-to-date). Main APK install PASS; instrumentation APK install failed: Package Manager broken pipe (32). No migration tests executed; 398 prior cumulative preserved, target 401. Do not rebuild. Recover existing emulator/ADB and reuse APKs; production cutover remains disabled. No source migration changes or wipe.

## DB-B attachment blocker — 2026-12-03
Operator recovery receipt: Android services PASS, non-streaming test APK install PASS, runner registered; target process failed to attach, instrumentation code 0, zero migration tests executed. Existing aab7931 build remains valid; 398 cumulative preserved. Added scripts/Recover-V1DbMigrationAttach.ps1: capture diagnostics before/after a guest reboot, check existing app process and run the focused 3 tests once; no Gradle probe/build, reinstall, wipe or additional AVD. If attachment persists, inspect exit-info, event/crash/system logs, storage and memory rather than repeat blind retries. Root cause unknown. Production cutover disabled pending qualification.

## DB-B process crash receipt — 2026-12-03
Operator receipt dad7461: ADB and Android services recovered (47 readiness waits); installed app and runner present. Focused instrumentation returned shortMsg=Process crashed, code 0, zero tests qualified. Evidence DB-Migration-Focused-20261203-145020.log. 398 cumulative preserved; 401 target pending. Do not repeat instrumentation, reboot or rebuild until existing crash/exit diagnostics reviewed. Production cutover remains disabled. New read-only scripts/Collect-V1DbCrash.ps1 captures existing logs with bounded ADB commands; local execution pending. No wipe/reinstall or schema change.

## DB-B startup ANR diagnostic receipt — 2026-12-03
Operator receipt 5392d43, DB-Crash-20261203-151758: TripGuard pid 3035 terminated 14:50:17 with reason 6 ANR, subreason 34 BIND APPLICATION ANR, failed to complete startup. Bluetooth system process SIGABRT HCI reset timeout, Settings Intelligence attach failures and TTS timeout also recorded. System-wide instability suspected, not proven causal; no TripGuard SQLCipher stack or migration assertion identified. 398 cumulative preserved; 0/3 new fixtures qualified. Collect host resources and existing ANR traces, then use an existing physical device if available or controlled emulator recovery; no blind retry, wipe or production cutover. Collector EXIT_ blank is a process-exit reporting defect, not evidence of successful commands. No new tests.

## DB-B host triage receipt — 2026-12-03
Operator receipt 977369c, DB-Host-Triage-20261203-160744: host 15.9 GB RAM, 2.29 GB free, CPU 22%, WHPX usable; guest data 7.4 GB free, guest MemAvailable 2342600 kB. Startup ANRs affect multiple Android system packages; TripGuard main thread runnable with schedstat CPU 5960316461 ns and wait 45102196594 ns. Host resource pressure is plausible, not proven sole cause. Config reports 2048 MB while live guest MemTotal ~3.82 GiB; do not increase AVD RAM without reconciling. Close only idle workloads manually after saving work; retain existing booted AVD. New scripts/Resume-V1DbQualification.ps1 gates one focused test run on >=4 GiB host free memory (operational heuristic), repeated service readiness and successful app launch. No reboot, reinstall, build, wipe or service shutdown by script. If blocked, prefer existing physical device qualification or independent work, no repeated blind runs. 398 cumulative preserved; DB-C disabled. New script not locally validated.

## Resource efficiency directive — 2026-12-03
Owner requires low client/server resource consumption as a release acceptance criterion. See docs/PERFORMANCE_BUDGET.md for proposed measurable budgets and evidence protocol. Operator receipt 708abb9: 1.96 GiB host free, old 4 GiB heuristic blocked execution before any test; 398 cumulative preserved. Replace fixed host memory gate with logged memory and bounded measured service responsiveness, one cold launch and one focused run only if responsive. No increase in emulator resources, no automatic workload termination. DB-C remains disabled. No new tests or production performance claims.

## P1 startup resource candidate — 2026-12-03
Operator receipt 4c5dcd6 DB-Controlled-20261203-165029: host free 2.27 GiB; service probes 906/775/998 ms; launch Status ok but UNKNOWN state, WaitTime 22967 ms, no TotalTime, pidof exit 1. No migration tests executed, 398 prior cumulative preserved. Stop repeated emulator recovery. Source candidate defers Room DAO initialization and all six workspace subscriptions until local access, constructs profile preferences lazily, initializes DAO on IO and maps records on Default; readiness includes plans. SOS before access remains independent. One debug navigation fixture checks workspace is not started on welcome/SOS then starts on local access. Candidate not built/tested; target 402 cumulative including 3 pending migration fixtures and 1 new startup fixture. No schema change or DB-C activation. Validate incrementally with scripts/Build-V1StartupCandidate.ps1, no install or emulator tests in build stage; prefer existing physical device for subsequent qualification if emulator remains unstable. No performance gain claimed.

## P1 startup build receipt — 2026-12-03
Operator receipt 38fec96: JDK25 launcher/daemon and Gradle9.7 PASS; environment probe 3m13s; debug assembly, test APK assembly and lint PASS in 14m58s, 19 executed/61 up-to-date of 80 tasks, one worker. Evidence Startup-Candidate-20261203-171642. No install or tests yet; 398 cumulative preserved, target 402. New scripts/Qualify-V1StartupCandidate.ps1 reuses exact built APKs, hashes them, uses non-streaming replacement install without data clearing, checks cold launch and process survival, captures package size and memory, runs focused startup fixture then migration class once. Bounded commands, no fixed RAM gate, no Gradle/reboot/wipe. Explicit device serial optional for existing authorized physical device; debug fixture data only. Stop on failure and retain evidence; no automatic retries. No production cutover or measured performance claim. Script not locally validated.

## P1 installation receipt — 2026-12-03
Operator receipt e316c4c, Startup-Runtime-20261203-181537: build source 38fec96; main debug APK 21695097 bytes SHA256 8646281FEDBC7970639DFFCCC8A936B43F8CBDE7112CAC57CE7889B3AFAFD348, test APK 1213856 bytes SHA256 E1BE6453F61DD07431DC4FB8EBE55483EE880B4B53AF0134DA818619FA02161E. Host free 2.33 GiB, Android system PASS, main replacement install PASS, test install timeout after 180s; actual test package state unknown, no launch or tests attempted. 398 cumulative, target 402. Separate app-only measurement from runner installation; new scripts/Measure-V1InstalledStartup.ps1 checks installed base APK hash against exact receipt, cold launch, PID survival and foreground, records PSS and existing exit/crash logs. No install/rebuild/reboot/wipe or test runner dependency. No retry of timed-out install. Debug APK size is not Play download or installed footprint. Physical device qualification and DB-B/DB-C remain open. New script locally unvalidated.
