# Architecture

## Layers
    ui (Compose) -> presentation (ViewModel, StateFlow) -> domain (models, rules, repository interfaces)
                                                               ^
                                      data (IndexedDB in the browser)

State flows one way: a screen sends events to its ViewModel and renders the StateFlow it exposes.
The domain layer is pure Kotlin in commonMain.

## Modules
- `domain`: models, repository interfaces and calculations, with unit tests (run on the JVM)
- `shared`: UI and view models; `src@wasmJs` holds browser storage
- `webApp`: entry point only

The app is web only. The Android module and Room schema from Phase 1 are in the git history.

## Numbers and dates
- `Decimal`: Long with 8 decimals. Cent accounts divide by 100 exactly (for up to 6 entered decimals).
- Dates are `LocalDate`; "today" is in Bangladesh (fixed UTC+6). US summer time (second Sunday of
  March to first Sunday of November) will be a pure function. So the web build needs no time zone database.

## Storage schema, version 1 (IndexedDB "fxjournal")
Stores keyed by `id`: accounts, trades, limitOrders, cashFlows, analyses, dailyPlans, settings.
`snapshots` is keyed by `createdAt`. Records are JSON; decimals are written as text.
The app loads all records into memory and writes each change in one transaction.

## Backup file
`Backup`: schemaVersion, createdAt, deviceName, recordCounts, checksum (SHA-256), data.
Older versions are upgraded step by step before restore.

## Calculation rules
- Cent accounts: every amount is typed in cents, including starting balance and cash flows.
- Statistics use closed trades only. Max drawdown is measured after each trade.
- Trades are ordered by date, then by when they were first entered (drawdown and streaks).
- Calendar week totals count only the days inside the month.
- Confluence is "-" when no timeframe has a trend; all Range is "Mixed".
- Bullish and bearish days come from the daily plan's HTF bias.
- A timeframe is "filled" once any field in it has a value.
- Trend, review and the five analysis timeframes are fixed lists, because calculations depend on them.

## Backup

- A backup is one JSON file: schema version, time, device name, record counts, SHA-256 checksum, data.
- A snapshot (last 10) and the Drive upload run about a minute after the last change, when the tab
  goes to the background, and before every restore, reset or import (snapshot only).
- Drive keeps the newest 20 files plus the newest of each day for 30 days.
- An empty database is never uploaded. On first sign-in, or when another device has uploaded since,
  auto backup waits until the user chooses Restore or Keep.
- The access token is held in memory only. Unchanged data (same checksum) is not uploaded again.

## Monthly clean-up

On by default. From the 1st of a month (Dhaka), records dated before it are removed after the user
downloads CSV files and confirms. Closed P/L and cash flows are added to each account's starting
balance. Accounts, settings, open trades, pending orders and snapshots stay. Old Drive backups
follow the normal retention rule.
