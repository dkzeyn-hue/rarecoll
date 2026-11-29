# COLLECTION — integrated Android project

Includes a no-login, read-only Android member app, three feeds, 15-second refresh, and an admin web panel usable from laptop or phone browser.

## Windows 10 laptop server
1. Install Python 3.11+ 64-bit from https://www.python.org/downloads/windows/ and enable Add Python to PATH.
2. Copy `server/config.example.json` to `server/config.json`.
3. Edit `server/config.json`: set `admin_key` to a unique secret at least 24 characters long. Keep it private.
4. Run `INSTALL.bat` once.
5. Run `START SERVER.bat`; keep both windows open.
6. Copy the `https://....trycloudflare.com` URL printed by Cloudflare Tunnel.
7. Open that URL plus `/panel` on laptop or phone browser; enter the Admin Key.
8. In Android app Settings, paste the base URL only (without `/panel`) and Save.

Laptop must stay on, awake, and connected to the Internet. Quick Tunnel URL is temporary and may change after restart.

## Build APK
1. Open this folder in Android Studio.
2. Let Gradle sync using Android Studio's bundled JDK.
3. Build > Build Bundle(s) / APK(s) > Build APK(s).
4. Debug APK is normally at `app/build/outputs/apk/debug/app-debug.apk`.

## Security and limits
- Admin Key is verified by the server and is not embedded in the APK.
- Members do not log in and can only read public posts.
- Anyone with the public tunnel URL can view the public feed.
- Upload only media you own or have permission to share.
- This is a source project, not a prebuilt or device-tested APK. Large videos use laptop disk and upload bandwidth.
