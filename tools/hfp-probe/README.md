# HFP Probe
Experimental shell-UID diagnostic for a paired Nothing Phone (2a). No APK installation, root, or SIM required. On an Android shell with UID 2000, copy hfp-probe.jar to /data/local/tmp and run:

```sh
CLASSPATH=/data/local/tmp/hfp-probe.jar app_process /system/bin HfpProbe status
CLASSPATH=/data/local/tmp/hfp-probe.jar app_process /system/bin HfpProbe connect
```

Status is read-only; connect sets HFP connection policy to allowed (100) only for the uniquely named paired device. It can persist. Disconnect requests disconnection; disable sets policy forbidden (0). Record the original policy before connecting. No automatic redial or calling. Android hidden API and vendor permission behavior must be verified on device.
