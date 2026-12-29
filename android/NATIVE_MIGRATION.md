# ClipFlow Native Android Migration

This branch is an isolated native migration foundation. The existing main branch and current APK implementation remain untouched.

## Non-negotiable runtime requirement
- Android UI is rendered with Jetpack Compose.
- No WebView, PWA, TWA, browser runtime, or hosted website shell in the native app.
- Keep application ID `com.affm.clipflow` and the existing release signing key for update compatibility.

## Current milestone
- [x] Create isolated migration branch.
- [x] Replace WebView Activity with a Compose entry point.
- [x] Add native navigation destinations matching the web workspace.
- [x] Establish the ClipFlow dark glass visual tokens and dashboard shell.
- [ ] Port Supabase authentication and session persistence.
- [ ] Port local-first data model and cloud sync with the existing table/RLS contracts.
- [ ] Port Ideas, Scripts, Planner, Library, Analytics and Profile interactions.
- [ ] Implement Auto Editor with a native Android media pipeline and feature parity tests.
- [ ] Add automated tests and verify a signed APK can update the current installation.

## Feature parity reference
The web source of truth is the repository's existing `index.html`, `app.js`, `styles.css`, `video-editor.js`, and `video-engine.js`. Do not silently remove functionality during migration.

## Safety of releases
Do not merge this branch or replace the production APK until authentication, data migration, editing, signing, and device QA pass.
