# expense-bot

An expense tracker you talk to. You write to a Telegram bot in plain Spanish ("gasté 6 lucas en comida para el gato") and an LLM turns the message into an expense: amount, description and category. A web panel shows the history and lets you edit it.

Built with **Java 21, Spring Boot and Spring AI**, on PostgreSQL and Keycloak. The web panel lives in a separate repository.

<!-- Demo: drag the demo video into this file in the GitHub editor; GitHub uploads it and renders a player here. -->

## What it does today

- **Register an expense from a chat message.** Slang and rough amounts are fine ("6 lucas", "al rededor de 20000"). The category is inferred; when in doubt it falls back to *Other* instead of asking.
- **Ask when the amount is missing or ambiguous.** "compré una torta" gets "¿Cuánto gastaste en una torta?", and the next message completes it.
- **Register several expenses at once.** "nafta 5000, café 1500, diario 800" stores three expenses, all or none, and answers with one summary. A message that states a total ("gasté 50000 en el súper: leche 2000, queso 5000") is one expense for the total.
- **Correct a recent expense from the chat.** "en realidad eran 4500" fixes the last one; "la nafta eran 3500" fixes the one that matches. When the last message stored several expenses, or several match, the bot lists them and asks which one.
- **Web panel.** Sign in with email or Google (Keycloak), see expenses by day with a monthly summary, and link Telegram in one tap. The API can also edit an expense's amount, description or category (`PATCH /api/expenses/{id}`); the panel does not use it yet.
- **Spending totals API.** For any period (the current month by default): totals per category (`GET /api/expenses/totals/by-category`) and totals per day or per month (`GET /api/expenses/totals/over-time?granularity=day|month`), with the days or months without spending as zero. The sums run in the database. They will feed the panel's analysis screen.

