# FX Journal

Trading journal and chart analysis diary for the web (Kotlin/Wasm, Compose Multiplatform), built
with the Kotlin Toolchain 0.15.0 (no Gradle).

**Status:** Phase 5 (chart analysis, daily plan, summaries).

## Run

Every push to `main` builds the app and deploys it to GitHub Pages
(Settings → Pages → Source: **GitHub Actions**).

On a computer:

    ./kotlin test -m domain -p jvm
    ./kotlin build
    ./kotlin run -m webApp

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design and open questions.
