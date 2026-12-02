# TripGuard V1 manual acceptance — release gate
Use the separately installed non-debug acceptance APK (com.spenmer.tripguard.acceptance, debug test signing only). Existing development package/data remains untouched. This is not a public signed release. Use synthetic data until privacy qualification. Record PASS/FAIL/BLOCKED with device/OS, source SHA, evidence and defect ID. Never call real emergency numbers in tests; verify dialer only with safe test contact.
| ID | Scenario | Expected |
|---|---|---|
| MA01 | Fresh install, no network | Local welcome, acknowledgement required, no login or OTP |
| MA02 | Accept, cold restart, airplane mode | Home opens and saved local records remain |
| MA03 | Decline acknowledgement | No workspace entry; SOS remains accessible |
| MA04 | Add/edit car and motorcycle, set default | Records persist; selection reflected in planner |
| MA05 | Create trip with stops and distance/terrain | Tailored rules, no fabricated route or safety score |
| MA06 | Pre-trip check, start and finish | Correct lifecycle and evidence; one active trip |
| MA07 | Saved itinerary and stop notes offline | Data available, external availability not claimed |
| MA08 | Map handoff with consent and cancel | No unexpected external launch; clear unavailable result |
| MA09 | GPS permission denied/granted, stale fix | Clear feedback; no invented position |
| MA10 | Trusted contact and SOS | User-confirmed dialer only, no automatic dispatch |
| MA11 | Renewal dates and notification opt-in/out | Appropriate status; permission respected |
| MA12 | Actual notification, reboot and time change | Evidence from real device; no duplicate notification |
| MA13 | Export local records | User-selected JSON, warning, expected records, no account token |
| MA14 | Clear data during active trip | Blocked; trip and records preserved |
| MA15 | Clear after ending trip | Local data cleared, onboarding returns, external exports unaffected |
| MA16 | Audit five tabs and deep/back navigation | No subscription, social login, capture preview or unqualified OBD |
| MA17 | Accessibility and layout | Readable, usable controls, no clipping or misleading placeholders |
| MA18 | Inspect backup/permissions/storage | Document sandbox and encryption limits; security acceptance required |
| MA19 | Physical OBD | Deferred unless adapter/vehicle qualification separately passes |
| MA20 | Public release | Production signing, policy, Data Safety and Play testing; explicit PO authorization |
All scenarios NOT RUN initially. Debug regression is not a substitute. No public upload or production signing in acceptance script.
