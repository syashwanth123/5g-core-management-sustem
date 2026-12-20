# 5G Core Management Dashboard

## 🎬 Project Demonstration

[▶ Watch the 5G Core Management System Demo](assets/5g-project-demo.webm)

[⬇ Download Demo Video](https://raw.githubusercontent.com/syashwanth123/5g-core-management-sustem/main/assets/5g-project-demo.webm)

This video demonstrates the implementation and operation of the
5G Core Network Management System using Open5GS, UERANSIM
and Spring Boot.

---


**Yashwanth S and Dilipa H · NMS project · Semester 7 · 20 December 2026**

This project brings Open5GS monitoring, subscriber administration, simulated UE connectivity and AMF configuration into one Spring Boot dashboard. The lab runs one UERANSIM gNB and three UEs on an Ubuntu VM. An operator can compare the UE's local session state with the core's session counts and test each tunnel separately.

[Project report](5G-Project-Report.pdf) · [Lab guide](LAB.md) · [Verification record](RESULTS.md)

## V2 session retention

After the nine-minute idle timer expired, each of the three simulated devices completed periodic registration in one of two controlled runs. All 50 samples showed three SMF sessions and three UPF sessions. Each tunnel passed a subsequent connectivity check.

[Release notes and registration sequence](RELEASE-V2.md) · [Combined simulator patch](tests/ueransim-registration-fix-v2.patch)

## Architecture

```mermaid
flowchart TD
    UI[Browser dashboard] --> APP[Spring Boot]
    APP --> DB[(MongoDB)]
    APP --> MON[Open5GS metrics and systemd]
    APP --> SNMP[Net-SNMP host agent]
    APP --> MODEL[YANG management model]
    MODEL --> YUMA[Yuma NETCONF datastore]
    APP --> LAUNCH[Local Python launcher]
    LAUNCH --> G[UERANSIM gNB]
    LAUNCH --> AMF[Open5GS AMF]
    UE[Three simulated UEs] --> G
    G --> AMF
    G --> UPF[UPF]
    AMF --> SMF[SMF]
    SMF --> UPF
```

The diagram shows principal dependencies. The Python launcher coordinates live changes. The browser never edits the AMF configuration file directly.

## What the application does

- **Monitor** AMF registration, SMF and UPF sessions, QoS counters and host SNMP information.
- **Operate** simulated UE tunnels, inspect packet loss and latency, and acknowledge or export alarms.
- **Configure** the AMF through NETCONF or a RESTCONF interface backed by the same datastore. Live port deployment requires separate confirmation in the launcher.
- **Administer** subscribers and dashboard accounts. Administrators can inspect audit events. Operators have selected operational permissions and viewers have read access.

## Quick verification

With Java 17 and Maven installed, run from the repository root.

```bash
mvn -Dtest=LabAlarmTest,LabMetricsTest,LabReaderTest test
```

These targeted tests use in-memory test data. Live integration requires the configured VM described in [LAB.md](LAB.md). The snapshot excludes operational credentials, the database, VM state and simulator binaries.

## Source layout

| Path | Purpose |
| --- | --- |
| src/main/java | Controllers, management services, persistence, security and alarms |
| src/main/resources/static | Dashboard |
| src/main/resources/yang | Management schema |
| lab5g.py and ue-reader.py | Lab orchestration and UE observation |
| netconf-lab.sh | NETCONF startup and consistency checks |
| src/test/java and tests | Unit tests, lab checks and simulator patch |

Open5GS, UERANSIM, MongoDB and Yuma are separate dependencies. The simulator change is supplied as a patch against UERANSIM commit `48554b7`. Retain upstream licensing when distributing modifications.
