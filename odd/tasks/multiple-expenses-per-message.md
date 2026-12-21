# Register several expenses from one message (#46)

## Objective
One chat message that reports several separate purchases ("nafta 5000, café 1500, diario 800") stores one expense per item, all or none, and the bot replies with one summary.

## Problem / why
Today a message stores at most one expense. Users report a whole outing at once (and voice notes, #17, will make that more common). The extractor either keeps one amount or returns `AmbiguousAmount`, so the other items are lost or the user is asked a question that makes no sense.

## Scope (agreed design)
- **A stated total is one expense.** "gasté 50000 en carrefour" and "gasté 50000 en carrefour: leche 2000, queso 5000…" both store one expense of $50.000; the detail stays in `original_message`. No comparison of the total with the sum of the items, no warning, no spreading of discounts or taxes. A receipt (#16) follows the same rule later: one expense for the total, category from the merchant.
- **Separate amounts without a total are several expenses.** "nafta 5000, café 1500, diario 800" → 3 expenses. "en el super: leche 2000, queso 5000" → 2 expenses.
- **A heading is context only.** "fui al super:" helps pick each item's category; there is no "purchase" entity and no data-model change for grouping.
- **Items without an amount.** The items with an amount are stored. If exactly one item has no amount, the bot asks for it reusing `PendingClarification` (the answer stores it as a new expense of its own). If two or more have no amount, they are not kept anywhere (only one question can wait per user and channel; a queue of questions would mean a long back and forth): the bot stores the rest and says which were not stored ("No registré fideos ni paleta porque no tenían monto. Mandámelos con el monto."). An item with two possible amounts is treated as an item without an amount (assumption, to confirm in review).
- **All or none.** The expenses of one message are inserted in one transaction in `expenses`.
- **Reply.** One summary listing every stored expense and the total:
  ```
  ✅ Registré 3 gastos:
  • nafta · $5.000 · Transporte
  • café · $1.500 · Alimentación
  • diario · $800 · Otros
  Total $7.300
  ```
- **Single-expense messages work exactly as today** (same reply, same flow).
- **Corrections after several items.** Every new expense gets a `message_ref` (a UUID generated once per incoming message, shared by all its expenses; `NULL` only for rows stored before the migration). A correction without a reference takes the most recent expense as today, then keeps the recent expenses with its same `message_ref`: one → corrected directly; several → the numbered list and the `PendingCorrection` + `CandidatePicker` flow from #61 ("🔎 Ese mensaje registró 3 gastos: … ¿Cuál querés corregir?"). A correction with a reference ("no, el café eran 2000") is unchanged.
- **Noted for #23:** cap the number of custom categories per user: every category goes into the LLM prompt and is a lookup.
- **Out of scope:** voice notes (they reuse this flow once #17 transcribes them); receipts (#16); custom categories (#23).
- **Discarded:** storing the items and comparing them with the stated total (taxes, tips, discounts and rounding make the sum differ, and the total is what was paid); a purchase entity; grouping by comparing `original_message` text (two identical messages would look like one); the Telegram `update_id` as the group id (ties the domain to a channel); filling `message_ref` only for multi-item messages (adds a null special case for nothing).

## Design in code
- Flyway `V10`: `ALTER TABLE expense ADD COLUMN message_ref UUID` (nullable). No index: the filter runs in Java over the short list of recent expenses.
- `expenses`: `Expense` gains `messageRef`; `RegisterExpenseCommand` and `RegisteredExpense` gain `messageRef`; the adapter writes it on insert and reads it in `findRecent` (same query, one more column).
- `expenses`: `RegisterExpenseUseCase` has one method, `execute(List<RegisterExpenseCommand>)`, one `@Transactional` call (all or none); a single expense is a list of one.
- `conversation`: `Extraction` gains a sealed variant with the list of item drafts plus the descriptions of the items without an amount; every `switch` over `Extraction` handles it. While a clarification is pending, a multi-item message is a new message, as a single new purchase is today.
- `conversation`: the expense prompt and its response schema allow a list of items, with the rules above (total → one expense; separate amounts → items; heading → category context).
- `CorrectRecentExpense`: without a reference, the candidates are the recent expenses sharing the most recent one's `message_ref`.

## Constraints
- Small phases with review; one new concept per phase; design before code; no commit before approval.
- Load the `java-springboot` skill before any Java change.
- Effective TDD: off (no project/session setting enables it); ordinary checks per phase. Runner: `./mvnw test` with JDK 21 (`rm -rf target/surefire-reports` first).
- Opt-in eval (`RUN_LLM_TESTS=true`) needs `OPENAI_API_KEY`; the user runs it (the agent cannot read `.env`).

## Tasks
- [x] P1 — `message_ref`: V10 migration, domain field, command/record, insert and `findRecent`; the single-expense path generates one ref per message. Tests: domain, persistence (Testcontainers), use case.
- [x] P2 — Register several expenses all or none in `expenses` (one transaction). Tests: all stored with the same ref; one invalid → none stored.
- [x] P3 — `Extraction` multi-item variant handled in `RegisterExpenseFromText`: register all, summary reply, items without an amount (one → clarification, several → listed as not stored); a cap on items per message (e.g. 20). Tests with a mocked extractor; single-expense tests unchanged.
- [x] P4a — Spring AI extractor: schema with items, prompt rules; adapter tests with a mocked `ChatModel`.
- [x] P4b — Eval cases (total with detail, separate amounts, heading, missing amount) scored per item; the user runs the eval. Split from P4 because the eval has its own case/outcome/metrics/report classes.
- [x] P5 — Correction without a reference after a multi-item message asks which one (reuses #61). Unit tests and one Telegram flow test.
- [x] P6 — Docs: README / `docs/testing.md` counts and names, `docs/observability.md` if a tag changes.

## Acceptance criteria (from #46, adjusted by the design)
- A message with several separate items, each with an amount, stores one expense per item, all or none.
- Items under a heading get the category that fits them and their group.
- One summary reply lists every stored expense and the total.
- A message with a stated total stores one expense for the total.
- A single-expense message keeps working exactly as today.
- The eval dataset includes multi-item cases, scored per item.
- A correction without a reference after a multi-item message asks which expense.

## Checks
- Per phase: targeted tests, then `./mvnw test` (ArchitectureTest included).
- P4: `ExtractionEval` run by the user, results recorded here.

## Progress
- Design agreed in conversation (2026-12-13).
- P1 committed (`bd1f2b8`): full suite 468 run, 0 failures, 1 skipped.
- P2 committed (`bc057e6`): the use case has one method, `execute(List<RegisterExpenseCommand>)`; categories load in one query. Full suite 476 run, 0 failures, 1 skipped.
- P3 committed: `Extraction.SeveralPurchases(items, withoutAmount)`; cap `MAX_PURCHASES = 20`. RegisterExpenseFromTextTest 32, ExtractionTest 4, ArchitectureTest 5; full suite 485 run, 0 failures, 0 errors, 1 skipped. Nested calls split into named local variables (readability rule agreed with the user). The extractor does not produce the variant yet (P4).
- P4a committed: `ExtractedExpense.items` + `ExtractedItem`; prompt rules for a stated total, separate purchases, headings and items without an amount. SpringAiExpenseExtractorTest 23 (5 new); full suite 490 run, 0 failures, 0 errors, 1 skipped.
- P4b: dataset +6 cases (60): 4 several purchases (separate amounts, heading, one without amount, one per line) and 2 stated totals. `ExtractionCase.items`, kind SEVERAL; per-purchase metrics `items` and `itemCategory` (summary, report.md, report.json; not in the HISTORY row, whose columns stay as they are). Full suite 500 run, 0 failures, 0 errors, 1 skipped. Pending: the user runs the eval.
- P4b eval runs: ordered steps broke "gasté 3000" and the stated total (56/60); a stated total now wins over items in Java; a "single amount" step fixed "gasté 3000" but lost the item without an amount (57/60, items 8/10), so the single amount became the fallback rule.
- 2026-12-21: OpenAI retires `gpt-4o-mini` on 2027-01-14. Switched to `gpt-6-luna`, reasoning `none` (#45): extraction 60/60 amounts, 48/49 categories, items 10/10; candidate picker 20/20 (18/20 before). Full suite 502 run, 0 failures, 1 skipped.
- P4b committed (`78f1012`), model switch committed (`0e0cd9e`).
- P5 reviewed and committed (`b14787f`): `CorrectRecentExpense` asks which expense when the last message stored several. `created_at` is now `clock_timestamp()` on insert: `now()` is the transaction start, so the expenses of one message tied and were listed in random order. 6 new tests (4 unit, 1 persistence, 1 Telegram flow), 3 of them seen failing first. Full suite 508 run, 0 failures, 1 skipped.
- P6 reviewed and committed: README, `docs/testing.md` (counts taken from a real run: 507 + 1 opt-in, 399 without Docker, 108 with it; two classes were missing from the list), `docs/observability.md`, ER diagram (`message_ref`), CLAUDE.md decisions, Engram and local memory.

## Next step
None: all tasks are done. Voice notes reuse this flow once #17 transcribes them.
