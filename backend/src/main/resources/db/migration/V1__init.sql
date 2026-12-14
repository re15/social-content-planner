CREATE TABLE users (
    id               BIGSERIAL PRIMARY KEY,
    email            VARCHAR(255) NOT NULL UNIQUE,
    password_hash    VARCHAR(100) NOT NULL,
    display_name     VARCHAR(100) NOT NULL,
    email_reminders  BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Uploaded images and videos. The bytes live in the storage provider under storage_key.
CREATE TABLE media_assets (
    id            BIGSERIAL PRIMARY KEY,
    owner_id      BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    file_name     VARCHAR(255)  NOT NULL,
    content_type  VARCHAR(100)  NOT NULL,
    kind          VARCHAR(10)   NOT NULL CHECK (kind IN ('IMAGE', 'VIDEO')),
    size_bytes    BIGINT        NOT NULL,
    width         INT,
    height        INT,
    storage_key   VARCHAR(300)  NOT NULL UNIQUE,
    alt_text      VARCHAR(1000),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_media_owner ON media_assets (owner_id, created_at DESC);

CREATE TABLE posts (
    id              BIGSERIAL PRIMARY KEY,
    owner_id        BIGINT        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    title           VARCHAR(200)  NOT NULL,
    caption         TEXT          NOT NULL DEFAULT '',
    hashtags        VARCHAR(1000) NOT NULL DEFAULT '',
    platform        VARCHAR(12)   NOT NULL CHECK (platform IN ('BLUESKY', 'INSTAGRAM', 'LINKEDIN', 'TIKTOK', 'YOUTUBE', 'OTHER')),
    category        VARCHAR(60),
    status          VARCHAR(12)   NOT NULL CHECK (status IN ('IDEA', 'DRAFT', 'SCHEDULED', 'PUBLISHING', 'PUBLISHED', 'FAILED')),
    scheduled_at    TIMESTAMPTZ,
    published_at    TIMESTAMPTZ,
    -- Bluesky: at:// URI and CID of the created record; other platforms: link pasted by the user.
    external_uri    VARCHAR(500),
    external_cid    VARCHAR(200),
    external_url    VARCHAR(2048),
    publish_error   VARCHAR(500),
    attempts        INT           NOT NULL DEFAULT 0,
    -- For manual platforms: when the "time to post" reminder was sent.
    reminded_at     TIMESTAMPTZ,
    notes           TEXT,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT scheduled_has_time CHECK (status NOT IN ('SCHEDULED', 'PUBLISHING') OR scheduled_at IS NOT NULL)
);
CREATE INDEX ix_posts_owner_schedule ON posts (owner_id, scheduled_at);
CREATE INDEX ix_posts_owner_published ON posts (owner_id, published_at);
CREATE INDEX ix_posts_due ON posts (scheduled_at) WHERE status = 'SCHEDULED';

CREATE TABLE post_media (
    post_id    BIGINT NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    media_id   BIGINT NOT NULL REFERENCES media_assets (id) ON DELETE RESTRICT,
    position   INT    NOT NULL,
    PRIMARY KEY (post_id, media_id)
);
CREATE INDEX ix_post_media_media ON post_media (media_id);

-- Engagement over time: one row per fetch (Bluesky) or manual entry (other platforms).
CREATE TABLE metric_snapshots (
    id           BIGSERIAL PRIMARY KEY,
    post_id      BIGINT       NOT NULL REFERENCES posts (id) ON DELETE CASCADE,
    captured_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    likes        INT          NOT NULL DEFAULT 0 CHECK (likes >= 0),
    reposts      INT          NOT NULL DEFAULT 0 CHECK (reposts >= 0),
    replies      INT          NOT NULL DEFAULT 0 CHECK (replies >= 0),
    quotes       INT          NOT NULL DEFAULT 0 CHECK (quotes >= 0),
    impressions  INT          CHECK (impressions >= 0),
    source       VARCHAR(10)  NOT NULL CHECK (source IN ('BLUESKY', 'MANUAL'))
);
CREATE INDEX ix_metrics_post_time ON metric_snapshots (post_id, captured_at DESC);

-- Bluesky session for publishing. The app password is never stored; only encrypted session tokens.
CREATE TABLE bluesky_accounts (
    user_id            BIGINT        PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    handle             VARCHAR(255)  NOT NULL,
    did                VARCHAR(255)  NOT NULL,
    pds_url            VARCHAR(500)  NOT NULL,
    access_jwt_enc     TEXT          NOT NULL,
    refresh_jwt_enc    TEXT          NOT NULL,
    connected_at       TIMESTAMPTZ   NOT NULL DEFAULT now()
);
