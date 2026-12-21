# Observability

Traces are pushed over OTLP to Grafana LGTM (`OTLP_ENDPOINT`). Metrics are exposed for scraping at `/actuator/prometheus`, without a token (public in dev; restrict access at deploy time).

## LLM metrics

Spring AI measures every model call and names the metrics after the [OpenTelemetry GenAI semantic conventions](https://opentelemetry.io/docs/specs/semconv/gen-ai/):

| Metric | Type | What it measures |
|---|---|---|
| `gen_ai_client_operation_seconds` | timer (`_count`, `_sum`, `_max`) | Latency of each model call |
| `gen_ai_client_token_usage_total` | counter | Tokens reported by the provider, split by `gen_ai_token_type`: `input`, `output`, `total` |

Tags on both:

| Tag | Values |
|---|---|
| `expensebot_use_case` | `classify-intent` (expense or correction), `read-expense`, `read-correction`, `pick-candidate` (which expense a correction is for, when it could be several); `unknown` for a call without one |
| `gen_ai_request_model`, `gen_ai_response_model` | e.g. `gpt-6-luna` |
| `gen_ai_system`, `gen_ai_operation_name` | `openai`, `chat` |
| `error` | `none`, or the exception name of a failed call |

Each user message costs two calls: `classify-intent`, then `read-expense` or `read-correction`. While the bot waits for "which expense?", a message first costs `pick-candidate`; only a message about something else goes on to the other two. A new LLM call declares its use case with `.advisors(LlmUseCase.X.inRequest())`; `LlmUseCaseObservationFilter` copies it onto the metrics.

PromQL examples:

```promql
# average latency per use case, last 5 minutes
rate(gen_ai_client_operation_seconds_sum[5m]) / rate(gen_ai_client_operation_seconds_count[5m])

# input tokens per use case, last hour
sum by (expensebot_use_case) (increase(gen_ai_client_token_usage_total{gen_ai_token_type="input"}[1h]))
```

Prompt and completion content is never attached to metrics or traces.

## LLM quota

Each linked user may send `conversation.llm-quota.daily-limit` messages per calendar day (in `conversation.llm-quota.time-zone`) to the LLM. A message over the quota is answered with a fixed text and makes no model call.

| Metric | Type | What it measures |
|---|---|---|
| `expensebot_llm_quota_rejected_total` | counter | Messages not sent to the LLM because the user reached the daily quota |

It has no user tag (one series per user would grow without bound); the log line `LLM quota reached` names the channel and event.

```promql
# messages rejected by the quota, last 24 hours
increase(expensebot_llm_quota_rejected_total[24h])
```

