# Keep a correction that matches several expenses (#61)

## Objective
When a chat correction matches several recent expenses, keep it and apply it to the expense the user picks in the next message, instead of losing it.

## Problem / why
`CorrectRecentExpense` is stateless: on several matches it replies `SEVERAL_MATCH` ("Repetí la corrección nombrando cuál") and stores nothing. The next message ("en yerba playadito") is extracted on its own, reads as a purchase without an amount, and ends as a new expense in `Other`. The original expense keeps its old value. The model is not wrong: it never sees the question or the list.

## Scope (agreed design)
- Unchanged: the matching (same channel, last 30 minutes, `contains` after normalizing and stripping a leading article); single match, no match and no-reference cases; the quota (1 per message, checked first).
- Several matches: store a `PendingCorrection` (the correction values: amount, description, `categoryId`, any of them; the candidate expense ids in load order, oldest first; the numbered options text as the user saw it, reused for the LLM pick and for repeating the question; an expiry) and reply with a numbered list in load order:
  ```
  🔎 Encontré varios gastos recientes de «yerba»:
  1. yerba amanda · $9.000,00
  2. yerba playadito · $10.000,00
  ¿Cuál querés corregir? Respondé con el número o describilo.
  ```
  Load order makes "la última" mean both the last in the list and the last one stored.
- Next message with a pending correction that has not expired: instead of the extractor, one LLM call gets the message and the numbered list (description, or category when there is none, and amount) and returns one of three results:
  - `Chosen(n)` with a valid n: apply the **stored** values to that expense (new values in the reply are ignored), delete the pending correction, reply "✏️ Corregí…".
  - `Unclear` ("yerba", both match), or a number out of range: keep the pending correction, reply "🤔 No me quedó claro cuál." plus the list again.
  - `Other` (a new expense, another correction, "dejá"): delete the pending correction; the message continues through the normal flow.
