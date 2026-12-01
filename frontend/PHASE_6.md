# Phase 6 — Messages

Open **Messages** and choose an accepted connection. You can also select
**Message** on an accepted connection from the Connections screen.

The conversation opens at the latest messages. **Load older messages** keeps
the current scroll position as the earlier page is prepended. New messages
appear at the bottom when you are already there. Messages you send show
Sending, Sent, or Read. If sending fails, use Retry to resend with the same
message ID, or Dismiss to recover the text when your draft is empty.

The app updates the receipt for incoming messages visible in the focused
conversation. If the live connection drops, the screen retries the WebSocket
and checks the saved history in the meantime.

To verify the flow manually, sign in as two members in separate browser
sessions and make sure their connection is accepted. Open the conversation
on both sides. Send a message, bring the recipient's tab into focus, and
confirm the sender sees Read. Reload each view and check the history. Use a
long conversation to check older pages and briefly disconnect one browser to
check catch-up after reconnecting.
