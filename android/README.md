# ClipFlow Android

Native Android app for ClipFlow, built with Kotlin and Jetpack Compose. This is a separate Gradle project inside the existing ClipFlow repository; the website source and its Vercel deployment are not changed by this app module.

## Requirements

- Android Studio with Android SDK 36
- JDK 17
- Gradle 8.13 (the GitHub Actions workflow installs it automatically)

## Supabase configuration

The app uses the existing ClipFlow Supabase project and its existing Auth setup. It only uses the public publishable key; never put a service-role or secret key in an Android app.

Create `android/local.properties` and add:

```properties
SUPABASE_URL=https://ywntfkkkghdzkgzpswch.supabase.co
SUPABASE_PUBLISHABLE_KEY=YOUR_SUPABASE_PUBLISHABLE_KEY
```

This file is ignored by Git. For CI builds, configure GitHub Actions secrets named `SUPABASE_URL` and `SUPABASE_PUBLISHABLE_KEY`.

## Build

Open the `android` folder in Android Studio and run the app, or build from that folder:

```bash
gradle assembleDebug
```

The debug APK is generated at:

`app/build/outputs/apk/debug/app-debug.apk`

## Current milestone

- Native Android project foundation
- Liquid-glass dark interface
- Email/password sign-in and sign-up using the existing Supabase Auth
- Native navigation shell for Dashboard, Idea Studio, Script Studio, Content Planner, Content Library, and Analytics

The next milestone wires each screen to the existing per-user Supabase tables and adds the native video project workflow.


## Native app branding
The Android launcher icon and in-app brand mark use the ClipFlow gradient play logo resource at `app/src/main/res/drawable/clipflow_logo.xml`.
