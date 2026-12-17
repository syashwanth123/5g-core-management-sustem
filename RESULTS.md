# Verification record

Reported lab observations from 17 December 2026, India Standard Time. Raw logs remain private.

| Experiment | Observation |
| --- | --- |
| Targeted JUnit run | 8 alarm, 7 reader-access and 6 metric tests passed. No failures, errors or skips. The Spring context smoke test was outside this run. |
| Running lab | 12 of 12 integration checks passed, including three external ping checks. |
| Live AMF change | 38412 to 38413 and back. The listener was checked after each transition. All 18 external ping requests across the two checks received replies. |
| Original one-hour run | 25 of 61 samples passed. In the other 36, AMF reported three registered UEs while SMF and UPF each reported zero sessions. |
| Patched one-hour run | 61 of 61 samples passed from 21:32:52 to 22:32:52. All three UEs appeared connected at each sample. |
| Controlled idle test | UE 003 entered CM-IDLE with T3512 running and all three sessions retained at the first sample. Final periodic registration result pending. |

The patched run improved the observed sample pass rate from 40.98% to 100%. One-minute samples can miss short interruptions. The runs differed in idle behaviour, so the data cannot isolate the effect of the patch. No claim of permanent resolution is made.

## Remaining validation

- Inspect UE 003 and AMF logs for a T3512-triggered request and acceptance, then verify session retention beyond the previous retry window.
- Test failure-triggered rollback separately. A successful planned reverse deployment exercises a different path.
- Restore the backup in an isolated environment and compare collections and configuration.
- Verify a clean deployment on a second VM. Treat anomalous SMF cumulative and QoS values as exporter observations pending reconciliation.
