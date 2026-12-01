# CodeConnect backend architecture and migration plan

This plan replaces the StackBuddy Node.js and MongoDB backend with a Java 25 modular monolith. The source review covered all 24 tracked backend files and all 57 tracked frontend files at the pinned commits, including both dependency lockfiles. It identified 24 explicit HTTP routes, three MongoDB models and one Socket.IO chat interface. Phase 0 verifies the source findings against a running fixture deployment before implementation.

[Pinned backend source](https://github.com/Bikashkumar04/stackbuddy-backend/tree/70bdf018927bd479cd4100679b6d01a9e36c1532) · [Pinned frontend source](https://github.com/Bikashkumar04/stackbuddy-frontend/tree/cbe8d3a28bfec963ff0aa6cf512db7997662293c) · [Frontend migration plan](../frontend/FRONTEND_MIGRATION.md)

## Architecture

Use Java 25, Spring Boot, Spring MVC, Spring Security, Spring Data JPA, PostgreSQL with PostGIS, Flyway, and Spring WebSocket with STOMP. Use JPA for ordinary persistence and parameterized PostgreSQL queries for spatial discovery. Retain Cloudinary and transactional email as external integrations. Deploy one backend application and one database. Select and pin supported Spring Boot and PostgreSQL/PostGIS versions in Phase 1. [Spring Boot requirements](https://docs.spring.io/spring-boot/system-requirements.html) · [Flyway PostgreSQL support](https://documentation.red-gate.com/flyway/reference/database-driver-reference/postgresql-database)

Keep existing HTTP paths, successful response envelopes, camelCase fields, ISO timestamps and string `_id` values. Apply compatibility mapping at the HTTP boundary and use explicit response DTOs. Coordinate the intentional changes to sensitive fields, authentication and recovery errors, chat authorization, WebSocket protocol and discovery ranking with the frontend.

| Package under `com.codeconnect` | Responsibility |
|---|---|
| `identity` | Accounts, passwords, JWT sessions, Google and GitHub identities, password recovery |
| `profile` | Self and peer profile projections, editing, skills, social links, Cloudinary assets |
| `connections` | Interest, ignore, accept, reject, cancel, received requests and accepted connections |
| `discovery` | Location and radius preferences, eligibility, ranking and feed pagination |
| `chat` | Conversations, messages, history, read receipts and WebSocket authorization |
| `notifications` | Welcome, recovery and reminder email, delivery retries and scheduling |
| `config` | Boot configuration, security filters, provider settings, HTTP and WebSocket ingress |

Use `api`, `application`, `domain` and `persistence` subpackages where needed. Keep controllers thin and transactions in application services. Each module owns its tables and exposes explicit application interfaces. Chat queries connections for accepted status. Discovery uses profile and connection queries for candidate data. Notifications consume committed events.

## Existing HTTP contract

The paths below are Express routes. The current production frontend prefixes them with `/api`. `User` denotes the current Mongoose user document. `Peer` denotes the selected fields `_id`, `firstName`, `lastName`, `profilePicture`, `gender`, `bio`, `location`, `age`, `experienceLevel`, `skills`, `profileSummary`, `education`, `workExperience` and `socialLinks`. The Java self-profile DTO retains the safe fields used by the frontend, including the caller's email. The peer DTO uses the selected fields and excludes credentials and private account data. [Express mounts](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/app.js) · [Peer projection and feed](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/user.js)

### Authentication and OAuth

| Method and path | Input | Current response |
|---|---|---|
| `POST /signup` | `firstName`, `lastName`, `email`, `password`, `age`, `experienceLevel`, `location`, `gender`, `education`, `profileSummary` | `200 {message,data:User}` and a seven-day `token` cookie. Route errors return `500` with a string body. |
| `POST /login` | `email`, `password` | `200 {message,data:User}` and the same cookie. Unknown email returns `200 {message}`. Wrong password and other route errors return a string `500`. |
| `POST /logout` | Empty body | `200 {message}`, expires `token` and clears `session`. |
| `GET /googlelogin` | Browser navigation | Redirect to Google's authorization endpoint. |
| `GET /auth/google/callback` | OAuth callback query | Success sets `token` and redirects to `FRONTEND_URL`. Passport authentication failure redirects to `/login`. The handler also has `401 {message}` and string `500` branches. |
| `GET /githublogin` | Browser navigation | Redirect to GitHub authorization with the `user:email` scope. |
| `GET /auth/github/callback` | OAuth callback query | Same cookie and redirect behavior as Google, with the same handler error shapes. |

Protected-route middleware returns `401` with a string body for missing or invalid JWTs and `403 {message}` when the token identifies a missing user. Strings returned through Express `send` may arrive with an HTML content type. Capture both string and JSON cases in the baseline because frontend hooks currently handle them differently. [Auth routes](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/auth.js) · [Auth middleware](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/middlewares/auth.js)

### Profile, pictures and passwords

| Method and path | Input and access | Current response |
|---|---|---|
| `GET /profile/view` | JWT | `200 User` as the top-level body. Route errors return a string `500`. |
| `PATCH /profile/edit` | JWT. Editable names, age, bio, skills, experience level, location, picture URL, gender, education, work experience, social links and profile summary. | `200 {message,data:User}`. Validation and save errors return a string `500`. |
| `PATCH /profile/edit/password` | JWT, `oldPassword`, `newPassword` | `200 {message,data:User}`. Bad old password and route errors return a string `500`. |
| `POST /upload` | JWT and multipart `profilePic`. The frontend also submits `userId`, which the handler ignores. | `200 {success:true,message,user:User}`. Controller errors return `500 {success:false,message}`. Upload middleware can fail earlier with a different error shape. |
| `DELETE /remove-profile-pic` | JWT | `200 {success:true,message,user:User}` with the default picture restored. Controller errors return `500 {success:false,message}`. |
| `POST /forgot-password` | Public, `email`, `oldPassword`, `newPassword` | `200 {message,data:User}`, `404 {message}` for unknown user, `400 {message}` for bad old password and `500 {message}` for other errors. |
| `POST /forgot-password/email` | Public, `email` | `200 {message}` after awaiting the reset email helper, `404 {message}` for unknown user and `500 {message}` for thrown errors. A failed mail delivery can still produce `200` because the helper returns a failure object. |
| `POST /forgot-password/otp` | Public, `email` | `200 {message}` after awaiting the OTP email helper, `404 {message}` for unknown user and `500 {message}` for thrown errors. A failed mail delivery can still produce `200`. |
| `POST /forgot-password/otp-verify` | Public, `email`, `otp`, `newPassword` | `200 {message}`, `400 {message}` for expired or invalid OTP, `404 {message}` for unknown user and `500 {message}` for other errors. |
| `POST /reset-password/:token` | Public, path token and `newPassword` | `200 {message}`, `400 {message}` for an invalid or expired token and `500 {message}` for other errors. |

[Profile and recovery routes](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/profile.js) · [Upload routes](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/imageUpload.js)

### Connections, discovery and chat

| Method and path | Input and access | Current response |
|---|---|---|
| `POST /request/send/:status/:toUserId` | JWT. Status `interested` or `ignored`. | `200 {message,data:ConnectionRequest}`. `400 {message}` for invalid status or ID or an existing pair, `404 {message}` for missing target, string `500` for save failures including a self-request. |
| `POST /request/review/:status/:requestId` | JWT. Status `accepted` or `rejected`. | `200 {message,data:ConnectionRequest}`. `400 {message}` for invalid status or ID, `404 {message}` if the caller has no matching incoming pending request, string `500` for other errors. |
| `DELETE /request/cancel/:toUserId` | JWT and the other user's ID | `200 {message}`. Either participant can delete the row in any state, including `accepted`. `404 {message}` for a missing pair and `500 {message}` for other errors. |
| `GET /user/requests/received` | JWT | `200 {message,data:ConnectionRequest[]}` for incoming `interested` rows. `fromUserId` is populated as `Peer`, while `toUserId` remains an ID. Empty results use `[]`. Errors use `500 {message}`. |
| `GET /user/connections` | JWT | `200 {message,data:[{connectionId,user:Peer,status}]}` for accepted rows in either direction. Errors use `500 {message}`. |
| `GET /feed` | JWT. `page` defaults to `1`. `limit` defaults to `10` and caps at `30`. | `200 {message,data:User[],currentPage,totalPages}`. Excludes the viewer and users linked by any request row, regardless of direction or status. Returns ranked users with scores stripped. Errors use `500 {message}`. |
| `GET /chat/:targetUserId` | JWT. `page` defaults to `1`. `limit` defaults to `50` and caps at `50`. | `200 {message,data:{_id,participants,messages,pagination}}` plus Mongoose metadata. Messages contain `_id`, `senderId:{_id,firstName,lastName}`, `text`, `timestamp`, `createdAt` and `updatedAt`. Pagination contains `totalMessages`, `page`, `limit`, `totalPages` and `hasMore`. Errors use `500 {message}`. The handler saves a chat even on a first history read. |

A raw connection request contains `_id`, `fromUserId`, `toUserId`, `status`, `createdAt`, `updatedAt` and Mongoose version metadata. Both Discover and Recommended use the feed. `/profile/:id` is an SPA route, and contact submission is client-side only. [Request routes](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/requests.js) · [Discovery and connection routes](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/user.js) · [Chat history route](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/chat.js)

## PostgreSQL database design

Use internal numeric IDs for joins and separate unique public IDs for URL parameters and JSON `_id`. Preserve imported MongoDB ObjectIds exactly and generate opaque 24-character hexadecimal IDs for new resources exposed on legacy paths. Use `timestamptz` for instants and retain original timestamps where available. Enforce foreign keys and uniqueness in PostgreSQL.

| MongoDB source | PostgreSQL replacement and constraints |
|---|---|
| `User._id`, `email`, `password`, `provider` and timestamps | `accounts` with a unique public ID, unique normalized email, nullable bcrypt hash for OAuth-only accounts, legacy provider display value, and created/updated timestamps. |
| `User.googleId` and `User.githubId` | `oauth_identities` with `account_id`, `provider`, `provider_subject` and optional verified email metadata. Unique `(provider, provider_subject)`. |
| User names, `age`, `bio`, `experienceLevel`, legacy `location`, `profilePicture`, `gender`, `profileSummary`, `education`, `workExperience` and the four `socialLinks` keys | `profiles` with one row per account. Preserve legacy `location` as display text. Constrain experience and gender values. Store social URLs in typed columns and serialize the existing nested object. Keep the picture URL and an optional owned asset reference. |
| `User.skills[]` | `profile_skills` with account, display label, normalized label and position. Keep case and order on output. Derive distinct normalized skills for scoring. Preserve historical labels and apply the current 30-skill limit to new edits. |
| `User.resetPasswordToken`, `resetPasswordExpires`, `resetPasswordOTP` and `resetPasswordOTPExpires` | `password_reset_challenges` with purpose, digest, expiry, attempts and consumed time. Reissue outstanding challenges at cutover because the current link and OTP flows share an expiry field. |
| `ConnectionRequest` | `connection_requests` with public ID, directional sender and recipient keys, canonical pair, status and timestamps. Unique unordered pair, distinct participants, and indexes on recipient/status and sender/status. Accepted connections are queried from these rows. |
| `Chat.participants[]` | `conversations` with a public ID and a unique unordered pair of accounts. Preserve participant order in the compatibility DTO where needed. |
| `Chat.messages[]` | `chat_messages` with public ID, conversation, sender, text, original timestamps and a per-conversation sequence. Unique `(conversation_id, sequence)` and a unique sender-scoped client message ID for retry deduplication. Use the sequence index for history. |
| New location and search settings | `discovery_preferences` with one row per account, `geography(Point,4326)`, optional city reference, location source and visibility, last update time, `discoverable`, search mode and a checked 5–100 km radius. Add a GiST index on the geography column. |
| New read status | `conversation_read_state` keyed by conversation and participant, with a nullable, monotonically increasing `read_through_sequence` tied to a message in the conversation. Imported historical receipt state starts unknown. |
| New session, media and delivery state | `auth_sessions` for expiry and revocation, `media_assets` for owned Cloudinary IDs and URLs, and `outbox_events` for durable email and asset cleanup. |

Import users and OAuth identities first, then connections, then conversations and messages in original array order. Make each import repeatable and reconcile counts, public IDs, ownership, statuses, timestamps and message order. Report conflicting normalized emails, reverse duplicate pairs, duplicate chats, missing references and invalid legacy fields for resolution. Preserve existing Cloudinary and provider URLs. Leave geographic points unset until users choose to provide a location. [User model](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/models/user.js) · [Connection model](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/models/connectionRequest.js) · [Chat model](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/models/chat.js)

## Identity, profile, connections and email

- **JWT and cookies.** Keep the `token` cookie and a seven-day maximum session lifetime. Issue signed JWTs with a session ID, expiry, issuer and audience. Check revocation against `auth_sessions`. Use `HttpOnly`, production `Secure` and `SameSite=Lax` behind the same-origin proxy. Add a CSRF token bootstrap endpoint and require the header on browser mutations. Revoke sessions on logout or password change/reset as applicable and close their chat sockets. Preserve imported bcrypt hashes. Require one sign-in after cutover to retire the legacy token format. [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html)
- **Google and GitHub.** Keep existing initiation and callback URLs. Validate OAuth state, Google OIDC nonce and subject, and GitHub verified email with `user:email`. Match returning users by provider and subject. Handle missing name, photo or email. An existing email match requires proof of account ownership before linking. Issue the app JWT after callback and redirect to the configured frontend. [Existing provider configuration](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/utils/Provider.js) · [Google OIDC](https://developers.google.com/identity/openid-connect/openid-connect) · [GitHub email API](https://docs.github.com/en/rest/users/emails)
- **Profiles and Cloudinary.** Preserve the edit allowlist, picture URL field, multipart field name and default avatar. Authenticate before initiating provider work. Enforce byte, dimension and image-type limits and validate social links by URL scheme and hostname. Commit the profile change after upload succeeds. Track owned assets so a replacement or removal queues cleanup after commit. Preserve legacy URLs whose asset ownership cannot be established.
- **Connections.** Keep `interested` and `ignored` as initial statuses. Require the recipient to review a pending row and allow `interested → accepted/rejected`. Enforce pair uniqueness and make review a conditional transaction. Preserve cancellation by either participant in any state. Reapply chat authorization as soon as acceptance ends.
- **Email and recovery.** Preserve signup welcome mail and the 8 a.m. reminder to each recipient with pending requests created the previous day. Confirm the legacy production timezone before setting an explicit deployment value. Active mail flows use Gmail through Nodemailer. The SES helper is present in the source and has no active route call. Use one configurable mail adapter and durable outbox, with local SMTP and a verified production sender. Deduplicate reminders by recipient and date. Keep the recovery routes, make initiation responses uniform and use a cryptographically random six-digit OTP with a ten-minute lifetime and attempt limits. Use a high-entropy single-use email link with a 60-minute lifetime matching the current server check. Apply password policy before hashing and consume a challenge in the same transaction as the update. Keep OTPs, reset links and passwords out of logs. [Mail helper](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/utils/sendEmail.js) · [Reminder job](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/utils/cronjob.js)

## Discovery and radius matching

The current backend awards up to 40 points for shared skills divided by the sum of the two array lengths, up to 30 for text location (30 exact and 20 partial), and up to 30 for text education (30 exact and 15 partial). The frontend computes a separate 40/30/20/10 skills, location, education and experience score, adds a random 0–4 points and caps the display at 99. Recommended groups are derived from loaded feed data. [Legacy feed](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/routes/user.js) · [Feed card scoring](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/components/AfterLogin/FeedCard.jsx) · [Recommended groups](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/components/AfterLogin/RecommendedUsers.jsx)

1. Keep the compatibility feed in **Anywhere** mode. Store a default radius of **50 km** and allow **5–100 km**. Enable Nearby after the viewer chooses it and has a usable origin. Only the viewer's chosen radius affects the search.
2. Use authenticated `GET /profile/discovery` and `PATCH /profile/discovery` for preferences, and `PUT /profile/discovery/location` and `DELETE /profile/discovery/location` to set or clear a point. Accept one browser location or a manually selected city. Keep the display location field separate.
3. Exclude the viewer, users with an existing request pair in either direction and users who have opted out of discovery. Require a usable point and location-discovery consent for Nearby candidates. Use `ST_DWithin` on geography values with the selected radius converted to meters. Construct points longitude first and latitude second. Apply the same eligibility predicate to counts and pages. Compute distance for qualifying candidates. [PostGIS radius function](https://postgis.net/docs/ST_DWithin.html) · [PostGIS point construction](https://postgis.net/docs/ST_MakePoint.html)
4. Rank eligible candidates using the formula below. Return additive `matchScore`, structured `matchReasons` and optional rounded `distanceKm`. Sort by unrounded score with a stable public-ID tie-breaker. Keep `currentPage` and `totalPages` for compatibility and add an opaque continuation cursor for the updated client.
5. Default discovery to approximate location when the user enables it, using a coarse point or city centroid. Collect location on an explicit action. Keep raw coordinates out of peer responses and logs. Clearing location deletes the point and returns the viewer to Anywhere. The overall discoverability setting controls feed eligibility and preserves existing connections.

| Factor | Target scoring |
|---|---|
| Skills · 40 | Normalize case and whitespace, then use `40 × shared distinct skills / combined distinct skills`. An empty union scores zero. |
| Distance · 30 | 30 points through 10 km, 25 through 25 km, 15 through 50 km, 5 through 100 km and zero beyond or when unavailable. |
| Experience · 15 | 15 for the same level, 10 for one level apart, 5 for two, zero for three or when unknown. Keep free-text `workExperience` for display. |
| Education · 15 | 15 for an exact normalized match, 7.5 for a recognized shared institution, zero when unavailable or ambiguous. Use literal matching on user-entered text. |

## Real-time chat, history and read status

The current Socket.IO server accepts `joinChat {userId,targetUserId}` and `sendMessage {firstName,lastName,senderId,text,targetUserId,timestamp}`. It broadcasts `receiveMessage {firstName,lastName,text,timestamp,senderId}`. The frontend emits `leaveChat` during cleanup and disconnects. The current server checks accepted status on send using supplied IDs. Read receipts are new. [Current socket server](https://github.com/Bikashkumar04/stackbuddy-backend/blob/70bdf018927bd479cd4100679b6d01a9e36c1532/src/utils/socket.js) · [Current chat client](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/components/AfterLogin/Chat.jsx)

- Keep `GET /chat/:targetUserId` and its envelope. Require an accepted connection for history, including an empty conversation. A history read has no creation side effect. Return each page in chronological order with the latest page first. Fix overlapping or repeated results at the oldest boundary and provide a `before` cursor for pagination while new messages arrive.
- Use same-origin STOMP at `/api/ws`. Authenticate the handshake with the JWT cookie and verify origin and CSRF at connection. Use authenticated user destinations. Authorize each send and read-state update against the accepted pair and limit delivery to eligible participants. Derive sender identity, display name and timestamps on the server. [Spring WebSocket security](https://docs.spring.io/spring-security/reference/servlet/integrations/websocket.html)
- Accept a target or conversation ID, text and a client message ID. Validate input and size, insert in a transaction and publish after commit. A retry with the same client message ID returns the existing message. Return a server ID and sequence so the client can merge live events with history and recover gaps on reconnect.
- Add `POST /chat/:targetUserId/read` with a last-visible message ID. Validate that the message belongs to the conversation, advance the caller's read position atomically and notify the other participant. Use the read position to derive unread counts and whether outgoing messages have been seen. Distinguish imported unknown read state from newly observed receipts.

## Security findings and migration treatment

| Finding in the pinned source | Migration treatment |
|---|---|
| Signup, login, self-profile, upload and password routes serialize user documents. Feed strips scores while returning whole user documents. Password hashes, provider IDs, emails and reset fields can be serialized when present. | Use explicit self and peer DTOs and assert that sensitive fields are absent. Review any live deployment exposure for incident follow-up. |
| Chat history checks login without checking accepted status. Socket join trusts supplied participant IDs and send trusts client identity, name and timestamp. | Bind the socket to its authenticated principal, use private destinations and enforce accepted status across history, send, read and delivery. |
| JWT cookies lack explicit `HttpOnly`, `Secure` and `SameSite` settings. Cookie clearing leaves issued JWTs valid. Credentialed CORS is configured and source mutations lack CSRF checks. | Add secure cookie attributes, CSRF, session revocation, strict origin handling and matching cookie deletion attributes. |
| Login and recovery reveal account existence through response differences. Signup calls an async validator without awaiting it. Password routes lack consistent validation of the submitted password before hashing. The frontend logs signup and edit payloads. | Standardize errors, validate before persistence and remove sensitive logging. |
| Reset links and OTPs share expiry. OTP generation uses `Math.random`, an unkeyed hash and no attempt cap in the handler. The reset email says 30 minutes while the server checks one hour. | Use purpose-bound challenges, cryptographic generation, consistent expiry copy, attempt limits and atomic one-time consumption. |
| Upload runs before authentication. Pinned Multer `1.4.5-lts.1` falls within a published denial-of-service advisory. | Authenticate first and set ingress and application limits. Prioritize the legacy upload route if the existing backend remains deployed during migration. [Multer advisory](https://github.com/expressjs/multer/security/advisories/GHSA-4pg4-qvpc-4q3h) |
| Social URL checks use substring matching. Feed creates regex patterns from profile text. Connection uniqueness is directional in the database. | Parse and validate links, treat profile text literally and enforce unordered pair uniqueness in PostgreSQL. |

## Testing and deployment

Use Spring MVC and Security contract tests, JUnit service tests, PostgreSQL/PostGIS integration tests with Testcontainers, fake OAuth providers and stubbed mail and Cloudinary adapters. Verify HTTP success and error shapes, redirects, CSRF, absence of credentials, concurrent request creation and review, one-use recovery, denied chat access, message retries and read-state progression. Exercise radius edges, missing points, coordinate order, opt-outs, ranking ties and GiST query plans against representative data. [Testcontainers PostgreSQL module](https://java.testcontainers.org/modules/databases/postgres/)

Deploy the Vite build and backend behind one HTTPS origin. Route `/api` to Spring and proxy WebSocket upgrades. Use managed PostgreSQL with PostGIS, separate Flyway and runtime roles, a pre-release migration job, managed secrets, backups and restore rehearsals. Start with one backend instance. Use an external STOMP broker and shared OAuth state before scaling WebSocket delivery across replicas. Monitor health, API errors, database latency, mail retries and socket disconnects. [Spring STOMP broker relay](https://docs.spring.io/spring-framework/reference/web/websocket/stomp/handle-broker-relay.html)

## Implementation phases

| Phase | Deliverable and exit gate |
|---|---|
| **0 · Contract baseline** | Capture sanitized Node responses, cookies, redirects, pagination and Socket.IO events with fixture data. Confirm production routing, OAuth callbacks, mail timezone and database indexes. Record agreed security changes before coding. |
| **1 · Foundation and migration rehearsal** | Set up Java 25, Boot, PostgreSQL/PostGIS, Flyway, CI and repeatable Mongo import. A clean schema and repeated fixture import must reconcile IDs, counts and relationships. |
| **2 · Identity and recovery** | Deliver registration, login/logout, Google/GitHub, JWT/CSRF, password changes, recovery and mail. Verify migrated bcrypt logins, identity collisions, challenge expiry and atomic consumption. |
| **3 · Profiles and connections** | Deliver safe projections, editing, Cloudinary and connection state transitions. Verify existing screens, concurrent state changes and the daily reminder workflow. |
| **4 · Compatibility feed and PostGIS** | Port the intended legacy feed first. Enable Nearby and server-owned scoring through a feature switch after ranking, privacy, distance and pagination checks pass. |
| **5 · Chat** | Import and verify history, secure history/send/read, switch the frontend transport and introduce receipts. Pass two-user, unauthorized-user, reconnect, duplicate-send and history tests. |
| **6 · Staging and cutover** | Rehearse with a sanitized snapshot. Back up both databases, pause legacy writes and scheduled work, import final data, reconcile, smoke-test and switch frontend, API, WebSocket and OAuth routing together. Keep writes paused through the go/no-go check. After PostgreSQL accepts writes, use forward recovery or a rehearsed reverse migration before returning to Node. A proxy flip alone would lose those writes. |
