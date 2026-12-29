-- Where a customer wants parcels. At most 20 for each account: the application counts under the lock of the account.
CREATE TABLE address (
    id uuid NOT NULL DEFAULT uuidv7() CONSTRAINT address_pkey PRIMARY KEY,
    user_id uuid NOT NULL CONSTRAINT address_user_id_fkey REFERENCES user_account,
    recipient text NOT NULL CONSTRAINT address_recipient_length CHECK (char_length(recipient) BETWEEN 1 AND 100),
    -- Stored only in its normal form: a mobile number with 10 digits or a fixed line with 11.
    phone text NOT NULL CONSTRAINT address_phone_normalized CHECK (phone ~ '^0([35789][0-9]{8}|2[0-9]{9})$'),
    -- Two levels since July 2025. Texts, because the units keep changing.
    province text NOT NULL CONSTRAINT address_province_length CHECK (char_length(province) BETWEEN 1 AND 100),
    ward text NOT NULL CONSTRAINT address_ward_length CHECK (char_length(ward) BETWEEN 1 AND 100),
    street text NOT NULL CONSTRAINT address_street_length CHECK (char_length(street) BETWEEN 1 AND 200),
    is_default boolean NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE INDEX address_user_id_idx ON address (user_id);
-- The last protection, if the application ever makes a mistake.
CREATE UNIQUE INDEX address_one_default_per_user_idx ON address (user_id) WHERE is_default;

-- Reading is granted by default (V1). An address never changes its ID, its owner or the time of its creation.
GRANT INSERT (user_id, recipient, phone, province, ward, street, is_default),
    UPDATE (recipient, phone, province, ward, street, is_default, updated_at),
    DELETE ON address TO cun_app;
