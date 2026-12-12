# A142 Audio Probe 0.2

Independent shell diagnostic for Nothing Phone (2a), A142, no changes to Tether. Do not run on Oppo. Requires Shizuku shell UID 2000; no root. Reads four exact vendor mute parameters through AudioSystem. The BGS hypothesis comes from pulpoff/gsm2sip's MT6753 profile on Android 8.1; applicability to MT6886 is unverified. A native success code or a readback does not establish an audible effect.

## First use

Extract the artifact, copy the jar to /sdcard/Download/a142-audio-probe.jar. In aShell You on Nothing:

    cp /sdcard/Download/a142-audio-probe.jar /data/local/tmp/a142-audio-probe.jar
    CLASSPATH=/data/local/tmp/a142-audio-probe.jar app_process /system/bin A142AudioProbe status

Repeat status during a connected test call bridged to Oppo, using the existing working A142 profile. Share outputs first. UNKNOWN means the API didn't provide an explicit key=value baseline, not that the HAL necessarily lacks the feature.

## Optional controlled tests

Only on a consenting ordinary test call; one key per call, never on an important or emergency call. No automatic multi-key experiment. A test requires MODE_IN_CALL and exact readable baseline; if unknown, no write. A test changes one bit for up to ten seconds, checks readback, restores the baseline in finally and on normal process shutdown. Listen separately to the host speaker, Oppo downlink, and far-end voice from each microphone.

    CLASSPATH=/data/local/tmp/a142-audio-probe.jar app_process /system/bin A142AudioProbe test bgs-ul TEST

Other choices: bgs-dl, speech-ul, speech-dl. Only use after reviewing status. No change if already at target. Do not run concurrently with another probe or change the helper settings mid-test. The existing Tether helper may independently change audio; do not interpret a readback as proof of route isolation.

A forced kill, device crash, or failing HAL can defeat automatic restoration. If a pending marker remains, hang up the test call and explicitly run:

    CLASSPATH=/data/local/tmp/a142-audio-probe.jar app_process /system/bin A142AudioProbe recover RESTORE

Restoration is verified by readback; on failure the journal is retained. If regular calls remain affected, reboot Nothing. No audio capture, network, root, call control, recording or persistent system setting change is implemented. No claim of working BGS on A142 until hardware tests.

## 0.2
Use the previously tested HFP probe's standalone shell ContextImpl and verify the actual attribution UID/package. Construct AudioManager with that context rather than reusing a cached system service. All device, baseline, restoration and mutation safeguards remain unchanged.
