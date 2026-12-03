# AdGuard DNS toggle (fork-only)

One tile that shows whether Android's Private DNS points at `dns.adguard-dns.com` and switches it on or off, for
TVs whose Settings have no Private DNS screen. Tile art from minimal-tv-icons (MIT).

Build: `./gradlew assembleRelease` (JDK 17, SDK 34). Install and grant once over ADB:

```bash
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell pm grant com.vondor.dnstoggle android.permission.WRITE_SECURE_SETTINGS
```

Permissions: `WRITE_SECURE_SETTINGS` only (granted over ADB; survives reboots). No network, no services.
