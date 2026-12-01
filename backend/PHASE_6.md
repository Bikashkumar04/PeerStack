# Phase 6 — Real-time chat

Verified members can chat through an accepted connection. The connection ID is
the conversation ID. The chat module checks connection membership and status on
every history read, message send, receipt update, and WebSocket subscription.

Flyway V7 adds `chat_messages` and `chat_receipts`. Message IDs order
history within a conversation. The send transaction locks its connection row
before assigning an ID so incremental history follows commit order. The
client UUID makes retrying the same message safe. Reusing that UUID with a
different body returns 409. Messages contain plain text up to 2,000 characters.
Each participant can send up to 60 new messages per minute per conversation.

Receipts store the latest incoming message each participant has read. A
receipt can advance but cannot move backward, point to the sender's own
message, or refer to another conversation.

## API

The paths below are under `/api`. They use the existing session cookie.
Writes require the CSRF cookie and header.

| Method | Path | Behavior |
| --- | --- | --- |
| GET | /chat/{connection}/messages | Latest 30 messages by default. Use before for older history or after for catch-up. |
| POST | /chat/{connection}/messages | Send JSON with clientId and body. Returns the saved message. |
| PUT | /chat/{connection}/read | Set a receipt using JSON with messageId. Returns myReadThrough. |
| WebSocket | /chat/live?connection={connection} | Delivers a sync notification when a change commits and periodically while open. |

History returns `partner`, `items`, `hasMore`, `myReadThrough`, and
`partnerReadThrough`. Messages within each page are ascending and contain
`id`, `senderId`, `clientId`, `body`, and `sentAt`. Message IDs and
receipt positions are decimal strings. A receipt position of `"0"` means
there is no receipt yet. For `after`, `hasMore` means more newer messages
are available. With the default request or `before`, it means more older
messages are available.

The WebSocket accepts only the configured `FRONTEND_URL` origin. It uses
the same session cookie and binds to one accepted conversation. Frames carry
only a sync signal. Clients fetch message content and receipts through the
authorized history endpoint. The server checks the underlying session and
connection before each signal and on its periodic heartbeat. Persistence
happens independently of whether either participant is online.

## Running locally

Use the existing backend environment and PostGIS database. Vite forwards
the upgrade to Spring Boot. Keep `FRONTEND_URL` equal to the origin you open
in the browser, for example `http://localhost:5173`. In production the HTTPS
proxy must forward WebSocket upgrades on `/api/chat/live`.

Instant notification delivery uses the sockets registered on the Spring Boot
instance that committed the change. The heartbeat lets clients recover missed
notifications, including on another replica. Before deploying multiple
replicas with instant cross-instance delivery, add shared event distribution.

Run `mvn verify` to exercise history, authorization, retry handling, read
receipts, and the real server's WebSocket handshake and signal delivery.