**Next:** deploy (#50), voice notes (#17), receipt photos (#16), asking the bot about your spending (#40), monthly limits per category (#20), WhatsApp (#27).

## Design decisions

**The model reads, the domain decides.** The LLM never writes to the database. Spring AI's structured output (`.entity(...)`) maps each answer to a typed record, and the result is a sealed type ([`Extraction`](src/main/java/com/expensebot/conversation/application/Extraction.java)): a clear amount, a missing one, an ambiguous one, several purchases, a correction, or nothing readable. Only clear amounts become expenses; for the rest the bot asks or explains. Each message takes two calls: a small intent classifier (new expense or correction), then a reading with a prompt focused on that intent.

**The LLM is measured, not trusted.** The extractor sits behind a port ([`ExpenseExtractor`](src/main/java/com/expensebot/conversation/application/ExpenseExtractor.java)), so it can be run alone against a labeled dataset of 60 messages. The latest recorded run (gpt-6-luna) gets 100% of the amounts and 98.0% of the categories right. A prompt or model change is compared with these numbers before it ships ([history](eval/extraction/HISTORY.md)). At runtime, every LLM call is measured in latency and tokens per use case ([observability](docs/observability.md)).

**A message is processed once.** Telegram retries a webhook delivery that does not get a 2xx answer. Each incoming update is recorded with `INSERT ... ON CONFLICT DO NOTHING` on `(channel, event_id)`, so a retry, even a concurrent one, never creates a second expense ([`ProcessedMessagePersistenceAdapter`](src/main/java/com/expensebot/channels/infrastructure/persistence/ProcessedMessagePersistenceAdapter.java)).

**Channels are adapters.** The domain never sees a Telegram type. A channel turns its messages into a channel-agnostic command and implements a reply port, so WhatsApp is one more adapter. Telegram runs with long polling locally and with a webhook in production, never both.

**A modular monolith with enforced boundaries.** Five modules (`accounts`, `expenses`, `conversation`, `channels`, `budgets`), each hexagonal inside (`domain`, `application`, `infrastructure`). Modules talk only through each other's public API and reference each other by id. [`ArchitectureTest`](src/test/java/com/expensebot/ArchitectureTest.java) (ArchUnit) fails the build when a rule is broken.

```mermaid
flowchart LR
    TG["Telegram"] --> CH["channels<br/>adapters, dedupe"]
    CH --> CONV["conversation<br/>LLM extraction, clarifications, corrections"]
    CONV --> ACC["accounts<br/>profiles, channel links"]
    CONV --> EXP["expenses<br/>expenses, categories"]
    WEB["web panel"] --> ACC
    WEB --> EXP
```

More diagrams: [modules](docs/diagrams/03-modules.md), [data model](docs/diagrams/01-entity-relationship.md), [infrastructure](docs/diagrams/02-infrastructure.md).

## Stack

Java 21 · Spring Boot 4 · Spring AI 2 (OpenAI) · PostgreSQL + Flyway · Spring Security (OAuth2 resource server) + Keycloak · Micrometer, Prometheus and OpenTelemetry · Testcontainers · ArchUnit

## Running locally

### Requirements

- JDK 21
- Docker and Docker Compose

### Local setup

1. Copy the example environment file and fill in the values:

   ```bash
   cp .env.example .env
   ```

2. Start the local dependencies (Postgres, Keycloak, Grafana LGTM):

   ```bash
   docker compose up -d
   ```

3. Run the application:

   ```bash
   ./mvnw spring-boot:run
   ```

4. Check that it is up: `http://localhost:8080/actuator/health` should return `UP`.

Flyway runs the migrations in `src/main/resources/db/migration` on startup.

## Environment variables

Secrets are never committed. `.env` is ignored by git.

| Variable | Used by | Default | Description |
|---|---|---|---|
| `DB_HOST` | app | `localhost` | Postgres host |
| `DB_PORT` | app | `5432` | Postgres port |
| `DB_NAME` | app, compose | `expense-app` | Database name |
| `DB_USERNAME` | app, compose | `mateo-local` | Database user |
| `DB_PASSWORD` | app, compose | `secret` | Database password |
| `OPENAI_API_KEY` | app | none (required) | OpenAI API key for Spring AI |
| `OPENAI_MODEL` | app | `gpt-6-luna` | OpenAI model used by every LLM call |
| `OPENAI_REASONING_EFFORT` | app | `none` | How much the model thinks before it answers. Any other value (e.g. `low`) also requires removing `temperature` from `application.yaml` |
| `OTLP_ENDPOINT` | app | `http://localhost:4318/v1/traces` | OpenTelemetry traces endpoint |
| `TELEGRAM_MODE` | app | `webhook` | `polling` (dev) or `webhook` (prod), see [Telegram](#telegram) |
| `TELEGRAM_BOT_TOKEN` | app | none | Bot token from BotFather. Required in both modes (polling reads updates with it, webhook registration calls the Bot API with it) |
| `TELEGRAM_WEBHOOK_URL` | app | none | Public HTTPS base URL of the app (webhook mode only) |
| `TELEGRAM_WEBHOOK_SECRET` | app | none | Shared secret Telegram sends in a header with every webhook call. 1-256 characters: letters, digits, `_` and `-` |
| `AUTH_ISSUER_URI` | app | `http://localhost:8081/realms/expense-bot` | Identity provider whose tokens the API accepts (`iss` claim). Supabase: `https://<project-ref>.supabase.co/auth/v1` |
| `AUTH_AUDIENCE` | app | `expense-bot-api` | Audience the API requires in tokens (`aud` claim). Supabase: `authenticated` |
| `AUTH_JWS_ALGORITHM` | app | `RS256` | Signing algorithm accepted in tokens. Supabase with asymmetric (ECC P-256) keys: `ES256` |
| `CORS_ALLOWED_ORIGINS` | app | `http://localhost:5173` | Comma-separated origins (scheme + host + port) of the web panel allowed to call the API from the browser |
| `API_DOCS_ENABLED` | app | `false` | `true` serves the API docs (`/v3/api-docs`) and Swagger UI (`/swagger-ui.html`) without a token; local development only |
| `KEYCLOAK_ADMIN` | compose | `admin` | Keycloak admin user (local only) |
| `KEYCLOAK_ADMIN_PASSWORD` | compose | `admin` | Keycloak admin password (local only) |
| `GOOGLE_CLIENT_ID` | compose | none (required) | Google OAuth client ID used by Keycloak |
| `GOOGLE_CLIENT_SECRET` | compose | none (required) | Google OAuth client secret used by Keycloak |
| `KEYCLOAK_PROVIDERS_DIR` | compose | `./keycloak/providers` (empty) | Folder with the login theme JAR, mounted into `/opt/keycloak/providers` |

## Telegram

Create a bot with `@BotFather` in Telegram and put the token it gives you in `TELEGRAM_BOT_TOKEN`. Telegram delivers messages in one of two ways, and a bot can use only one at a time. The app picks it from `TELEGRAM_MODE` and switches automatically, with no manual calls to the Bot API:

| Mode | Use | On startup |
|---|---|---|
| `polling` | Local development, no public URL needed | Removes any registered webhook (`deleteWebhook`), then asks Telegram for updates in a loop (`getUpdates`, long polling) |
| `webhook` (default) | Production | Registers `TELEGRAM_WEBHOOK_URL` + `/api/telegram/webhook` with Telegram (`setWebhook`). Telegram then calls that endpoint, which only accepts requests carrying `TELEGRAM_WEBHOOK_SECRET` |

In webhook mode, if `TELEGRAM_WEBHOOK_URL` or `TELEGRAM_WEBHOOK_SECRET` is missing, the app starts but logs a warning and registers nothing; with no secret the endpoint rejects every call. Run a single instance in polling mode: Telegram allows only one consumer per bot.

To link a Telegram account, request a code from the web panel and open the bot with its deep link (`https://t.me/<bot>?start=<code>`) or send the code in the chat. Once linked, the bot reads each message as an expense.

## Keycloak

Keycloak runs at `http://localhost:8081`. On startup it imports the `expense-bot` realm from `keycloak/expense-bot-realm.json` if the realm does not exist yet. The realm contains:

- A public client `expense-bot-web` (Authorization Code + PKCE) for the SPA, with `http://localhost:5173` as redirect URI and web origin.
- A client scope `expense-bot-api` that adds `expense-bot-api` to the `aud` claim of access tokens. It is a default scope of `expense-bot-web` and `expense-bot-cli`.
- A public client `expense-bot-cli` with the password grant, to get tokens with `curl` during local development. **Local only:** never create it in a production realm. The password grant hands the user's password to the client and OAuth 2.1 removes it.
- Google as an identity provider, configured through `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`.
- Spanish as the only locale, so Keycloak's own messages (errors, emails) match the app.
- Refresh token rotation: each refresh token works once (`revokeRefreshToken`).
- "Remember me" on the login page: 7 days idle / 30 days max instead of 30 minutes / 10 hours.
- Self-registration with email and password. The email is the username and must be verified before the first login.
- Password reset from the login page.
- Email links are valid for 30 minutes.
- Google accounts are trusted: their email is not verified again.

### Account changes and logout

The web panel never handles passwords or profile forms. It sends the user to Keycloak with an [application-initiated action](https://www.keycloak.org/docs/latest/server_admin/#con-aia_server_administration_guide) (`kc_action=UPDATE_PROFILE` or `UPDATE_PASSWORD`), and Keycloak returns them to the panel. The email is the username and cannot be changed.

Logging out calls Keycloak's end-session endpoint and returns to the panel. It ends the Keycloak session, so its refresh token is rejected (`invalid_grant`, "Session not active"). Access tokens already issued stay valid until they expire (5 minutes), because the API validates them without asking Keycloak.

### Production image

`Dockerfile` builds the application image; it starts with the `prod` profile (`application-prod.yaml`): it listens on
`PORT`, serves only `/actuator/health` from Actuator and stops at startup if one of `DB_HOST`, `DB_NAME`,
`DB_USERNAME`, `DB_PASSWORD`, `AUTH_ISSUER_URI`, `AUTH_AUDIENCE`, `AUTH_JWS_ALGORITHM` or `CORS_ALLOWED_ORIGINS`
is missing. `OPENAI_API_KEY` is needed as well.

```bash
docker build -t expense-bot .
```

If the build cannot resolve host names inside the container, add `--network host`.

### Email

Keycloak sends the verification and password reset emails, the application sends none. Locally they go to [Mailpit](https://mailpit.axllent.org), which delivers nothing: read them at `http://localhost:8025`.

To use a real SMTP provider, set these variables before the realm is imported:

| Variable | Local default |
|---|---|
| `SMTP_HOST` | `mailpit` |
| `SMTP_PORT` | `1025` |
| `SMTP_FROM` | `no-reply@expense-bot.local` |
| `SMTP_FROM_NAME` | `resiAI` |
| `SMTP_AUTH` | `false` |
| `SMTP_USER` | empty |
| `SMTP_PASSWORD` | empty |
| `SMTP_STARTTLS` | `false` |
| `SMTP_SSL` | `false` |

An existing realm is not re-imported. Apply the changes once in the admin console: *Realm settings* → *Login* (turn on *Verify email* and *Forgot password*), *Realm settings* → *Email* (the values above), *Identity providers* → *google* → *Trust Email*, *Realm settings* → *Tokens* → *User-initiated action lifespan* (30 minutes) and *Clients* → *expense-bot-web* → *Home URL* (`/`, where the "back to the app" button of Keycloak's pages leads). Existing users with an unverified email are asked to verify it on their next login.

To get the Google credentials, create an OAuth client (type *Web application*) in Google Cloud Console with this authorized redirect URI:

```
http://localhost:8081/realms/expense-bot/broker/google/endpoint
```

The API accepts a token only if it was issued by `http://localhost:8081/realms/expense-bot` and its `aud` claim contains `expense-bot-api`. Tokens minted for other clients of the realm (for example `admin-cli`) answer 401.

### Login theme

The login, registration and password screens and the emails are a [Keycloakify](https://docs.keycloakify.dev) theme named `expense-bot`, built in the `expense-bot-frontend` repository (`apps/keycloak-theme`). The realm selects it with `loginTheme`. To load it locally, build the JAR there and point `KEYCLOAK_PROVIDERS_DIR` at its output folder:

```bash
pnpm build:theme   # in expense-bot-frontend
```

```bash
KEYCLOAK_PROVIDERS_DIR=../expense-bot-front/apps/keycloak-theme/dist_keycloak
```

Restart Keycloak after each build (`docker compose up -d --force-recreate keycloak`): it loads providers on startup. Without the JAR, Keycloak logs `Failed to find LOGIN theme expense-bot` and uses its built-in theme. An existing realm is not re-imported, so set it once in the admin console (*Realm settings* → *Themes* → *Login theme* and *Email theme*). In production the JAR is copied into a custom Keycloak image instead (see #50).

### Getting a token for local testing

The realm starts with no users. Register one from the login page of the web panel, or create one in the admin console (`http://localhost:8081/admin`, realm `expense-bot` → *Users* → *Create user*, with an email and *Email verified* on), then set a non-temporary password in its *Credentials* tab. Users who sign in with Google have no password and cannot use this flow.

```bash
TOKEN=$(curl -s http://localhost:8081/realms/expense-bot/protocol/openid-connect/token \
  -d grant_type=password -d client_id=expense-bot-cli \
  -d username=<user> -d password=<password> \
  | sed -E 's/.*"access_token":"([^"]+)".*/\1/')

curl -H "Authorization: Bearer $TOKEN" http://localhost:8080/api/categories
```

To try the endpoints from the browser instead, start the app with `API_DOCS_ENABLED=true` and open `http://localhost:8080/swagger-ui.html`. The page itself needs no token; click *Authorize*, paste the value of `$TOKEN` and every request sent from the page carries it.

To re-import the realm, remove the Keycloak volume. This deletes its users: the ones registered again get a new id (`sub`), so profiles, Telegram links and expenses in Postgres stay with the old id, and a Telegram account linked to it cannot be linked again. To start clean, stop the app and remove the Postgres volume too (this deletes all local data):

```bash
docker compose rm -sf keycloak postgres
docker volume rm expense-bot_keycloak-data expense-bot_postgres-data
docker compose up -d keycloak postgres
```

## Observability

Metrics are exposed at `http://localhost:8080/actuator/prometheus` without a token (public in dev; restrict access at deploy time). Traces go over OTLP to Grafana LGTM.

Every LLM call is measured in latency (`gen_ai_client_operation_seconds`) and tokens (`gen_ai_client_token_usage_total`), tagged with `expensebot_use_case`: `classify-intent`, `read-expense`, `read-correction` or `pick-candidate`. Messages rejected by the per-user daily LLM quota are counted in `expensebot_llm_quota_rejected_total`. All tags, how a new call declares its use case and PromQL examples: [docs/observability.md](docs/observability.md).

## Tests

```bash
./mvnw test
```

`ArchitectureTest` enforces the hexagonal module rules.

## Extraction eval

The LLM extractor is measured against a labeled dataset, so a prompt or model change can be compared with the numbers before it. Run it before and after any change to `SpringAiExpenseExtractor`.

- `eval/extraction/dataset.jsonl`: the labeled messages (expected amount, description and category, or a list of items for several purchases, plus tags such as `slang` or `brand`). One JSON object per line.
- `eval/extraction/HISTORY.md`: one row per recorded run. Compare rows only when the dataset version is the same.
- `eval/extraction/runs/<date>_<time>_<model>_<extractor>/`: `report.md` (summary, per tag, failed cases) and `report.json` of each recorded run.

It makes two real OpenAI calls per case (the intent, then the reading) (it costs tokens) and needs `OPENAI_API_KEY`, but no Docker:

```bash
set -a && . ./.env && set +a
RUN_LLM_TESTS=true ./mvnw test -Dtest=ExtractionEval
```

The report is written to `target/eval/`. To keep a run in the history (a baseline, or the run that goes with a prompt change), add `EVAL_RECORD=true` and say why in `EVAL_NOTE`:

```bash
RUN_LLM_TESTS=true EVAL_RECORD=true EVAL_NOTE="Shorter category rules" ./mvnw test -Dtest=ExtractionEval
```

With temperature 0 the model is almost, not fully, deterministic: two identical runs can differ by a case or two.

To measure another model, set it for that run only:

```bash
OPENAI_MODEL=<model> RUN_LLM_TESTS=true ./mvnw test -Dtest=ExtractionEval
```

The picker that reads the answer to "which expense?" (when a correction names several, or follows a message that stored several) has a smaller eval: 20 replies (number, position, name, amount, unclear, something else), one call each, printed as a table with no history:

```bash
RUN_LLM_TESTS=true ./mvnw test -Dtest=CandidatePickerEval
```
