# Architecture

## Layers
    ui (Compose) -> presentation (ViewModel, StateFlow) -> domain (models, rules, repository interfaces)
                                                               ^
                                      data (Room on Android, IndexedDB on Web)

State flows one way: a screen sends events to its ViewModel and renders the StateFlow it exposes.
The domain layer is pure Kotlin in commonMain.

## Modules
- `shared`: everything common; `src@android` and `src@wasmJs` hold platform storage
- `androidApp`, `webApp`: entry points only

## Numbers and dates
- `Decimal`: Long with 8 decimals. Cent accounts divide by 100 exactly (for up to 6 entered decimals).
- Dates are `LocalDate`; "today" is in Bangladesh (fixed UTC+6). US summer time (second Sunday of
  March to first Sunday of November) will be a pure function. So the web build needs no time zone database.

## Storage schema, version 1
| Room table | IndexedDB store | Key | Indexes |
|---|---|---|---|
| accounts | accounts | id | |
| trades | trades | id | accountId, date |
| limit_orders | limitOrders | id | accountId |
| cash_flows | cashFlows | id | accountId, date |
| analyses | analyses | id | unique date+pair+timeframe |
| daily_plans | dailyPlans | id | unique date+pair |
| settings | settings | single row | |
| (files) | snapshots | createdAt | last 10 |

Room exports its schema JSON to `shared/schemas@android`.

## Backup file
`Backup`: schemaVersion, createdAt, deviceName, recordCounts, checksum (SHA-256), data.
Older versions are upgraded step by step before restore.

## Open questions (needed before Phase 2)
1. Cent accounts: are starting balance and deposits/withdrawals also typed in cents?
2. Max drawdown: after each trade, or after each day's total?
3. Bullish/bearish days in summaries: from the daily plan's HTF bias, or from the five timeframe trends?
