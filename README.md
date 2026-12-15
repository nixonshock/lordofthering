# lordofthering

Android app that syncs health data from Colmi R09-family smart rings (the ones that use the QRing app) in the background, shows it on a dashboard, and raises notifications when your own thresholds are crossed. Fully local: no vendor cloud.

## Get the APK

1. Open the **Actions** tab, pick the latest **Build APK** run.
2. Download the `lordofthering-debug-apk` artifact (a zip containing the `.apk`).
3. Install it on your phone (allow installs from your browser/files app when asked).

## First run

1. Grant the Bluetooth and notification permissions.
2. Close the QRing app, or forget the ring inside it. The ring only talks to one app at a time.
3. Device tab: **Scan for rings**, then **Pair** next to your ring (named like `R09_XXXX`).
4. Today tab: **Sync now**.
5. Device tab: **Allow unrestricted battery use** so Android doesn't kill the background sync.

## What it does today

- Background sync about every 15 minutes (WorkManager), reads the ring's own heart-rate log, daily steps and battery, and takes an hourly spot reading of SpO2 and heart rate while the ring is worn.
- Dashboard with latest values and charts; alert rules for high/low heart rate, low SpO2 and low ring battery.
- A Log tab that records every packet sent to and from the ring. If something looks wrong, share the log.

## Known limits

- The protocol comes from community reverse-engineering (tahnok/colmi_r02_client). Packet details for the R09 are unverified until tested on a real ring.
- Not yet read: sleep, HRV, stress, skin temperature, and the ring's passive SpO2 history.
- WorkManager can be delayed by Android power saving. The ring keeps its own heart-rate log, so data is delayed rather than lost.
- Readings are consumer-grade; alerts are your own limits, not medical advice.
