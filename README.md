# Material Reader

Material Reader — a Material 3 Expressive book reader for Android.
Works fully offline: import EPUB/TXT books, pick up where you left off,
keep bookmarks, highlights and notes on your device.

Status: in development.

## Features

Implemented in development:

- Library with search, sort, continue reading, and book covers.
- Scroll reader with contents, font size and line spacing controls,
  themes (system, light, dark, sepia, black, plus dynamic colour),
  and brightness override.
- Bookmarks, paragraph highlights, and a notes hub across all books,
  with Markdown export.
- Read aloud (TTS) with your phone's built-in voices — offline voices
  only, with sentence highlighting as it speaks.
- Audiobook player for MP3/M4B files, with in-app playback and speed
  control.
- Backup and restore to a single local zip file.

## Privacy

- No accounts, ads, analytics, or tracking.
- No permissions requested.
- Books are copied on-device when imported; everything stays on your phone.
- Export and backup happen only where you choose, to files you pick.

## Large screens

Phone-first: the app is designed phone-first. It runs on tablets and
foldables, but large-screen layouts are not yet optimized.

## Building

- GitHub Actions only — no local builds and no Gradle wrapper in repo,
  matching the collection rules.
- Release builds are signed in CI from repository secrets.

## Roadmap

See [docs/PLAN.md](docs/PLAN.md) for the plan and roadmap.

## License

GPL-3.0 — see [LICENSE](LICENSE).
Third-party notices are in [THIRD-PARTY-NOTICES.md](THIRD-PARTY-NOTICES.md).
