# Architecture

## Packages

| Package | Responsibility |
|---|---|
| `auth` | Registration, login (JWT), profile |
| `post` | Posts, search, scheduling; `PostText` (caption + hashtags, grapheme counting) and `PlatformRules` (pure validation) |
| `media` | Uploads, file-type detection, `StorageService` (local / Supabase), signed URLs |
| `bluesky` | `BlueskyClient` (XRPC over `RestClient`), `BlueskyService` (connection, encrypted session), `RichText` (facets), `ImagePrep` |
| `publish` | `PublishService` (claim → publish → record) and `PublishJob` (scheduler, reminders, recovery) |
| `metrics` | Snapshots, Bluesky refresh, `MetricsJob` |
| `report` | Weekly/monthly reports and the dashboard overview, in SQL |
| `demo` | Seeds the fictional "Green Corner" account with generated images |
| `common`, `config`, `crypto` | Errors (RFC 7807), security, AES-GCM `TokenCipher` |

## Data model

```mermaid
erDiagram
    users ||--o{ posts : owns
    users ||--o{ media_assets : owns
    users ||--o| bluesky_accounts : connects
    posts ||--o{ post_media : "ordered"
    media_assets ||--o{ post_media : "used in"
    posts ||--o{ metric_snapshots : "measured by"

    posts {
        bigint id
        text title
        text caption
        text hashtags
        varchar platform "BLUESKY / INSTAGRAM / LINKEDIN / TIKTOK / YOUTUBE / OTHER"
        varchar status "IDEA / DRAFT / SCHEDULED / PUBLISHING / PUBLISHED / FAILED"
        timestamptz scheduled_at
        timestamptz published_at
        text external_uri "at:// URI"
        text external_url "web link"
        int attempts
        timestamptz reminded_at
    }
    media_assets {
        bigint id
        varchar kind "IMAGE / VIDEO"
        text storage_key
        text alt_text
        int width
        int height
    }
    metric_snapshots {
        bigint post_id
        timestamptz captured_at
        int likes
        int reposts
        int replies
        int quotes
        int impressions
        varchar source "BLUESKY / MANUAL"
    }
    bluesky_accounts {
        bigint user_id
        text handle
        text did
        text pds_url
        text access_jwt_enc "AES-GCM"
        text refresh_jwt_enc "AES-GCM"
    }
```

`post_media` deletes cascade from the post, but `ON DELETE RESTRICT` on media means a file in use can't disappear from under a post.

## Post lifecycle

```mermaid
stateDiagram-v2
    [*] --> IDEA
    [*] --> DRAFT
    IDEA --> DRAFT
    DRAFT --> SCHEDULED: schedule (rules pass)
    SCHEDULED --> DRAFT: unschedule / edit breaks a rule
    SCHEDULED --> PUBLISHING: due (Bluesky), claimed with SKIP LOCKED
    DRAFT --> PUBLISHING: publish now
    PUBLISHING --> PUBLISHED: createRecord ok
    PUBLISHING --> SCHEDULED: transient error, backoff 2^n min
    PUBLISHING --> FAILED: rejected, 3rd attempt, or interrupted > 10 min
    FAILED --> SCHEDULED: fix and reschedule
    SCHEDULED --> PUBLISHED: mark published (manual platforms)
```

## Publishing sequence (Bluesky)

```mermaid
sequenceDiagram
    participant J as PublishJob
    participant DB as PostgreSQL
    participant P as PublishService
    participant B as Bluesky PDS
    J->>DB: UPDATE … status='PUBLISHING' WHERE id IN (SELECT … FOR UPDATE SKIP LOCKED) RETURNING id
    loop each claimed post (no transaction open)
        P->>DB: load post, media, decrypt session
        P->>P: compose text, build facets (UTF-8 byte offsets)
        P->>B: uploadBlob (resized ≤ 976 KB) × images
        P->>B: createRecord app.bsky.feed.post
        alt ExpiredToken
            P->>B: refreshSession, then retry once
        end
        P->>DB: PUBLISHED + at:// URI + bsky.app URL (or SCHEDULED + backoff / FAILED)
    end
```

## Why these choices

- **App passwords rather than OAuth for Bluesky.** Bluesky's OAuth needs a publicly hosted client-metadata document and DPoP-bound tokens. App passwords are Bluesky's supported way for personal tools to sign in, the user can revoke them at any time, and the app stores only the session tokens, encrypted.
- **Claim first, then call the network.** Holding a row lock or a transaction open during an HTTP call to another service would tie up database connections. The status column is the lock.
- **Snapshots, not counters.** Keeping engagement history (only when the numbers change) lets reports use the latest value while the post page can show how numbers grew.
