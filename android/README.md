# ClipFlow Android

Android app shell for the existing ClipFlow web application. The APK loads the production ClipFlow website inside a native Android WebView; it does not recreate the website UI in Compose.

## Requirements

- Android Studio / Android SDK 36
- JDK 17
- Gradle 8.13 (GitHub Actions installs it automatically)

## App identity and signing

- Application ID: `com.affm.clipflow`
- Launcher branding: existing ClipFlow logo resource
- Release signing: persistent GitHub Actions secrets. Keep the keystore and its passwords unchanged so future APKs can update the installed app.
- The APK uses the same web app as Vercel. Website changes appear in the APK after deployment; native shell changes require a new APK.

## Android integration

- WebView is restricted to the ClipFlow Vercel host allowlist and HTTPS.
- JavaScript, DOM storage, IndexedDB and the website service worker are available for the web app.
- Native file selection supports the website's video and audio inputs.
- Blob downloads from the video editor are streamed into Android's public Downloads collection.
- Android Back follows website history before closing the app.
- Cleartext traffic and arbitrary JavaScript bridge access are not enabled.

## Build

Open the `android` folder in Android Studio, or build from that folder:

```bash
gradle assembleRelease
```

The release APK is generated at:

`app/build/outputs/apk/release/app-release.apk`

## Deployment access requirement

The Vercel project currently has SSO protection enabled for non-custom domains. The APK's WebView needs a publicly reachable production hostname or a custom domain excluded from that protection. Do not disable Vercel SSO until the project owner explicitly approves the public-access change.
