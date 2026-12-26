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

## Storage schema, version 1 (IndexedDB)
| Store | Key | Indexes |
|---|---|---|
| accounts | id | |
| trades | id | accountId, date |
| limitOrders | id | accountId |
| cashFlows | id | accountId, date |
| analyses | id | unique date+pair+timeframe |
| dailyPlans | id | unique date+pair |
| settings | single row | |
| snapshots | createdAt | last 10 |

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
