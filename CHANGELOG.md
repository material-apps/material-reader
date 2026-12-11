# Changelog

All notable changes to Material Reader are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and versions follow the `1.0.0` / `10000` scheme (versionName / versionCode).

## [Unreleased]

### Added

- Material Reader app scaffold — Material 3 Expressive, phone-first
  Android app with a library, reader, and audiobook player.
- Library
  - Import EPUB/TXT books from the device (no storage permission).
  - Search and sort books; book covers; continue reading; delete books.
- Reader
  - Scroll reading with contents/table of contents and progress resume.
  - Font size and line spacing controls.
  - Reading themes plus dynamic colour; brightness control.
- Bookmarks and highlights
  - Bookmarks and paragraph highlights while reading.
  - Notes hub across books; Markdown export of notes/highlights.
- Read aloud
  - Built-in offline voices with sentence highlighting.
- Audiobook player
  - Playback of MP3/M4B files in-app, with speed control.
- Backup and restore
  - Single local zip including progress, bookmarks, highlights, and
    settings; restore from the same backup format.
- Fully offline, zero permissions, no ads/analytics/trackers;
  phone-first design.
- Full translations in 15 locales

### Notes

- Not yet released; version 1.0.0 will be cut when release QA
  (`docs/QA.md`) passes.
- Page-turn mode, PDF support, and background audio playback are
  planned later (see `docs/PLAN.md`).
