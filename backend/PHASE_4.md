# Phase 4 — Developer connections

The connection module lives in `com.peerstack.connection`. Flyway V5 creates the
`connections` table. Each relationship has a requester, recipient, status and
last update timestamp. A unique index on the unordered pair prevents duplicate
relationships even when two members send in opposite directions.

Both members need verified email addresses and a saved display name to start a
request. The authenticated sender comes from the existing session principal.
Sending again while the same request is pending returns it. If a request is
already incoming, the recipient can respond from Incoming. It never becomes
accepted as a side effect of sending.

Only the recipient can accept or decline. Only the sender can withdraw a
pending request. A decline hides the request from both pending lists and
prevents the sender from immediately requesting again. The member who declined
can later start a fresh request in the other direction with a new request ID.
Accepted connections are visible to both participants.

## API

All paths are under `/api`. Send credentials with every call. Mutations require
the existing CSRF cookie and header.

| Method | Path | Input | Response |
| --- | --- | --- | --- |
| GET | /connections | Optional view (INCOMING, OUTGOING or ACCEPTED) and zero-based page | 200 with items and hasMore |
| GET | /connections/preview/{recipient} | Member UUID from a shared link | 200 with a profile card |
| POST | /connections | JSON with recipientId | 200 with the pending request entry |
| PATCH | /connections/{id} | JSON with decision ACCEPT or DECLINE | 200 with message |
| DELETE | /connections/{id} | None | 200 with message |

Each entry has `id`, `member` and `updatedAt`. A profile card has `userId`,
`displayName`, `headline` and nullable `avatarUrl`. Lists are limited to 20
entries per page. Errors return a `message` and the relevant status code.
Nonparticipants receive 404 on individual request mutations.

## Verification

The integration tests cover the request lifecycle, duplicate and simultaneous
sends, access control, and CSRF. Run `mvn verify` with a PostGIS database.
