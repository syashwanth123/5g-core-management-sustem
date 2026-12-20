# Verification record

Reported lab observations from 17 December 2026, India Standard Time. Raw logs remain private.

| Experiment | Observation |
| --- | --- |
| Targeted JUnit run | 8 alarm, 7 reader-access and 6 metric tests passed. No failures, errors or skips. The Spring context smoke test was outside this run. |
| Running lab | 12 of 12 integration checks passed, including three external ping checks. |
| Live AMF change | 38412 to 38413 and back. The listener was checked after each transition. All 18 external ping requests across the two checks received replies. |
| Original one-hour run | 25 of 61 samples passed. In the other 36, AMF reported three registered UEs while SMF and UPF each reported zero sessions. |
| V1 one-hour run | 61 of 61 samples passed from 21:32:52 to 22:32:52. All three UEs appeared connected at each sample. |
| Controlled idle test | UE 003 entered CM-IDLE with T3512 running and all three sessions retained at the first sample. Registration succeeded, but the core removed the UE 003 session at 22:48:54. UE 001 later lost its session at 23:13:33. |

The patched run improved the observed sample pass rate from 40.98% to 100%. One-minute samples can miss short interruptions. The runs differed in idle behaviour, so the data cannot isolate the effect of the patch. No claim of permanent resolution is made.

## V2 verification · 20 December 2026 · IST

| Test | Observation |
| --- | --- |
| First idle attempt | Uplink traffic reconnected UE 003 before timer expiry. Excluded from the periodic registration results. |
| UE 003 retest | T3512 expired at 15:38:28.883. Registration succeeded at 15:38:28.887. All 25 samples passed. Ten additional pings returned with 30.278 ms average RTT. |
| Extended observation | All 61 samples over approximately one hour showed one gNB, three registrations, three SMF sessions and three UPF sessions. |
| Two-UE idle test | UE 001 and UE 002 completed periodic registration at 17:22:01.177 and 17:22:06.089. All 25 samples passed. |
| Final regression | 12 of 12 checks passed, including three of three external replies per UE. |

All UE addresses remained unchanged across the observed updates. Sampling cannot exclude brief interruptions. The tests cover one observed successful periodic update per UE in this VM. The two changes address different stages of registration. The logs support the ngKSI explanation without directly measuring its on-wire value.

## Remaining validation

- Test failure-triggered rollback separately. A successful planned reverse deployment exercises a different path.
- Restore the backup in an isolated environment and compare collections and configuration.
- Verify a clean deployment on a second VM. Treat anomalous SMF cumulative and QoS values as exporter observations pending reconciliation.
