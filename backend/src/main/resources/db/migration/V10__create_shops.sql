-- One shop for each account, in every state. It is never deleted: products, orders and decisions will refer to it.
CREATE TABLE shop (
    id uuid NOT NULL DEFAULT uuidv7() CONSTRAINT shop_pkey PRIMARY KEY,
    -- The last protection when one account applies several times at once.
    owner_user_id uuid NOT NULL CONSTRAINT shop_owner_user_id_key UNIQUE
        CONSTRAINT shop_owner_user_id_fkey REFERENCES user_account,
    -- Made by the server from the first name. Never changes afterwards, so a link keeps working.
    slug text NOT NULL CONSTRAINT shop_slug_key UNIQUE
        CONSTRAINT shop_slug_form CHECK (char_length(slug) <= 60 AND slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    name text NOT NULL CONSTRAINT shop_name_length CHECK (char_length(name) BETWEEN 3 AND 60),
    description text NOT NULL CONSTRAINT shop_description_length CHECK (char_length(description) <= 1000),
    status text NOT NULL DEFAULT 'PENDING'
        CONSTRAINT shop_status_known CHECK (status IN ('PENDING', 'ACTIVE', 'REJECTED', 'SUSPENDED')),
    -- A copy of the last reason in shop_history, for the page of the owner.
    decision_reason text CONSTRAINT shop_decision_reason_length CHECK (char_length(decision_reason) BETWEEN 10 AND 500),
    -- At most one new name that waits for a decision or was rejected. The public name is always the column name.
    proposed_name text CONSTRAINT shop_proposed_name_length CHECK (char_length(proposed_name) BETWEEN 3 AND 60),
    name_review text CONSTRAINT shop_name_review_known CHECK (name_review IN ('PENDING', 'REJECTED')),
    name_review_reason text
        CONSTRAINT shop_name_review_reason_length CHECK (char_length(name_review_reason) BETWEEN 10 AND 500),
    -- Counts what an admin has to look at: each application and each proposed name.
    review_revision int NOT NULL DEFAULT 1 CONSTRAINT shop_review_revision_positive CHECK (review_revision >= 1),
    version bigint NOT NULL DEFAULT 0 CONSTRAINT shop_version_not_negative CHECK (version >= 0),
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    -- An active shop has one only after it was reinstated.
    CONSTRAINT shop_decision_reason_fits CHECK (
        CASE status WHEN 'PENDING' THEN decision_reason IS NULL WHEN 'ACTIVE' THEN true ELSE decision_reason IS NOT NULL END),
    CONSTRAINT shop_name_review_complete CHECK ((proposed_name IS NULL) = (name_review IS NULL)),
    CONSTRAINT shop_name_review_reason_fits CHECK (
        (name_review_reason IS NOT NULL) = (name_review IS NOT DISTINCT FROM 'REJECTED'))
);

-- The queue of an admin: one state, oldest first.
CREATE INDEX shop_status_idx ON shop (status, created_at);
CREATE INDEX shop_name_review_idx ON shop (created_at) WHERE name_review = 'PENDING';

-- What happened to a shop, with the reasons. The only place that keeps them, because audit_log never holds free text.
CREATE TABLE shop_history (
    id uuid NOT NULL DEFAULT uuidv7() CONSTRAINT shop_history_pkey PRIMARY KEY,
    shop_id uuid NOT NULL CONSTRAINT shop_history_shop_id_fkey REFERENCES shop,
    action text NOT NULL CONSTRAINT shop_history_action_known CHECK (action IN (
        'APPLIED', 'APPROVED', 'REJECTED', 'SUSPENDED', 'REINSTATED',
        'NAME_PROPOSED', 'NAME_WITHDRAWN', 'NAME_APPROVED', 'NAME_REJECTED', 'DESCRIPTION_CHANGED')),
    -- Empty only for the first application.
    from_status text,
    to_status text NOT NULL,
    review_revision int NOT NULL CONSTRAINT shop_history_review_revision_positive CHECK (review_revision >= 1),
    -- The name that the action is about.
    name text CONSTRAINT shop_history_name_length CHECK (char_length(name) BETWEEN 3 AND 60),
    reason text CONSTRAINT shop_history_reason_length CHECK (char_length(reason) BETWEEN 10 AND 500),
    actor_id uuid NOT NULL CONSTRAINT shop_history_actor_id_fkey REFERENCES user_account,
    created_at timestamptz NOT NULL DEFAULT now(),
    -- The transitions of docs/M3_PLAN.md, section 4. A name or a description changes only while the shop is active.
    CONSTRAINT shop_history_transition CHECK (coalesce(CASE action
        WHEN 'APPLIED' THEN (from_status IS NULL OR from_status = 'REJECTED') AND to_status = 'PENDING'
        WHEN 'APPROVED' THEN from_status = 'PENDING' AND to_status = 'ACTIVE'
        WHEN 'REJECTED' THEN from_status = 'PENDING' AND to_status = 'REJECTED'
        WHEN 'SUSPENDED' THEN from_status = 'ACTIVE' AND to_status = 'SUSPENDED'
        WHEN 'REINSTATED' THEN from_status = 'SUSPENDED' AND to_status = 'ACTIVE'
        ELSE from_status = 'ACTIVE' AND to_status = 'ACTIVE' END, false)),
    CONSTRAINT shop_history_reason_fits CHECK (
        (reason IS NOT NULL) = (action IN ('REJECTED', 'SUSPENDED', 'REINSTATED', 'NAME_REJECTED'))),
    CONSTRAINT shop_history_name_fits CHECK (name IS NOT NULL OR action NOT IN ('APPLIED', 'NAME_PROPOSED', 'NAME_APPROVED', 'NAME_REJECTED'))
);

CREATE INDEX shop_history_shop_id_idx ON shop_history (shop_id, created_at);

-- Names for the decisions of M3-03 and M3-04. An application is no decision: it is only in shop_history.
ALTER TABLE audit_log
    DROP CONSTRAINT audit_log_action_known,
    ADD CONSTRAINT audit_log_action_known CHECK (action IN (
        'PASSWORD_CHANGED', 'PASSWORD_RESET', 'ROLE_GRANTED',
        'SHOP_APPROVED', 'SHOP_REJECTED', 'SHOP_SUSPENDED', 'SHOP_REINSTATED', 'SHOP_NAME_APPROVED', 'SHOP_NAME_REJECTED')),
    DROP CONSTRAINT audit_log_target_type_known,
    ADD CONSTRAINT audit_log_target_type_known CHECK (target_type IN ('ACCOUNT', 'SHOP'));

-- Reading is granted by default (V1). A new shop is always PENDING, with revision 1: the application has no right to insert
-- anything else. It never changes the ID, the owner, the slug or the time of the creation.
GRANT INSERT (owner_user_id, slug, name, description),
    UPDATE (name, description, status, decision_reason, proposed_name, name_review, name_review_reason, review_revision, version, updated_at)
    ON shop TO cun_app;
-- Append-only for the application.
GRANT INSERT (shop_id, action, from_status, to_status, review_revision, name, reason, actor_id) ON shop_history TO cun_app;
