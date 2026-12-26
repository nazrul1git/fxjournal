# FX Journal

Trading journal and chart analysis diary for Web (Kotlin/Wasm) and Android, built with the
Kotlin Toolchain 0.15.0 (no Gradle).

**Status:** Phase 1 (setup). Not yet compiled: the first GitHub Actions run is the proof.

## Run

On GitHub: push, then open **Actions → Build**. It adds the `./kotlin` wrapper on the first run
and produces the `android-apk` and `web` downloads.

On a computer (after the first run, `git pull`):

    ./kotlin build              # both targets
    ./kotlin run -m webApp      # web app in the browser
    ./kotlin run -m androidApp  # emulator or connected phone

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design and open questions.
