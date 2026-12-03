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
