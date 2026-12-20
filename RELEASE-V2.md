# V2 · Session retention during periodic registration

20 December 2026 · Open5GS 2.8.0~noble5 · UERANSIM 48554b7

V1 cleared requested NSSAI from the outer request copy. Registration succeeded, yet the core released sessions. V2 also supplies the current NAS security context type and key set identifier when available. This preserves the existing authentication checks. The change is confined to the simulator.

## Observed registration sequence

```mermaid
sequenceDiagram
    participant U as Simulated UE
    participant G as gNB
    participant A as AMF
    participant M as Lab monitor
    G->>U: Release radio connection
    U->>U: Enter idle and wait 540 seconds
    U->>G: Reconnect for periodic registration
    G->>A: Forward registration request
    A-->>G: Registration accept
    G-->>U: Deliver acceptance
    Note over U,A: UE reports successful periodic registration
    M->>M: Check UE address and SMF and UPF counts
    M->>U: Test tunnel after observation
```

The diagram summarizes the observed flow and omits intermediate signalling. Apply the [combined patch](tests/ueransim-registration-fix-v2.patch) to clean upstream source. The earlier patch remains for comparison. See the [lab guide](LAB.md) and [results](RESULTS.md).
