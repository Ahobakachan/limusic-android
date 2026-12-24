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

## Android touch selection and group move

- Already present in the Android source: native Compose long press on a selectable song row enters selection and picks that occurrence. Ordinary taps play outside selection and toggle picks inside it. The ellipsis opens the regular track menu outside selection; Back closes selection without leaving the list.
- Keep the system long-press timeout and Compose touch slop, rather than port desktop's 450 ms mouse timer. Vertical scrolling remains a scroll, horizontal swipe-to-queue is disabled in selection, and long presses keep a picked row selected. Duplicate entries use occurrence IDs where available.
- For group reorder (not yet implemented), add a separate Move action in the selection bar on editable, fully loaded playlists in manual order. Offer a numeric final position plus an accessible pick-destination mode with a clear insertion marker. Preserve the selected tracks' playlist order and duplicate identities. Do not overload the long press or require dragging a finger across hundreds of tracks. Any optional drag uses a dedicated handle, with auto-scroll and cancel.
- Before release: check tap versus long press, scrolling, swipe cancellation, duplicate items, Back, paging, and actions on a real phone. The earlier Android CI run was blocked by the old API 37 package name; the workflow now tries the official 37.0 SDK name and fails explicitly instead of downgrading. The new selection regression test has not run locally.

## Preview SDK fix

API 37 base platforms are distributed as `platforms;android-37.0`. Keep all Gradle modules at `compileSdk = 37`, install the matching platform via SDK Manager, and accept the legacy unqualified platform only if it actually has android.jar. Do not silently downgrade to API 36 or bypass dependency metadata checks. The installer logic is covered by a fake-SDK shell check; the real GitHub runner must still verify compilation and host tests.

## Preview APK collection

Run 51030347524 passed Gradle host tests and APK assembly, but artifact collection assumed a fixed `androidApp-debug.apk` filename. Read AGP output metadata instead; require one unfiltered debug APK with the fork's application ID (single or universal), reject split-only/ambiguous/missing files, and verify its signature before publishing. The selector has six fixture tests; actual APK publication still needs a successful CI run. Debug signing remains runner-dependent.

## Android playlist position move
- Select tracks with long press, then use Move to position. For a partially loaded
  owned manual playlist, first load all tracks. The position is the group's first
  row after the move; selected occurrences keep their relative order.
- Read the account's complete manual order, require all occurrence IDs, and verify
  the full order after each single YouTube edit. Stop on any mismatch or account
  switch; after a failed request reload the actual order (some edits might have
  applied; do not claim rollback). No edits to non-owned, filtered, offline or
  non-manual playlists. No cross-device custom metadata sync yet.
- Existing Device Link uses the same server as desktop and already controls
  playback and handoff, including phone volume keys when controlling a desktop.
  No volume behavior changes in this stage. Pair using PC Settings > Devices >
  Link a phone and Android Settings > Integrations > Devices. History/searches
  are shared only after consent; YouTube playlist order is stored on the account.


## Permanent APK updates (Windows setup, once)

Preview runners previously generated a fresh debug signing key. Android correctly rejects updates
with a different certificate. The preview workflow now uses the private repository Actions secret
PLUS_ANDROID_SIGNING; its APK certificate is checked before upload. If the secret is not present,
the artifact is explicitly labeled ephemeral-key (not an update-compatible build).

On the owner's Windows PC, inspect and run scripts/init-plus-signing.ps1. It generates a key in
the Windows user profile only once, retains a private backup, and copies a signing bundle for the
GitHub Actions secret form. Never commit or share the bundle. Keep the original bundle securely;
re-running the script reuses it. If GitHub already has a key, do not create a replacement.

After adding the secret, rerun the latest preview workflow. The first APK with the new permanent
certificate cannot update an old ephemeral APK: back up app data where possible and reinstall
once. Subsequent previews keep this certificate, the original application ID and increasing
versionCode. Do not change the secret or regenerate the key. A rebuild of the same workflow run
has the same version code. The key stays private; the public certificate fingerprint is safe to log.

For the one-time migration, download the `limusic-plus-android-preview-stable-key` artifact only.
Do not uninstall the existing app until the stable-key build has completed successfully.
