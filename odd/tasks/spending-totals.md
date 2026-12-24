# Spending totals by category and over time (#19)

Objective: two read-only endpoints for the web panel's Análisis screen, also reusable as LLM tools by #40.
Branch `feat/spending-totals`. Runner: `./mvnw test` with JDK 21. Delivery: one PR, one commit per reviewed phase.

## Specs
- S1 (#19): "An endpoint returns totals per category for a chosen period (month by default)."
- S2 (#19): "An endpoint returns totals over time (per day/week/month)." Narrowed on 2026-12-22 (L4): per day and
  per month only; week is left out until a screen needs it.
- S3 (#19): "Amounts use a single currency, documented explicitly."
- S4 (#19): "Aggregation is done in the database, not in memory."
- S5 (agreed design): `GET /api/expenses/summary` keeps its contract. New endpoints:
  `GET /api/expenses/totals/by-category?from&to` and `GET /api/expenses/totals/over-time?from&to&granularity=day|month`
  (`day` by default).
- S6 (agreed design): without `from`/`to`, the current month until today (Buenos Aires time). Only `to` → from the first
  day of its month. `to` after today is cut to today. `from` after `to`, a period starting after today, or a malformed
  date → 400.
- S7 (agreed design): by-category reuses `ExpenseRepository.sumByCategory`; sorting and shares are shared with the
  monthly summary instead of copied.
- S8 (agreed design, L4): over-time gives one point per period `{start, total, count}`, periods without expenses as 0,
  `start` is the period's first day (`date_trunc`), a period cut by the range only adds days inside it, an unknown
  granularity or more than 366 points → 400. The panel picks the range per view ("Este mes": `day` over the current
  month; "Últimos 6 meses": `month` from the first day of five months ago); the API's period rule stays as in S6.
- S9 (L5, L6): the panel follows the existing design `design/screens/dashboard/Analisis.dc.html` in the frontend
  repository, except the Vivienda rule: every category counts in the daily chart, the daily average and the
  projection. No `excludeCategoryId` on over-time.

## Tasks
- [x] P1 — S1, S3, S5, S6, S7: by-category use case and endpoint. Inline. Commit `e0b66ea`.
- [x] P2 — S2, S4, S5, S6, S8: over-time query, zero filling, endpoint; PostgreSQL test. Inline. Commit `79cb84a`.
- [x] P4 — S9: `excludeCategoryId` on over-time. Inline. Commit `d2d8d53`; dropped in L6 by the revert commit that follows it (panel: `a8fe537`).
- [ ] P3 — Docs (README, `docs/testing.md`); the Análisis screen goes in the frontend repository as its own PR.

## Log
- L1 (2026-12-21, user): "si, arrancá con la nota de diseño de la #19", then "si, arrancá con la fase 1" after the
  design note and the explanation of reusing `sumByCategory`.
- P1 done, waiting for review: `GET /api/expenses/totals/by-category`, `GetSpendingByCategoryUseCase`,
  `InvalidPeriodException` (400). `CategoryTotal` moved out of `MonthlySummary` (same JSON) and `CategoryBreakdown`
  holds the sorting and shares for both summaries. A RED test caught a misleading message: `from` after today without
  `to` said "'from' must not be after 'to'"; "starts after today" is now checked first. 15 new tests (10 service,
  5 controller); full suite 523 run, 0 failures, 1 skipped.
- 2026-12-22, user: "si agregalo como un cambio chico" (Swagger UI for local development, outside #19's specs).
  Commit `01d177e`: docs public behind `API_DOCS_ENABLED` (default false), bearer scheme for *Authorize*. Risk item 2;
  independent verifier PASS on all points. 8 new tests; full suite 530 run, 0 failures, 1 skipped.
- 2026-12-22, user: "continuemos con la implementacion de la issue". P1 committed as `e0b66ea`; P2 starts with its case
  table.
- L4 (2026-12-22, user): after the Análisis mockup and two views ("Este mes" by day, "Últimos 6 meses" by month,
  dates computed by the panel, no week view): "si, vamos con eso".
- P2 done, waiting for review: `GET /api/expenses/totals/over-time?granularity=day|month` (`day` by default).
  `ReportingPeriod` holds the period rule for both reports (P1 service now uses it, its 10 tests unchanged).
  `sumByPeriod` groups with `date_trunc(:unit, spent_on::timestamp)::date` (checked on postgres:17: on a plain date
  `date_trunc` returns `timestamp with time zone`, so the cast avoids depending on the session's time zone). Zero
  filling and the 366-point cap in the service; `GranularityConverter` reads lowercase values, an unknown one is a 400;
  `SpendingOverTimeResponse` writes the granularity in lowercase. RED observed per layer; 18 new tests (7 service,
  4 PostgreSQL, 7 controller); full suite 549 run, 0 failures, 1 skipped.
- 2026-12-23, user: "sinceramente no entiendo demasiado el codigo y me he perdido en algunas reglas pero a su vez quiero
  continuar con la app". P2 committed as `79cb84a`. P3 backend docs: README feature list (spending totals API; it also
  no longer claims the panel edits expenses: `PATCH` exists but the panel does not call it), `docs/testing.md` counts
  548 (fast 436, integration 112) and the new test classes. The Análisis screen in the frontend repository is pending.
- L5 (2026-12-23, user): after finding the existing Análisis design (one page with a month selector, daily chart
  without Vivienda by default, categories, last 6 months with projection) and the missing piece in the API: "si hace
  eso, y añadi la regla para revisar las maquetas del frontend como punto de inicio a la hora de generar los endpoints
  y si hay que hacer ajustes ya partimos desde ahi y no desde 0". Rule added to CLAUDE.md.
- P4 done: RED was a compile failure (new signature); the condition is only added to the SQL when a category is
  given (a NULL comparison would match no row). 4 new tests (service, PostgreSQL, 2 controller); full suite 553 run,
  0 failures, 1 skipped; docs/testing.md 552 (fast 439, integration 113).
- L6 (2026-12-23, user): "vamos por el punto c" — drop the design's Vivienda rule (daily average and projection
  without Vivienda, the "Incluir Vivienda" toggle). Reason: it came from the mockup without analysis, Vivienda has no
  stable id so the panel matched it by name, and it assumes the user's large fixed expense is rent. Backend reverts
  `d2d8d53`; the panel averages every category and projects `average × days in month`.
