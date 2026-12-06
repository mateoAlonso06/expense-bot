# Feature: telegram-start-link (issue #55)

## Objective
Let the web panel link Telegram in one tap (deep link `https://t.me/<bot>?start=<code>`, which makes Telegram send `/start <code>`) and expose the link status so the panel can show "linked" by itself.

## Problem
- `/start ABCD-EFGH` does not look like a code, so it falls through to "not linked" or, for a linked user, to the LLM.
- A bare `/start` from a linked user reaches the LLM and gets "No pude entender el gasto".
- The panel cannot know whether the code was used.

## Constraints
- The domain never sees channel-specific syntax: the Telegram adapter translates `/start`.
- A `/start` message never reaches the LLM.
- The status reads only the user in the token and exposes nothing about the Telegram account but whether it is linked.
- Small reviewable phases; the user reviews each one before the next starts.
- TDD: not configured (ordinary functional checks). Runner: `./mvnw test` (JDK 21).
- Engram mirror: topic `odd/telegram-start-link/tasks`.

## Design (agreed with the user)
- `IncomingMessage` gets a channel-agnostic flag `conversationStart`. `TelegramUpdateMapper` turns `/start <payload>` into `text = <payload>` (null when absent) with the flag set.
- `HandleIncomingMessageService` keeps trying the code first. After that, a linked user whose message is a conversation start gets the existing `ALREADY_LINKED` reply instead of going to the LLM; an unlinked one gets `NOT_LINKED` as today.
- `GET /api/channel-links` -> `{"telegram": {"linked": true}}`, from the token `sub`. New `GetChannelLinkStatusUseCase` and a repository query by `(user_id, channel)`; no migration (the unique index already covers it).
- Discarded: stripping `/start` in `LinkCodeFormat` (Telegram syntax in `accounts`, and bare `/start` unsolved); a list of all channels in the status (WhatsApp does not exist yet).

## Tasks
- [x] T1 Adapter and conversation: `conversationStart` flag, mapper translates `/start`, routing of a start message + tests.
- [x] T2 Link status: use case, repository query, `GET /api/channel-links` controller + tests (incl. persistence on PostgreSQL); docs.

## Acceptance criteria (from #55)
- `/start <code>` is handled exactly like a plain code and never reaches the LLM.
- `/start` without a code: unlinked user gets the linking instructions; a linked user does not get an error.
- Authenticated user asking for the status learns only whether Telegram is linked; not linked when it is not.
- The status only reads the user in the token.

## Progress
- Branch `feat/telegram-start-link` from `main`.
- T1 done and committed: full `./mvnw test` 408 run, 0 failures, 1 skipped (OpenAiConnectionTest). Also matches `/start@bot`; a caption starting with `/start` stays a caption; `/started` is not a start. Flow test covers deep link -> linked -> bare `/start` without calling the extractor.
- T2 done and committed: `GetChannelLinkStatusUseCase` + `ChannelIdentityRepository.isLinked` (`SELECT EXISTS`, served by `UNIQUE (user_id, channel)`) + `GET /api/channel-links`. Full `./mvnw test` 418 run, 0 failures, 1 skipped. Controller test compares the JSON strictly, so any extra field fails it. Docs: `docs/diagrams/03-modules.md`.

- Merged in PR #56 (2026-12-04); #55 closed. The frontend side (expense-bot-frontend#6) merged in its PR #7, with no fallback bot username: the link screen refuses to build a t.me link without `NEXT_PUBLIC_TELEGRAM_BOT`.
- Follow-up outside this feature: the Settings screen does not exist yet; it will show the same status through `GET /api/channel-links`.

## Status
Done.
