# Lab execution guide

## Tested environment

Ubuntu 24.04.3 LTS on VMware, kernel 6.17.0-42-generic, Java 17, Maven 3.8.7, Python 3.12.3, MongoDB 8.0.32, Open5GS 2.8.0 and UERANSIM at commit 48554b7. The project uses Spring Boot 4.1.1. Use Maven or the included Maven wrapper where available.

## Prerequisites for live operation

1. Use a dedicated lab VM. Place the checkout at ~/5g-mgmt and the separate UERANSIM build at ~/UERANSIM. Preserve an existing working installation. Run the launcher as the lab owner.
2. Provision the local Open5GS services, MongoDB database open5gs, and three matching test subscriptions in PLMN 999/70. Prepare open5gs-gnb.yaml, open5gs-ue.yaml, open5gs-ue2.yaml and open5gs-ue3.yaml in the simulator config directory. Use DNN internet, SST 1 and dedicated lab credentials.
3. Configure ogstun at 10.45.0.1/16, IPv4 forwarding and outbound routing. The AMF NGAP endpoint and gNB target must agree at 127.0.0.5 port 38412. Metrics use port 9090 on 127.0.0.5, 127.0.0.4 and 127.0.0.7 for AMF, SMF and UPF respectively.
4. The test environment uses local SSH on port 2222 with the Yuma NETCONF subsystem, a private startup XML with access rules and a local SNMP agent on UDP 161. Provision netconf-config/persistent/amf.xml and the dashboard reader key and admin account privately. The application reads ~/.config/5g-mgmt/reader.key and supports an initial admin.seed. See LabSecurity.java for the bootstrap format. Never reuse operational credentials in a submission.
5. The supplied source snapshot assumes those host services and access controls already exist. It does not install or restore the VM. The local launcher requests privileges for selected operations. Check the paths and permission policy on the target VM.

## Simulator change

V2 includes V1. Apply only the combined patch, once. On a clean, separate UERANSIM checkout at the specified commit, run the following from its root.

```bash
git apply --check ~/5g-mgmt/tests/ueransim-registration-fix-v2.patch
git apply ~/5g-mgmt/tests/ueransim-registration-fix-v2.patch
cmake -S . -B cmake-build-release -DCMAKE_BUILD_TYPE=Release
cmake --build cmake-build-release --target nr-ue --parallel 2
```

The experiment used the rebuilt nr-ue in ~/UERANSIM/build alongside the existing nr-gnb and nr-cli. Stop the radio processes and retain the original executable before changing versions. The patch clears requestedNSSAI from the outer request copy in messaging.cpp.

V2 also copies the current security context type and key set identifier into registration updates when a context exists. With the launcher and radio processes stopped, copy the built executable from cmake-build-release/nr-ue to ~/UERANSIM/build/nr-ue after backing up the original. Compare both SHA-256 hashes and check the running executables after startup. To revert, stop the launcher and restore the saved binary.

## Run the prepared lab

```bash
cd ~/5g-mgmt
./lab5g.py start --write --probe
```

Keep this terminal open. Enter any credentials only at local prompts. Open [the dashboard](http://127.0.0.1:8080) and sign in. In a second terminal run the following.

```bash
cd ~/5g-mgmt
./lab5g.py status
./netconf-lab.sh check 38412
sudo -v
/usr/bin/python3 tests/lab-regression.py --ping
```

The ping option sends three requests per tunnel to 8.8.8.8. Omit it during an idle test. Run python3 tests/security-regression.py separately for each local test role. These permission checks create audit events. Stop the launcher with Ctrl+C when finished. System services may remain running.

## Configuration and recovery

A NETCONF commit updates the datastore. Check the live listener separately with sudo ss -HlnSp. In the tested lab the administrator can stage 38412 or 38413, compare ports and confirm deployment locally. This interrupts all three UEs. The launcher requests deregistration and checks for three consecutive readings of zero registrations, SMF sessions and UPF sessions. After deployment verify 1/3/3/3, gateway replies and external connectivity. On failure inspect the launcher output, datastore, two YAML endpoints and listener before retrying. A restored live configuration can still differ from the staged value.

## Repeat the idle experiment

1. Record all three UE addresses, three active sessions at each core function and the baseline regression results. Disable scheduled tunnel probes. Keep the VM awake.
2. From ~/UERANSIM run `./build/nr-cli --dump`. Use `./build/nr-cli <gnb-name> --exec "ue-list"` to identify current radio IDs. Substitute actual values for placeholders.
3. In the isolated lab, request `./build/nr-cli <gnb-name> --exec "ue-release <id>"`. Check each UE with `./build/nr-cli <ue-name> --exec "status"` and `--exec "timers"`. Confirm which UE entered CM-IDLE with T3512 counting down. Radio IDs can change.
4. Sample launcher status every 30 seconds for 25 samples. Retain per-UE and core logs privately. Avoid pings until the observation ends. If traffic wakes the UE early, record the trial as inconclusive and repeat.
5. Verify expiry, periodic update and acceptance for each target. Check for SM context releases, unchanged addresses and three sessions in both core functions. Run the ping regression afterwards. Repeat with the other two UEs in the same window, spacing releases by five seconds.
