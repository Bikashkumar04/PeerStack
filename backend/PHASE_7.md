# Phase 7 — Reliable account email

This phase replaces the synchronous account email behavior described in
[Phase 2](PHASE_2.md). Registration, resend, and password recovery keep their
existing endpoints and generic responses. A successful response means the
request was accepted. SMTP delivery happens in the background.

Flyway V8 adds an account mail outbox. The account change, challenge digest,
and outbox entry are written in the same database transaction. If that
transaction rolls back, it leaves no email job. The worker claims jobs in
PostgreSQL with a two-minute lease and skips jobs claimed by other workers.
It calls SMTP after committing the claim. [PostgreSQL locking documentation](https://www.postgresql.org/docs/17/sql-select.html#SQL-FOR-UPDATE-SHARE)

A failed delivery retries after 30 seconds, 2 minutes, 5 minutes, and 15
minutes. The worker removes jobs after SMTP accepts the message, after the
final failure, or when the challenge expires. A crash after SMTP acceptance
can cause a duplicate email with the same link. The link remains single-use.
Replacing or consuming a challenge cancels its queued job through the foreign
key. If sending has already started, the older email can arrive and its
invalidated link will be rejected.

The outbox stores an opaque random job ID and a challenge digest. The raw link
token is regenerated with domain-separated HMAC and is kept out of the
database and logs. Keep the same JWT signing secret on all backend replicas.
If it changes, undelivered links from the old secret must be requested again.
Links already delivered continue to be checked by their stored digest.

The mail worker runs every five seconds by default. SMTP keeps its existing
host, port, credentials and timeout settings. The application's health check
stays available during SMTP downtime. Use the SMTP provider's delivery
monitoring and check the queue age and retry exhaustion logs separately.

Run `mvn verify` with PostGIS available. Integration tests simulate a failed
SMTP attempt, verify that the account stays registered, ensure retries send
the same valid link, and check expiration and concurrent worker claims.
