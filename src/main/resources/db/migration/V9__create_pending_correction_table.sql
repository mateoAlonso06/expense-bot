-- A chat correction that named several recent expenses, waiting for the user to say which one (#61). At most one per
-- conversation, so the key is (user_id, channel); a new one replaces the row.
-- amount, description and category_id are the new values (null = unchanged; at least one is set).
-- candidate_ids are the listed expenses in the order shown (option 1 first); no foreign key per element (PostgreSQL
-- has none for arrays), so an expense deleted meanwhile is reported when the correction is applied.
-- options is the numbered list exactly as the user saw it: the reply is read against it.
CREATE TABLE pending_correction (
    user_id       UUID           NOT NULL REFERENCES user_profile (id),
    channel       VARCHAR(20)    NOT NULL,
    amount        NUMERIC(19, 2),
    description   TEXT,
    category_id   UUID REFERENCES category (id),
    candidate_ids UUID[]         NOT NULL,
    options       TEXT           NOT NULL,
    expires_at    TIMESTAMPTZ    NOT NULL,
    created_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ    NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, channel)
);
