# Material Reader — Release QA Checklist

Release-readiness checks for Material Reader. Tick a box (`- [ ]`) only
when the check has actually passed. Record the result, device, and date
for manual checks. Do not tick a box based on a guess.

Status note at the time of writing:

- HEAD `91d9185`: debug CI green.
- Release size and release runtime are not yet verified.
- Builds run in CI only. Do not build locally.

How to use this file:

- [ ] Record device model, Android version, and app version for runtime checks.
- [ ] Record the CI run number or link for automated checks.
- [ ] For a failed check, write what happened below the checkbox.

## 1. Automated (CI / cloud)

- [ ] Debug build and lint pass in CI. Evidence: run `48817724129`.
- [ ] Unit tests pass in CI with `testDebugUnitTest`. Tests cover the
  parser, the splitter, and the anchor logic. These tests are being
  added in this round.
- [x] Release dry-run via workflow_dispatch (version=1.0.0,
  publish=false): run `48819438353` success; Release APK size
  2,064,807 bytes (<10 MB target met for that build); AAB signer
  verified; artifact `material-reader-release` present; no GitHub
  Release published.
- [ ] Release build passes on tag: `assembleRelease` and
  `bundleRelease` run in CI.
- [ ] Release build is signed, and `apksigner verify` passes, as
  configured in the workflow.
- [x] Release APK size is under 10 MB (dry-run build):
  2,064,807 bytes.
- [ ] Lint report has been read and checked by a person. Note:
  `abortOnError=false`, so lint warnings do not fail the build.
  Warnings must still be reviewed.
- [x] Translations CI: run `48823046072` success.

## 2. Library / Import Runtime (real device)

- [ ] SAF picker can import an EPUB file.
- [ ] SAF picker can import a TXT file.
- [ ] Unsupported files are rejected: `.pdf` and `.docx` files are
  filtered out in the picker.
- [ ] A file with the wrong content but an EPUB name shows a proper
  error. The app does not crash.
- [ ] Imported books are still there after a device reboot. The
  copied files persist.
- [ ] Deleting a book removes its file, its reading progress, and
  its annotations.
- [ ] Search works correctly.
- [ ] Sorting works correctly, including for books with no author.
- [ ] A cover thumbnail appears after an EPUB is opened for the
  first time.
- [ ] A corrupt EPUB does not crash the library. The library still
  opens and other books still work.

## 3. Reader Runtime

- [ ] A large TXT file (over 5 MB) scrolls smoothly. The app does
  not freeze and memory use stays reasonable.
- [ ] EPUB fidelity spot-check: images, tables, and lists look right.
  Known v1 limit: the reader is text-only, so images show an alt-text
  placeholder. That is expected.
- [ ] Reading progress is restored at the correct place, including
  across chapter and block changes.
- [ ] Rotation: after the screen rotates (activity recreation),
  progress is still correct. Check that progress is saved when the
  reader screen is disposed.
- [ ] Font size `+` and `-` buttons work, and the chosen size is
  still set after the app is relaunched.
- [ ] Theme cycle works, and the chosen theme is still set after
  the app is relaunched.
- [ ] Brightness override works in the reader and is restored to
  normal when the reader is exited.
- [ ] TOC (table of contents) jump goes to the correct chapter.
- [ ] An empty book does not crash the reader.
- [ ] A book with only one paragraph does not crash the reader.

## 4. Annotations

- [ ] A bookmark can be added from the reader.
- [ ] A paragraph can be highlighted. The highlight shows as a
  paragraph background.
- [ ] The annotations hub lists bookmarks and highlights.
- [ ] An annotation can be deleted from the hub.
- [ ] Notes export: the exported file opens correctly and its
  content makes sense.
- [ ] Backup and restore: export a backup, clear app data (wipe
  app storage), then import the backup. Books, progress, bookmarks,
  highlights, and settings are all restored.
- [ ] An invalid ZIP file is rejected on import, and no existing
  data is lost.

## 5. Text-to-Speech (TTS)

- [ ] Google TTS engine works on the test device.
- [ ] Pico TTS engine works on the test device (if installed).
- [ ] Only offline voices can be selected. Network voices are
  excluded.
- [ ] Speech rate and pitch come from Settings and are applied.
- [ ] Sentence highlight follows the speech as it is spoken.
- [ ] Speech stops when the user goes back or exits. There is no
  zombie speech after leaving the reader.
- [ ] On a device with no TTS engine, the app shows a proper,
  graceful message.

## 6. Audiobook

- [ ] MP3 import, play, pause, seek, and speed change all work.
- [ ] M4B import, play, pause, seek, and speed change all work.
- [ ] Completion state is shown correctly when playback finishes.
- [ ] A file with no metadata (no title/artist tags) still plays
  and is shown sensibly.
- [ ] The scrubber works correctly on a very long file.
- [ ] Playback stops on exit. Known v1 limit: playback is
  foreground-only, with no background playback. That is expected.
- [ ] A file with an unsupported codec shows an error state. The
  app does not crash.

## 7. Accessibility / i18n

- [ ] TalkBack reads labels on icon buttons. Back buttons have
  `contentDescription` strings.
- [ ] The app respects the system font scaling setting.
- [ ] Contrast spot-check passes in dark theme.
- [ ] Contrast spot-check passes in sepia theme.
- [ ] Contrast spot-check passes in black theme.
- [ ] RTL smoke test: switch to an RTL locale (for example `ar`
  from `locales_config`). Layout does not break. Strings fall back
  to English where no translation exists.
- [x] All 15 locales present: all 101 keys translated in ar, de, es,
  fr, hi, id, it, ja, ko, nl, pt, tr, zh-rCN, zh-rTW (+in mirror);
  parity/AAPT verified; CI run `48823046072` success.

## 8. Large Screen

- [ ] Phone-first disclaimer is accurate. No tablet is available
  for this check, so large-screen support is not truly verified.
- [ ] Emulator or resizable preview sanity check done: reader is
  capped at 720dp max width, and library cards respect their caps.
- [ ] Recorded honestly: the app is NOT truly optimized for large
  screens yet.

## 9. Release / Tag Checklist

- [ ] Frozen version check passes: `versionName` is `1.0.0` and
  `versionCode` is `10000`.
- [ ] `CHANGELOG.md` created (if wanted for this release).
- [ ] `fastlane changelogs/10000.txt` is present.
- [ ] Required secrets are present in CI. Names only — never print
  values: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`,
  `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`.
- [ ] Tag `v1.0.0` triggers the release workflow.
- [ ] Signed release APK artifact is produced and verified.
- [ ] Signed release AAB (`bundleRelease`) artifact is produced
  and verified.
- [ ] Release APK size is under 10 MB (see section 1 for the
  recorded byte count).
- [ ] GitHub release assets follow the naming pattern, for example
  `material-reader-v1.0.0.apk`.

## 10. Known Limitations Accepted

These are accepted limits for v1. They are not failures.

- [ ] Paged reading mode is not yet available. Scroll mode is
  first.
- [ ] Arbitrary text-selection highlights are not yet available.
  Highlighting works per paragraph.
- [ ] Background audio is not yet available. The foreground-service
  permission question is still undecided.
- [ ] PDF, MOBI, and CBZ support are out of scope.
