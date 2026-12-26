# Feature: deploy (issue #50)

Objective: run the app publicly at no fixed monthly cost (domain only), with no server to maintain.
Status: planning. Branch per task, from a fresh `main`. Runner: `./mvnw test` with JDK 21. Delivery: one small PR per task.

## Specs

- S1 Hosting: Vercel (web panel) → Cloud Run (Spring) → Supabase (PostgreSQL + Auth); Grafana Cloud (metrics, traces); SMTP provider with a free tier (Resend or Brevo); OpenAI is the only usage-priced service. Region: São Paulo for both Cloud Run (`southamerica-east1`) and Supabase (`sa-east-1`).
- S2 Acceptance criteria of #50: a merge to `main` builds an image and deploys it through CI; HTTPS; Telegram webhook registered; Flyway applied on start; CORS allows the panel; `/actuator/prometheus` not reachable from the internet; metrics and traces reach the backend; README explains deploy and variables.
- S3 Auth: Supabase Auth replaces Keycloak. Keeps what users have today: email + password sign-up with email verification, password reset, Google login, edit name, change password, logout.
- S4 Cold start: deploy on the standard JVM first and measure; then startup CPU boost and class data sharing; native image only if still needed, with before/after numbers.
- S5 Abuse and cost: max 1 instance, budget alert, OpenAI spend limit, HTTP rate limiting, sign-up protection.
- S6 Legal (#64): `/privacidad`, `/terminos`, recorded acceptance for email and Google sign-ups; processors named (OpenAI, Supabase, Google Cloud, Grafana).

## Tasks

| ID | Task | Specs | Who | Status |
|----|------|-------|-----|--------|
| T0 | Record the decision: update #50, #64, #60; open the auth migration issue | S1, S3 | assistant | done (#76 created, #60 moved to v2) |
| T1 | Accounts: domain, Supabase, Google Cloud, Vercel, Grafana Cloud, SMTP provider, OpenAI spend limit | S1, S5 | user | pending |
| T2 | Backend accepts Supabase tokens: `AUTH_ISSUER_URI`, `AUTH_AUDIENCE`, `AUTH_JWS_ALGORITHM`, defaults still local Keycloak; tests (inline) | S3 | assistant | done (RED: ES256 token 401; GREEN: 553 tests, 1 skipped) |
| T3 | Production profile and `Dockerfile` (`PORT`, actuator exposes only health, required settings, pool size) (inline) | S2 | assistant | done (RED: metrics served, missing settings accepted; GREEN: 559 tests, 1 skipped; container checked) |
| T4 | Supabase database: session pooler, Data API disabled, Flyway on start | S1, S2, S5 | assistant + user | done: Flyway baseline 0 in prod (RED: non-empty schema error; GREEN: 560 tests, 1 skipped); verified against Supabase (10 migrations, health UP) |
| T5 | First manual deploy to Cloud Run: secrets in Secret Manager, max instances, webhook, measure cold start | S2, S4, S5 | assistant + user | in progress: deployed, webhook and cold start pending |
| T6 | CD from GitHub Actions on merge to `main` (no long-lived keys: Workload Identity Federation) | S2 | assistant + user | pending |
| T7 | Frontend: sign-up, login, reset and Google with Supabase; SMTP and email templates; deploy on Vercel | S3 | assistant | pending |
| T8 | Frontend: rebuild the Ajustes actions (name, password, logout) | S3 | assistant | pending |
| T9 | Remove Keycloak: compose, realm, theme, README, CLAUDE.md (after T7 and T8) | S3 | assistant | pending |
| T10 | Metrics and traces to Grafana Cloud over OTLP (push; nothing scrapes Cloud Run) | S2 | assistant + user | pending |
| T11 | Privacy and terms pages and acceptance (#64) | S6 | assistant | pending |
| T12 | Rate limiting and sign-up protection; public opening checklist | S5 | assistant | pending |
| T13 | Cold start optimization, if the T5 numbers call for it | S4 | assistant | pending |

Order: T0 → T1 → T2…T13. Do not open registration before T11 and T12.

## Open points

- Local development: a second free Supabase project (proposed) or the Supabase CLI in Docker. Decide in T2.
- API domain: the `run.app` URL (proposed for the start). Cloud Run domain mapping is in preview; the production-grade option is a load balancer, whose cost is not checked.
- BFF (#60): depends on a confidential client; Supabase's OAuth 2.1 server is in beta and needs our own consent screen. #60 moved to v2. Consequence: `supabase-js` keeps tokens in browser storage by default, more exposed to XSS than today's in-memory tokens.
- Supabase free projects pause after one week without activity.
- Telegram processes the message inside the webhook request; check the latency of cold start plus model call in T5.

## Unverified

Free tier limits and prices; OTLP metrics export from the current dependencies; Spring configuration for Supabase's signing algorithm.

## Log

- L1 (2026-12-25, user): "vamos con entonces con esos pasos, por donde comenzamos entonces? porque estamos en fase de planificacion del deploy aun, dejemos todo en limpio, adicionalmente tenemos otras issues que se desprenden de esto"
- L2 (2026-12-25, user): "mi idea es no gastar dinero en servicios mas que para el domino [...] vamos con supabase auth"
- L3 (2026-12-25, user): "no tengo intenciones de mantener el servidor, quiero tener facilidad para deployar"
- L4 (2026-12-25): discarded: single VM (Hetzner: cost; Oracle: server upkeep), Railway and Render (cost or too little memory on free), Quarkus (rewrite; Spring Boot builds native images).
- L5 (2026-12-25, user): "actualiza las issues en GitHub y mueve el BFF a v2". Done: #50, #64, #60 edited; #76 created and added to the board.
- L6 (2026-12-25, user): "Sí, São Paulo". Closer to Argentina; API and database stay together. Cloud Run domain mapping is not offered there, so the API starts on its `run.app` URL.
- L7 (2026-12-25, user): "Sí, implementa T2". The provider is configuration so the local panel keeps working on Keycloak until T7. Created Supabase project (named dev) is production; a second project for development comes with T7.
- L8 (2026-12-26, user): "Sí, implementa T3". Local measurement, 1 CPU and 1 GB: started in 20 s, 325 MiB, 482 MB image. Cold start matters for T5 and T13.
- L9 (2026-12-26): first start against Supabase took 32 s from the laptop, including creating the schema; health UP.
- L10 (2026-12-26): first Cloud Run revision `expense-bot-00001-kmk`, image `app:63eb85e`, project `expense-bot-518918`, URL https://expense-bot-310613031499.southamerica-east1.run.app, runtime service account `expense-bot-run`, secrets in Secret Manager.
- L11 (2026-12-26, user): "Sí, apruebo" the webhook fix. The registration moves from `ApplicationRunner` to `SmartInitializingSingleton`; suite 561 tests, 1 skipped. The cause (CPU throttled after startup) stays unconfirmed until the next deploy logs `Telegram webhook registered`.
- L12 (2026-12-26): deployed `app:795e1dc` as revision `expense-bot-00003-s7x`; health UP. The log shows `Telegram webhook registered` before `Started ExpenseBotApplication`. The old code had succeeded once when a request woke the instance and failed when none was in flight, which supports the CPU throttling cause. Application startup seen on Cloud Run: 10.7 to 14.1 s (cold start response time still to measure).
