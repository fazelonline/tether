# Next-gen Android baseline

Base: upstream v1.3.8, e0a79c1d222fd45b3e3e0d306cc7b4b80487f3e6. Legacy branches are retained. Goal: two SIMs in Nothing A142, Oppo PLP110 as a remote phone, no root or mandatory local SIM.

## Phase 1
- A142 only: preserve the previously successful voice_downlink + policy_mix, wait for ACTIVE, no vendor or Telecom muting. Host microphone remains open; echo can occur if phones are close. Optional host-volume experiment OFF by default.
- All other devices and test line retain upstream behavior. Do not copy the earlier one-shot silent capture retry or forced managed routing into this baseline: assess upstream recovery first.
- Standard BLE L2CAP + Opus; HFP must not be concurrently used for audio. No new transport or dialer changes yet.
- Separate local SIM diagnostic on the existing ColorOS.3 client: use an ordinary, authorized test number; compare with/without spare SIM, verify which phone actually dials, inspect Telecom trace. Avoid accidental calls via the local SIM; no emergency numbers. A SIM is a diagnostic aid, not a requirement for the final architecture.
- Test both directions, both SIMs, lock screen, 10 consecutive calls, 30 minutes idle/reconnect, echo and far-end clarity. Report versions and logs. Preserve known working APKs and settings; CI signing may differ; don't uninstall until backup and rollback are ready.
- Follow-up: CompanionDeviceManager presence, managed incoming/native dialer, HFP diagnostics, LAN and remote transport, one audio owner at a time. No claim these are implemented.

## Acceptance
CI tests must pass before installation; on-device audio and connection verification are separate gates. Never auto-redial or route a call to a different SIM without the user's choice.

## Next-gen.2 incoming UI experiment
Client-only behavior change: initialize incoming connection before setting ringing/active, log callbacks, and after 1 s post one fallback CallStyle alert only if the self-managed Telecom connection is confirmed ringing and the normal UI callback did not post it. Respect Telecom refusal; do not force a second call or start audio without a connection. Add notification permissions and channel diagnostics. Test foreground, background and locked screen; verify answer/decline and cleanup. Host audio profile unchanged.

## Next-gen.3 PLP110 notification experiment
Post the deduplicated self-managed incoming alert on successful addNewIncomingCall submission, not after the Telecom UI callback. If the Tether app is visibly in front, also open its exact incoming call screen. In background use normal Android notification policy, no overlay or forced start. A refusal cancels the alert; answer taps before a connection exists wait once (800 ms) for the same ringing connection, never create a second call or bypass Telecom rejection. Host and audio behavior unchanged. This improves alert delivery opportunities, not a guarantee of working answer or lock-screen behavior on ColorOS.
