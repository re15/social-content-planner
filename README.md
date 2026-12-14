# ▦ Social Content Planner

![CI](https://github.com/re15/social-content-planner/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-17-orange)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-6DB33F)
![React](https://img.shields.io/badge/React-19-61DAFB)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-336791)

A content calendar for creators and small businesses. You plan posts for every platform on one **drag-and-drop calendar**, and each caption is **checked against the target network's limits** before you can schedule it: characters, hashtags, number of images, and video. **Bluesky posts are published automatically** over the AT Protocol, with images, alt text, links, #tags and @mentions. Platforms that don't allow automatic posting for personal apps get a **"time to post" reminder** instead. Engagement is collected from Bluesky (or entered by hand for other platforms), and **weekly and monthly reports** show which platforms, categories and weekdays perform best.

**🔗 Live demo:** _add your deployed URL here_ · log in with **`demo@contentplanner.dev` / `demo1234`** or click *Try the demo account*. The demo is "Green Corner", a fictional plant shop with 10 weeks of history.

![Calendar](docs/screenshots/03-calendar.png)

| Dashboard: pipeline, due posts, last 30 days | Editor with live preview and platform checks |
|---|---|
| ![Dashboard](docs/screenshots/02-dashboard.png) | ![Editor](docs/screenshots/05-editor.png) |
| **Monthly report: by platform, category and weekday** | **Media library with alt text** |
| ![Reports](docs/screenshots/08-reports.png) | ![Media](docs/screenshots/07-media.png) |

---

## Features

- **Ideas → drafts → scheduled → published.** Each post has a title, caption, hashtags, platform, category, media and private notes. You can search, filter by status, platform or category, and duplicate a post to reuse it.
- **Calendar.** A month view with your posts in your own time zone. Drag a post to another day to reschedule it (the time of day is kept), drag a draft from the side panel onto a day to schedule it, or double-click a day to start a new post for it.
- **Platform rules, checked before scheduling.**

  | Platform | Rules checked |
  |---|---|
  | Bluesky | 300 characters (counted as people see them, so 👩‍👩‍👧 is 1), ≤ 4 images, no video, warning for missing alt text |
  | Instagram | 2,200 characters, at least one image or video, ≤ 10 items, ≤ 30 hashtags |
  | LinkedIn | 3,000 characters, ≤ 9 images, no images mixed with video |
  | TikTok / YouTube | exactly one video |

  Errors block scheduling and warnings don't. If an edit breaks a rule, a scheduled post goes back to draft instead of failing later.
- **Live preview and character counter.** The preview shows how the caption and hashtags will be combined, with links and tags highlighted.
- **Automatic Bluesky publishing** at the scheduled time, or immediately with *Publish now*:
  - Images are resized and compressed to fit Bluesky's ~1 MB limit, and sent with their alt text and aspect ratio.
  - Links, hashtags and @mentions become clickable (*rich-text facets*).
- **Other platforms.** At the scheduled time the post shows **Time to post** on the dashboard, and an optional email reminder is sent. You post it yourself, then click **Mark as published** and add the link.
- **Media library.** Upload JPEG, PNG, GIF, WebP, MP4 or MOV files. The app reads their dimensions, lets you add alt text and shows where each file is used. A file can't be deleted while a post uses it.
- **Engagement tracking.**
  - Bluesky likes, reposts, replies and quotes are read from the public API every 2 hours for 30 days after publishing. A new snapshot is stored only when the numbers change, or once a day.
  - For other platforms you type the numbers in.
- **Reports.** Weekly or monthly. Each report has:
  - Totals and engagement per post, compared with the previous period. A period still in progress is compared with the same number of days.
  - Engagement by day.
  - Rankings by platform, category and weekday.
  - Top posts.
  - The share of posts published on time.

## Engineering highlights

| Concern | How it's handled |
|---|---|
| **Real AT Protocol integration** | `createSession` connects the account. The DID document tells the app which server (PDS) to use, so accounts that aren't hosted on bsky.social also work. After that the app calls `uploadBlob` and `createRecord` (`app.bsky.feed.post` with an `app.bsky.embed.images` embed), and reads engagement from the public AppView's `getPosts` in batches of 25. An expired access token is refreshed and the request is retried once. If the refresh token has been revoked, the connection is removed cleanly. |
| **Rich-text facets in UTF-8 bytes** | Bluesky marks up links, tags and mentions by **byte offset in UTF-8**, but Java strings are UTF-16. `RichText` converts between the two, so emoji and accented text don't shift the links. Trailing punctuation is excluded from links, `#` inside URLs and numeric tags are ignored, and a mention becomes a link only when its handle resolves to a DID. |
| **Never post twice** | A post is *claimed* before the network call, by moving it to `PUBLISHING` in one `UPDATE … WHERE id IN (SELECT … FOR UPDATE SKIP LOCKED) RETURNING id`. Several app instances, or *Publish now* racing the scheduler, can't publish the same post twice. A post left in `PUBLISHING` by a crash, or whose `createRecord` response was lost to a dropped connection, is marked failed with *"check Bluesky before retrying"*, not retried blindly. |
| **Retries that know what's worth retrying** | Rate limits, 5xx responses and timeouts are retried with exponential backoff (2, 4, 8 minutes), up to 3 attempts. A rejected post (400) fails immediately and shows Bluesky's message. Slow network calls run **outside** database transactions. |
| **No passwords stored** | Users connect Bluesky with an **app password**, which is used once to sign in and then discarded. The access and refresh tokens are stored with **AES-256-GCM**. The app rejects anything that doesn't look like an app password, so a main password is never sent. |
| **Safe uploads** | The file type comes from the file's **first bytes (magic numbers)**, not its name or `Content-Type`, so an `.exe` renamed to `.png` or an SVG with a script is rejected. File names are sanitised and storage paths can't escape the media folder. Files are served through **HMAC-signed, expiring URLs** whose expiry is rounded to the hour, so browsers can cache them. If the database insert fails, the stored file is deleted. |
| **Pluggable storage** | `StorageService` has a local-disk implementation (the default) and a **Supabase Storage** one for free hosting with persistent files, selected by `STORAGE_PROVIDER`. |
| **Platform rules as pure code** | `PlatformRules.check(platform, text, media, connected)` returns errors and warnings, without Spring or a database. It's unit-tested, and the same check drives the UI, the schedule endpoint and the publisher. Characters are counted as **grapheme clusters** (`\X`), the way Bluesky counts them. |
| **Reports in SQL** | A CTE joins each published post to its **latest** snapshot (`DISTINCT ON`), groups days in the **user's time zone** (`AT TIME ZONE`), fills empty days with `generate_series`, and counts on-time publishing with `FILTER`. |
| **Testing** | 29 tests. The unit tests cover text composition, grapheme counting, platform rules, facet byte offsets with emoji, image resizing, file-type detection and URL signing. Integration tests use **Testcontainers PostgreSQL** and a **fake Bluesky server** (JDK `HttpServer`) to cover connecting, publishing with an image and facets, token refresh, retry and backoff, failing without retry, a dropped connection (never retried), metrics and reports, manual reminders, and access control between users. |

## Architecture

```mermaid
flowchart LR
    UI[React SPA] -->|JWT| API[REST controllers]
    API --> PS[PostService<br/>+ PlatformRules]
    PS --> DB[(PostgreSQL)]
    API --> MS[MediaService]
    MS --> ST[StorageService<br/>local / Supabase]
    UI -->|signed URL| MC[Public media endpoint] --> ST
    J1[PublishJob<br/>every 30 s, SKIP LOCKED] --> PUB[PublishService]
    API -->|publish now| PUB
    PUB --> BS[BlueskyService<br/>AES-GCM session tokens]
    BS --> PDS[(Bluesky PDS<br/>createRecord, uploadBlob)]
    J1 --> SMTP[SMTP reminders]
    J2[MetricsJob<br/>every 2 h] --> AV[(Bluesky AppView<br/>getPosts)]
    J2 --> DB
    API --> RS[ReportService<br/>SQL] --> DB
```

See [docs/architecture.md](docs/architecture.md) for the data model, the publishing sequence and the post lifecycle.

## Tech stack

**Backend:** Java 17 · Spring Boot 3.5 (Web, Data JPA with Specifications, JDBC, Security / OAuth2 Resource Server, Validation, Mail, Scheduling) · `RestClient` · Java2D / ImageIO · PostgreSQL · Flyway · springdoc-openapi
**Frontend:** React 19 · Vite · React Router · Recharts · native HTML5 drag-and-drop · `Intl.Segmenter`
**Testing:** JUnit 5 · AssertJ · MockMvc · Testcontainers · JDK `HttpServer` as a fake Bluesky
**DevOps:** Docker · docker-compose · GitHub Actions · Render + Neon (+ optional Supabase Storage), all free tiers

## Run it locally

**Docker:** `docker compose up --build`, then open http://localhost:8094

**Without Docker** (Java 17, Node 20+, PostgreSQL 14+):

```bash
psql -d postgres -c "CREATE ROLE travel LOGIN PASSWORD 'travel';"   # skip if it exists
psql -d postgres -c "CREATE DATABASE content_planner OWNER travel;"

cd backend && ./gradlew bootRun             # API on http://localhost:8094
cd frontend && npm install && npm run dev   # UI on http://localhost:5177
```

### Configuration

| Variable | Purpose | Default |
|---|---|---|
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | PostgreSQL | local `content_planner` |
| `JWT_SECRET` | JWT signing key and media URL signing (≥ 32 chars) | dev-only value |
| `TOKEN_ENCRYPTION_KEY` | 32-byte base64 key for stored Bluesky tokens (`openssl rand -base64 32`) | derived from `JWT_SECRET` |
| `PUBLIC_URL` | Where the UI is reachable (links in emails) | `http://localhost:5177` |
| `STORAGE_PROVIDER` | `local` or `supabase` | `local` |
| `SUPABASE_URL`, `SUPABASE_SERVICE_KEY`, `SUPABASE_BUCKET` | Supabase Storage (private bucket) | — |
| `MAIL_HOST`, `MAIL_PORT`, `MAIL_USERNAME`, `MAIL_PASSWORD` | SMTP for "time to post" emails; off when `MAIL_HOST` is empty | — |
| `JOBS_ENABLED` | Publishing, reminder and metrics jobs | `true` |
| `DEMO_DATA_ENABLED` | Rebuild the demo account on start-up | `true` |

### Publishing to Bluesky (free, no developer account)

1. In Bluesky, open **Settings → Privacy and security → App passwords** and create one.
2. In the app, open **Settings → Bluesky** and enter your handle and the app password.

Scheduled Bluesky posts now go out automatically. To try it without posting publicly, use a second Bluesky account.

### Why only Bluesky publishes automatically

Instagram, TikTok and YouTube allow automatic posting only through reviewed business apps (Instagram also requires a Business or Creator account linked to a Facebook Page), and LinkedIn's posting API requires partner approval. Bluesky's API is open. So the other platforms use the reminder plus *Mark as published* flow, which is how many teams work with them anyway. Each platform's rules live in `PlatformRules`, and `Platform.autoPublish` marks the ones the app can post to directly.

### Optional: Supabase Storage (free)

Create a project at [supabase.com](https://supabase.com) and a **private** bucket named `media`. Then set `STORAGE_PROVIDER=supabase`, `SUPABASE_URL` and `SUPABASE_SERVICE_KEY` (Project settings → API → `service_role` key). Files are still served through the app's signed URLs.

### Optional: reminder emails (free)

With a Gmail account, create an [app password](https://myaccount.google.com/apppasswords) and set `MAIL_HOST=smtp.gmail.com`, `MAIL_USERNAME=you@gmail.com` and `MAIL_PASSWORD=<app password>`.

## Tests

```bash
cd backend
./gradlew test    # integration tests use Testcontainers when Docker is available
TEST_DB_URL=jdbc:postgresql://localhost:5432/content_planner_test ./gradlew test   # or a local DB
```

## API overview (full docs at `/swagger-ui.html`)

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/auth/register`, `/api/auth/login` | Get a JWT |
| GET/PATCH | `/api/auth/me` | Profile, email reminders |
| GET/POST | `/api/posts` | Search and filter (status, platform, category, text, date range) / create |
| GET/PUT/DELETE | `/api/posts/{id}` | Post with composed text, character count, rule issues, media and latest metrics |
| POST | `/api/posts/{id}/schedule`, `/unschedule` | Schedule or reschedule (rules checked) / back to draft |
| POST | `/api/posts/{id}/publish-now` | Publish a Bluesky post immediately |
| POST | `/api/posts/{id}/mark-published` | Record a manually posted item and its link |
| POST | `/api/posts/{id}/duplicate` | Copy as a new draft |
| GET/POST | `/api/posts/{id}/metrics` | Engagement history / enter numbers by hand |
| GET | `/api/posts/categories` | Categories in use |
| GET/POST | `/api/media` | Library / upload (multipart) |
| PATCH/DELETE | `/api/media/{id}` | Alt text / delete (409 while in use) |
| GET | `/api/public/media/{id}?exp=&sig=` | Signed file URL |
| GET/POST/DELETE | `/api/integrations/bluesky` | Connection status / connect with an app password / disconnect |
| POST | `/api/metrics/refresh` | Fetch the latest Bluesky numbers now |
| GET | `/api/reports?period=WEEK\|MONTH&date=&zone=` | Report with comparison to the previous period |
| GET | `/api/reports/overview?zone=` | Dashboard numbers |

## Deploying for free

The steps are the same as for [Smart Travel Planner](https://github.com/re15/smart-travel-planner#deploy-for-free): a Neon PostgreSQL database, plus Render using [`render.yaml`](render.yaml). After the first deploy, set `PUBLIC_URL` to the Render URL.

Free Render instances sleep when idle. Posts that come due while the app is asleep are published as soon as it wakes. A free cron service (for example cron-job.org) can ping `/actuator/health` every 10 minutes to keep scheduled posts on time.

Render's free disk is wiped on every deploy. Use Supabase Storage if uploads need to persist; the demo images are regenerated on every start anyway.

## Possible next steps

- Threads (multi-post Bluesky threads) and quote posts
- Best-time-to-post suggestions from your own weekday and hour data
- Mastodon publishing (also an open API)
- Shared workspaces with an approval step

All demo data is fictional: the shop, people and posts are made up, and the images are drawn by the app.
