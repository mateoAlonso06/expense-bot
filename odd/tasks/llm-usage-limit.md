# Limit LLM usage per user (#49)

## Objective
Cap how many messages per day each linked user can send to the LLM, so a user or a looping bug cannot spend without bound. Required before the public deploy (#50).

## Problem / why
Every text message from a linked user costs two paid LLM calls (classify the intent, then read the message). There is no limit today.

## Scope (agreed design)
- Count **messages** that reach the LLM (one message = 1, even though it makes two calls). Link codes, unlinked senders, `/start` and messages without text never reach the LLM and never count.
- The check runs in `RegisterExpenseFromText.replyTo`, after the empty-text check and before any other work. Over the limit: no LLM call, fixed reply with the limit and the reset time.
- Period: calendar day in a configured time zone (`America/Argentina/Buenos_Aires`). Limit and zone are configurable (`conversation.llm-quota.*`).
- Decisions stay in Java (which day it is, whether the limit is exceeded, the reply). PostgreSQL only increments atomically: table `llm_usage (user_id, period_start, count)`, PK `(user_id, period_start)`, `INSERT ... ON CONFLICT DO UPDATE SET count = count + 1 RETURNING count`. A new day is a new row: no reset logic in SQL, no cleanup for now.
- Reserve before calling: a failed LLM call still counts (it stops a looping bug). The reservation is its own statement, not part of the expense transaction. If the quota query fails, the message fails closed through the existing `TRY_AGAIN` path.
- One place for the limit (config today; plans in #51 replace it later).
- Discarded: in-memory counter (resets on every deploy), Redis (new infrastructure), refunding on LLM failure, HTTP rate limiting (tracked in #50).

## Constraints
- Small phases with review; one new concept per phase; design before code.
- Effective TDD: off (no project/session setting enables it); ordinary checks per phase. Runner: `./mvnw test` with JDK 21.

## Tasks
- [x] P1 Quota rule in the use case: `LlmUsageRepository` port, `LlmUsageQuota` (day in zone, limit check), check in `replyTo`, config; unit tests with an in-memory fake.
- [x] P2 PostgreSQL adapter: Flyway `V8__create_llm_usage_table.sql`, `JdbcClient` atomic upsert; test on real PostgreSQL (Testcontainers).
- [x] P3 Metric: counter of messages rejected by the limit; docs.

## Acceptance criteria (from #49)
- A user under the quota: the message is processed as today.
- A user who reached the quota: the LLM is not called and the bot replies with a fixed message saying when the quota resets.
- The quota and its window are configurable.
- Quotas are per user.
- A metric counts the messages rejected by the limit.

## Progress / next step
Branch `feat/llm-usage-limit` from `main` (`f3f4c5e`).
P1 written (not committed, not checked off): `LlmUsageRepository` port, `LlmUsageQuota` (`@Component`, limit and zone via `@Value`, limit < 1 rejected), check in `replyTo` right after the empty-text check (reply `OVER_QUOTA`), `conversation.llm-quota.daily-limit: 50` and `time-zone` in `application.yaml`. Tests: `LlmUsageQuotaTest` (4, in-memory fake), `RegisterExpenseFromTextTest` (18, new over-quota case; quota stubbed `lenient` to allow in `@BeforeEach`). Full suite: 423 run, 19 errors, 1 skipped: all in the 4 `@SpringBootTest` classes (`ExpenseBotApplicationTests`, `ExpenseHistoryFlowTest`, `LlmMetricsFlowTest`, `TelegramReplyFlowTest`), cause `No qualifying bean of type LlmUsageRepository` (no adapter until P2). Unit and architecture tests pass.
P2 written (not committed): `V8__create_llm_usage_table.sql` (PK `(user_id, period_start)`, FK to `user_profile`, audit columns), `LlmUsagePersistenceAdapter` (`JdbcClient`, one `INSERT ... ON CONFLICT DO UPDATE ... RETURNING count`). `LlmUsagePersistenceAdapterTest` (4, PostgreSQL 17 Testcontainers): counts 1..n, new day starts at 1, per user, 20 concurrent increments get 1..20 with no repeats (test non-transactional so threads see the committed user). Mutation check: a racy read-add-write adapter makes the concurrency test fail; restored. Full suite: 427 run, 0 failures, 0 errors, 1 skipped (opt-in `OpenAiConnectionTest`).
P1+P2 committed together as `580f6d0` (P1 alone would leave the suite red).
P3 written (not committed): counter `expensebot.llm.quota.rejected` (Prometheus `expensebot_llm_quota_rejected_total`) registered in `LlmUsageQuota` with an injected `MeterRegistry`, no user tag (cardinality), incremented only on rejection. Tests: `LlmUsageQuotaTest.countsOnlyTheRejectedMessages` (`SimpleMeterRegistry`), `LlmMetricsFlowTest.theQuotaRejectionCounterIsExposedFromStartup` (name in the real scrape, 0.0 at startup). Docs: `docs/observability.md` "LLM quota" section, one README line. Full suite: 429 run, 0 failures, 1 skipped.
P3 committed (see git log).
Next: PR closing #49.
