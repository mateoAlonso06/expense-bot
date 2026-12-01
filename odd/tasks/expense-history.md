# Expense history for the web panel: Movimientos screen (#18)

## Objective
Serve the Movimientos screen of the web panel (`expense-bot-front/design/screens/dashboard/Movimientos.dc.html`) with ready-to-render data: a monthly summary and the expense list going back in time.

## Problem / why
There is no endpoint to read expenses. The design computes totals on the client from the list. Decision: the server computes every number (one source of truth, shared later with the bot #40 and Análisis #19); the SPA only formats ("Hoy", "$ 813.000").

## Scope (agreed design)
Two endpoints, both scoped to the token's `sub`:

1. `GET /api/expenses/summary?month=YYYY-MM`
   - `month` is optional; default is the current month (app `Clock`). Malformed or future month -> 400.
   - Response: `month`, `currency` (ARS), `total`, `count`, `dailyAverage`, `byCategory[]` (`categoryId`, `name`, `total`, `count`, `share` with one decimal), sorted by total desc, only categories with spending.
   - `dailyAverage`: current month = total / days elapsed; past month = total / days in month.
   - Empty month: zeros and an empty list. Aggregation in the database (`GROUP BY`). Reused by Análisis (#19).
2. `GET /api/expenses?limit=30&before=<cursor>`
   - Keyset (cursor) pagination, newest first, crossing months: order `spent_on DESC, created_at DESC, id DESC`. The cursor is opaque (encodes the position of the last expense returned). No OFFSET.
   - `limit` default 30, max 100; invalid `limit` or cursor -> 400.
   - Response: `days[]` (`date`, `total`, `expenses[]`) and `nextCursor` (null on the last page).
   - Expense item: `id`, `description` (nullable), `categoryId`, `categoryName`, `amount`, `originalMessage`, `spentOn`.
   - A day can be split across two pages, so day totals come from the database for the days in the page (not summed from the page).
   - Month separators are drawn by the SPA from the dates.

Category id is returned next to the name: editing (`PATCH /api/expenses/{id}`) takes `categoryId`, and names are display data.

## Discarded
- One response with the full month: a sparse month leaves the screen almost empty and there is no way to go back.
- Loading N months at once: too much for active users, still empty for sparse ones.
- OFFSET pagination: skips or repeats rows when new expenses arrive, and gets slower with depth.
- Totals computed in the SPA: two sources of truth.
- Filters by amount and category: no screen uses them yet.

## Design feedback for the frontend (not in this scope)
- Movimientos has no way to edit an expense, although `PATCH /api/expenses/{id}` exists (#12).
- An expense may have no description: show a fallback (e.g. "Sin descripción").
- The limits card and the web quick entry stay as "Próximamente" (#20; quick entry needs its own issue and depends on #49).

## Constraints
- Small phases with review; one new concept per phase; outside-in (use case first).
- Effective TDD: off (no project/session setting enables it); ordinary checks per phase. Runner: `./mvnw test` with JDK 21.

## Tasks
- [x] P1 Summary: use case and read model in `expenses`; tests with mocks (default month, daily average current/past, empty month, share).
- [x] P2 Summary: `JdbcClient` aggregation queries; PostgreSQL tests.
- [x] P3 Summary: controller, `month` validation (400), web test.
- [x] P4 List: use case with cursor, grouping by day; tests with mocks.
- [x] P5 List: keyset query and day totals; PostgreSQL tests (page boundaries, ties on the same date).
- [x] P6a List: controller, `limit`/cursor validation (400), web test.
- [x] P6b End-to-end test with two users on the real database (each one gets only their own summary and list).
- [x] P7 Update #18 title and acceptance criteria on GitHub, then the PR.

## Acceptance criteria
From #18, as it will be updated:
- Only the authenticated user's expenses are returned, paginated by cursor, newest first.
- Invalid parameters return 400 with a clear message.
- The monthly summary is aggregated in the database.

## Progress / next step
Branch `feat/expense-history` from `main`. Design agreed with the user.
P1 done (c05939a): `GetMonthlySummaryUseCase`, `MonthlySummary` (+ `CategoryTotal`), `FutureMonthException` in the public API; `GetMonthlySummaryService` (current month and "today" from `Clock` in `expenses.time-zone`; share one decimal HALF_UP; daily average two decimals); port `ExpenseRepository.sumByCategory(userId, from, to)` returning `CategorySpending` rows. 7 tests with mocks. Full suite: 349 run (348 + 1 opt-in skipped), 0 failures.
P2 done (f825c43): `sumByCategory` query (`expense` inner join `category`, `GROUP BY c.id`); 4 PostgreSQL tests. Full suite: 353 run, 0 failures, 1 skipped.
P3 done (7b744d1): `GET /api/expenses/summary` in `ExpenseController`; malformed month 400 (Spring conversion), year below 1 400 (PostgreSQL date range), future month 400 (`FutureMonthException` mapped). 6 web tests. Full suite: 359 run, 0 failures, 1 skipped.
P4 done (8b6a230): `ListExpensesUseCase`, `ExpensePage` (`Day`, `Item`), `ExpenseCursor`; `ListExpensesService` (asks for limit + 1 to know if there is another page); ports `findPage` and `sumByDay`, adapter stubs until P5. 7 tests with mocks. Full suite: 366 run, 0 failures, 1 skipped.
P5 done (the commit after the `ListExpensesService` refactor, which reads the day totals in `execute` so `groupByDay` is pure): `findPage` (row comparison `(spent_on, created_at, id) < (...)`) and `sumByDay`; 7 PostgreSQL tests, checked to fail when the cursor compares the date alone. Full suite: 373 run, 0 failures, 1 skipped. Query plans measured (PostgreSQL 17, 500k expenses, 5k of the user, literals, cached): first page 0.17 ms, cursor deep in the history 0.13 ms, OFFSET 4500 11.7 ms, first page without the index 12.5 ms. `idx_expense_user_spent_on` is enough: (user, date) come from the index and only the rows of the same day are filtered and sorted; a wider index (created_at, id) gave 0.10 ms, not worth it.
P6a done (be1e21e): `GET /api/expenses` in `ExpenseController`; `ExpenseCursorText` (Base64 URL-safe `spentOn|createdAt|id`, keeps microseconds, rejects malformed or out-of-range values), `ExpensePageResponse`; limit 1 to 100 and invalid cursor 400. 7 web tests, 13 cursor tests. Full suite: 393 run, 0 failures, 1 skipped.
P6b done (c49a648): `ExpenseHistoryFlowTest` (4 tests), checked to fail without the owner filter in each of the three queries and with a cursor cut to milliseconds. `ExpenseCursorTextTest` was missing its `unit` tag. Full suite: 397 run, 0 failures, 1 skipped.
P7 done: #18 updated; PR #52 merged to `main` (27ac0fb) and #18 closed.
