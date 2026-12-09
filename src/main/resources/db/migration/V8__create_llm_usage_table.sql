-- How many messages each user sent to the LLM per day (#49). One row per user and day: a new day is a new row, so the
-- count starts again without any reset logic. Whether a count is over the limit is decided in the application.
-- Rows of past days are kept (a few bytes per active user and day); they can be deleted when they stop being useful.
CREATE TABLE llm_usage (
    user_id      UUID        NOT NULL REFERENCES user_profile (id),
    period_start DATE        NOT NULL,
    count        INTEGER     NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, period_start)
);
