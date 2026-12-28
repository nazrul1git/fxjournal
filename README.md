# FX Journal

*Idea & concept by Nazrul Islam 🇧🇩*

Trading journal and chart analysis diary for the web (Kotlin/Wasm, Compose Multiplatform), built
with the Kotlin Toolchain 0.15.0 (no Gradle).

Live: <https://nazrul404.github.io/fxjournal/>

- Works offline after the first visit and can be installed (PWA).
- Data stays in the browser, with automatic local snapshots, a downloadable backup file and CSV
  import/export.

## Run

Every push to `main` tests, builds and deploys to GitHub Pages
(Settings → Pages → Source: **GitHub Actions**).

On a computer:

    ./kotlin test -m domain -p jvm
    ./kotlin build
    ./kotlin run -m webApp

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design.

The Noto Sans Bengali font is under the [SIL Open Font License](licenses/NotoSansBengali-OFL.txt).

## License

Copyright © 2026 Nazrul Islam ([nazrul404](https://github.com/nazrul404)). All rights reserved. See [LICENSE](LICENSE).
