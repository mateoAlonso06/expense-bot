# Spending totals by category and over time (#19)

Objective: two read-only endpoints for the web panel's Análisis screen, also reusable as LLM tools by #40.
Branch `feat/spending-totals`. Runner: `./mvnw test` with JDK 21. Delivery: one PR, one commit per reviewed phase.

## Specs
- S1 (#19): "An endpoint returns totals per category for a chosen period (month by default)."
- S2 (#19): "An endpoint returns totals over time (per day/week/month)."
- S3 (#19): "Amounts use a single currency, documented explicitly."
- S4 (#19): "Aggregation is done in the database, not in memory."
- S5 (agreed design): `GET /api/expenses/summary` keeps its contract. New endpoints:
  `GET /api/expenses/totals/by-category?from&to` and `GET /api/expenses/totals/over-time?from&to&granularity=day|week|month`.
- S6 (agreed design): without `from`/`to`, the current month until today (Buenos Aires time). Only `to` → from the first
  day of its month. `to` after today is cut to today. `from` after `to`, a period starting after today, or a malformed
  date → 400.
- S7 (agreed design): by-category reuses `ExpenseRepository.sumByCategory`; sorting and shares are shared with the
  monthly summary instead of copied.
- S8 (agreed design): over-time gives one point per period `{start, total, count}`, periods without expenses as 0,
  weeks start on Monday (`date_trunc`), the edge weeks only add days inside the range, more than 366 points → 400.

## Tasks
- [ ] P1 — S1, S3, S5, S6, S7: by-category use case and endpoint. Inline.
- [ ] P2 — S2, S4, S6, S8: over-time query, zero filling, endpoint; PostgreSQL test. Inline.
- [ ] P3 — Docs (README, `docs/testing.md`); the Análisis screen goes in the frontend repository as its own PR.

## Log
- L1 (2026-12-21, user): "si, arrancá con la nota de diseño de la #19", then "si, arrancá con la fase 1" after the
  design note and the explanation of reusing `sumByCategory`.
- P1 done, waiting for review: `GET /api/expenses/totals/by-category`, `GetSpendingByCategoryUseCase`,
  `InvalidPeriodException` (400). `CategoryTotal` moved out of `MonthlySummary` (same JSON) and `CategoryBreakdown`
  holds the sorting and shares for both summaries. A RED test caught a misleading message: `from` after today without
  `to` said "'from' must not be after 'to'"; "starts after today" is now checked first. 15 new tests (10 service,
  5 controller); full suite 523 run, 0 failures, 1 skipped.