- Failures: LLM failure → `TRY_AGAIN`, pending correction unchanged. Chosen expense deleted from the panel → `NO_RECENT`, pending correction deleted (reuses `edit()`). Expired → ignored, as `PendingClarification`.
- Order in `replyTo`: empty → quota → pending correction → pending clarification → extraction. The two pending states never coexist (a correction is not applied while a clarification waits; a pending correction is resolved, or dropped, before anything else), so neither deletes the other.
- TTL: own property `conversation.correction.pending-ttl`, default `10m`.
- Discarded: preferring an exact match to avoid asking (the user prefers asking to guessing); applying new values given in the choice ("la amanda, pero eran 6000"); two results only (a null for "yerba" would send it down the new-expense path, the same bug); a global transaction or atomic claim (corrections are idempotent; see the revised note in #61).

## Design in code
- Domain `PendingCorrection` (class, `create`/`restore`): at least 2 candidates, at least one value to change; `candidateAt(n)` → `Optional<UUID>`; `isExpiredAt(Instant)`.
- Port `PendingCorrectionRepository` (save as upsert, find, delete), in-memory fake for tests; adapter with `JdbcClient`.
- Flyway `V9__create_pending_correction_table.sql`: PK `(user_id, channel)`, `candidate_ids UUID[]`, `options TEXT`, FK to `user_profile` and `category`; no FK per candidate (a deleted one is handled by `ExpenseNotFoundException`).
- Port `CandidatePicker` (LLM, needs a fake) returning a sealed `Pick`: `Chosen(int)`, `Unclear`, `Other`. Spring AI adapter with its own prompt and eval cases.
- `CorrectRecentExpense` owns the pending correction: stores it on several matches and exposes `resolvePending(...)` returning `Optional<String>` (empty = continue the normal flow).

## Constraints
- Small phases with review; one new concept per phase; design before code; no commit before approval.
- Effective TDD: off (no project/session setting enables it); ordinary checks per phase. Runner: `./mvnw test` with JDK 21 (`rm -rf target/surefire-reports` first).
- Until P3 adds the adapter, the `@SpringBootTest` classes fail for lack of a `PendingCorrectionRepository` bean (as in #49): commit P1-P3 together or keep them on one branch before the PR.

## Tasks
- [x] P1 Several matches store a `PendingCorrection`: domain, port, in-memory fake, list in load order, new question text. Unit tests.
- [x] P2 Resolve the pending correction with the three results using a fake `CandidatePicker`; wire it in `replyTo` with the agreed order. Unit and flow tests.
- [x] P3 Flyway V9 and `JdbcClient` adapter; test on real PostgreSQL (Testcontainers).
- [x] P4 `CandidatePicker` with Spring AI: prompt, adapter, eval cases.

## Acceptance criteria
From #61:
- Several matches, then a name-only reply naming one of them → that expense is corrected and no new expense is created.
- Pending correction, then a new expense with an amount → registered as today, pending correction dropped.
- Pending correction expired → a later name-only message is handled as today.
- `ArchitectureTest` and the existing tests pass.

Added in design:
- "yerba" (matches both) → the list is repeated, the pending correction is kept.
- "2", "el segundo", "la de 10 lucas" → expense 2; "la última" → the last one stored.
- The question no longer asks to repeat the whole correction.

## Progress / next step
Design agreed 2026-12-11. Branch `feat/pending-correction-choice` from `main` (`a3b78b9`).
P1 written (not committed, not checked off until approved): `PendingCorrection` (domain: `create`/`restore`, >=2 distinct candidates, >=1 value, non-blank options, `candidateAt(n)`, `isExpiredAt`), `PendingCorrectionRepository` port, `CorrectRecentExpense` saves it on several matches (options oldest first, money via `ExpenseText.money`) with the new `SEVERAL_MATCH` text, `conversation.correction.pending-ttl: 10m`. Refinement: the pending correction also stores the options text. A candidate always has a description (matching skips expenses without one), so the numbered list never falls back to the category. Tests: `PendingCorrectionTest` (6), `CorrectRecentExpenseTest` (14, fake `InMemoryPendingCorrectionRepository`), `RegisterExpenseFromTextTest` (20), `ArchitectureTest` (5): all pass. Full suite not run: `@SpringBootTest` classes lack a `PendingCorrectionRepository` bean until P3.
P1 reviewed by the user (2026-12-11).
P2 written (not committed): `CandidatePicker` port with sealed `Pick` (`Chosen(int)`, `Unclear`, `Other`); `CorrectRecentExpense.resolvePending(userId, channel, text)` → `Optional<String>` (chosen: delete pending, edit with stored values; unclear or out of range: `UNCLEAR` + options, kept; other: delete, empty); `edit()` now takes an `EditExpenseCommand` and the unknown-category reply (`INVALID` for a pending one, which stores only the category id). `replyTo` calls it right after the quota; a failure replies `TRY_AGAIN`. Tests: `CorrectRecentExpenseTest` 22 (incl. the #61 reproduction), `RegisterExpenseFromTextTest` 24 (two old tests now assert "no correction applied" instead of "service untouched"), `PendingCorrectionTest` 6, `ArchitectureTest` 5: all pass.
P2 reviewed by the user (2026-12-11).
P3 written (not committed): `V9__create_pending_correction_table.sql` (PK `(user_id, channel)`, FK `user_profile` and `category`, `candidate_ids UUID[]`, `options TEXT`, audit columns), `PendingCorrectionPersistenceAdapter` (`JdbcClient`, one `INSERT ... ON CONFLICT DO UPDATE`, `UUID[]` param and read back). `PendingCorrectionPersistenceAdapterTest` (7, PostgreSQL 17 Testcontainers): round trip, nulls, candidate order, replace, per channel/user, delete, unknown category rejected. Full suite: 458 run, 20 errors, 1 skipped: all in the 4 `@SpringBootTest` classes, single cause `No qualifying bean of type CandidatePicker` (until P4).
P3 reviewed by the user (2026-12-11).
P4 written (not committed): `SpringAiCandidatePicker` (own `ChatClient`, system prompt with CHOSEN/UNCLEAR/OTHER and "la última" = last option, user message "Options:\n...\nReply: ...", `PickAnswer(kind, number)`; non-JSON, missing kind or CHOSEN without number → `Unclear`; provider failure propagates), `LlmUseCase.PICK_CANDIDATE` (`pick-candidate` tag). `SpringAiCandidatePickerTest` (8, fake `ChatModel`). Opt-in `CandidatePickerEval` (20 cases, prints a table, never fails on a wrong pick) — not run yet (costs tokens, needs the user's OK). `TelegramReplyFlowTest`: the old "asks which one and changes nothing" test became the full #61 flow (list → "la de shell" → Shell corrected, no new expense, no pending row, extractor not called), `CandidatePicker` as `@MockitoBean`. Docs: observability tag, README eval section, `docs/testing.md` counts refreshed. Also tagged `LlmUsageQuotaTest` `@Tag("unit")` (it had no tag since #49, so the tag profiles skipped it). Full suite: 466 run, 0 failures, 1 skipped (opt-in `OpenAiConnectionTest`).
`CandidatePickerEval` run by the user (gpt-4o-mini): 18/20, both misses "la amanda" (± "pero eran 6000") → `Unclear` (safe side: the list is repeated). Prompt fix: description words name an option even if they look like a person's name, and a leading article or "de" does not matter (examples "el de shell", "la ypf", different from the eval cases). Re-run: 20/20, no regressions in the `Unclear`/`Other` cases.
Next: commit P1-P4 and open the PR closing #61.
