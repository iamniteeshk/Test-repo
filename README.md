# LuckyKerala Block

Android app that blocks `luckykerala.in` and every subdomain on the phone.

After install, open the app, accept the terms and conditions, then allow the Android connection prompt required for blocking. Blocking then stays on. There is no off switch. Uninstall the app to remove the block.

Android always shows its own VPN approval screen. A normal app cannot skip that system prompt.

## Install

1. Copy `dist/LuckyKeralaBlock.apk` to the phone.
2. Allow installs from the file manager or browser you use to open the APK.
3. Open **LuckyKerala Block**.
4. Read the terms, tick the agreement box, and tap **Agree and continue**.
5. Allow notifications if asked.
6. Tap **OK** on the Android VPN connection prompt.

A persistent notification stays visible while blocking is active. The app also restarts blocking after reboot.

## What it blocks

- `luckykerala.in`
- `www.luckykerala.in`
- any other `*.luckykerala.in` name
- connections to the IP addresses those names currently resolve to

The blocker uses a local VPN on the phone. Other websites and apps keep working.

If a browser still opens the site, set Android **Private DNS** to Automatic or Off, and turn off the browser's own secure DNS option.

## Build

```bash
./gradlew assembleRelease
```

The signed APK is written to `app/build/outputs/apk/release/app-release.apk`.
