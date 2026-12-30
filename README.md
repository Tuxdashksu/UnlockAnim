# UnlockAnim

An LSPosed module that animates home screen icons on unlock in the LineageOS launcher (Launcher3 / Trebuchet).

## Features

- Three animations: **Signature** (from the center, row by row), **Google Pixel** and **iOS** (unofficial recreations)
- Adjustable start delay (0–500 ms)
- Option to hide the fingerprint unlock ripple
- Restart the launcher and SystemUI from settings (needs root)
- English and Russian UI

## Requirements

- Android 8.0+ according to the manifest, but only tested on LineageOS 24 (Redmi Note 14 4G, `tanzanite`) and LineageOS 22.2 (Pixel 3a, `sargo`)
- Root and LSPosed / Vector

## Installation

1. Download the APK from [Releases](../../releases) and install it.
2. Enable the module in LSPosed with **System UI** and **Launcher3** in scope.
3. Reboot.

Open the settings from the **Unlock Anim** icon.

## Building

You need `javac`, `d8` or `dalvik-exchange`, `aapt2`, `zipalign`, `apksigner`, `zip` and `android.jar`.

The signing key is not in the repo, so create your own first:

```sh
keytool -genkeypair -keystore k.jks -storepass android -keypass android \
  -alias k -keyalg RSA -keysize 2048 -validity 10000 -dname CN=unlockanim
ANDROID_JAR=/path/to/android.jar ./build.sh
```

The result is `build/UnlockAnim.apk`.

## Troubleshooting

Look for `UnlockAnim` lines in the LSPosed logs to see whether the module loaded and the hooks were installed. If SystemUI starts crashing, disable the module in LSPosed.
Check https://t.me/tuxdashksuprjkt/539 for preview
