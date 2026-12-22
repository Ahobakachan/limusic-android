# Limusic Plus 0.1.0 — Android preview

Unofficial GPLv3 derivative; upstream copyright and licenses remain intact.
Development branch: limusic-plus-dev. Original master is kept untouched.

- Display-only uploader label cleanup in full-width track rows. Group reorder for Android is still pending.
- Separate Android applicationId: com.ahobakachan.limusicplus.android. App label and launcher shortcuts updated; original Kotlin namespace retained.
- Releases/update metadata are read from this fork, not upstream.
- Existing limusic:// URI scheme is retained for compatibility (including Discord OAuth). Both apps installed may compete to open shared links; test before changing this protocol.
- CI: .github/workflows/plus-android-preview.yml runs host tests and builds a debug-signed APK, uploads an Actions artifact. Enable Actions on the fork.
- Debug signing is not a permanent update identity: installs from different runners might require uninstalling the previous preview; back up test data first. A dedicated release key and reproducible signed release are required before public distribution.
- No user-account or playback changes were made. Android SDK/Gradle host tests have not been run locally.
