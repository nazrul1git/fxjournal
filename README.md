# FX Journal

*Idea & concept by Nazrul Islam 🇧🇩*

Trading journal and chart analysis diary for the web (Kotlin/Wasm, Compose Multiplatform), built
with the Kotlin Toolchain 0.15.0 (no Gradle).

Live: <https://nazrul404.github.io/fxjournal/>

## Features

- Trades, limit orders, cash flow and up to 10 accounts.
- Dashboard with reports, market sessions and Key Overlaps.
- Chart analysis diary, daily plans and a calendar.
- Works offline after the first visit and can be installed (PWA).

## Data, backup and privacy

- The journal is stored in your browser. The last 3 snapshots are kept on the device.
- Backup file, plain or password-encrypted. CSV files are saved by the monthly clean-up.
- Transfer to another device with a QR code or a 16-character code, with Merge or Replace.
- Optional PIN screen lock (it does not encrypt the stored data).
- Monthly clean-up (every 3 months by default) and "Reset all" per section.

[How to use](https://nazrul404.github.io/fxjournal/how-to-use.html) ·
[Privacy policy](https://nazrul404.github.io/fxjournal/privacy.html) ·
[Feedback](https://t.me/FxJournalFeedback)

## Run

Every push to `main` tests, builds and deploys to GitHub Pages
(Settings → Pages → Source: **GitHub Actions**).

The transfer relay (`relay/`) is a Cloudflare Worker, deployed by the same workflow. It needs two
repository secrets (Settings → Secrets and variables → Actions):

- `CLOUDFLARE_API_TOKEN`: a token from the "Edit Cloudflare Workers" template.
- `CLOUDFLARE_ACCOUNT_ID`: the ID of that Cloudflare account.

After changing either secret or the `workers.dev` subdomain, run the workflow again, so the site
gets the right relay address.

On a computer:

    ./kotlin test -m domain -p jvm
    ./kotlin build
    ./kotlin run -m webApp

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the design.

The Noto Sans Bengali font is under the [SIL Open Font License](licenses/NotoSansBengali-OFL.txt).

## License

Copyright © 2026 Nazrul Islam ([nazrul404](https://github.com/nazrul404)). All rights reserved. See [LICENSE](LICENSE).
