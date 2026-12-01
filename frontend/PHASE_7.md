# Phase 7 — Reliability and accessibility

The app now has a **Skip to content** link, one visible main landmark,
route-specific titles, keyboard focus on the page after navigation, and
larger primary controls. Narrow and short screens use navigation in normal
page flow to keep form controls visible. The regular mobile layout keeps
its bottom navigation and reserves scroll space for it. [W3C guidance on obscured focus](https://www.w3.org/WAI/WCAG22/Understanding/focus-not-obscured-minimum.html)

Failed requests give a retryable message and distinguish network failures
and timeouts from HTTP errors. The app provides a retry button when it cannot
restore a session on startup. An expired session hides the workspace until
re-authentication. Signing back into the same account with a password in the
same tab preserves in-memory profile edits and chat drafts. Signing into
another account, leaving the workspace, or navigating through an OAuth provider
replaces or reloads the workspace.

Account settings include **Check verification status** so someone who
verified in another tab can refresh their status while keeping their session.
Registration and recovery emails are queued by the backend.

Run `npm test` and `npm run build`. For browser acceptance, tab to the skip
link, activate it, and confirm focus moves to the main content. Follow the
member navigation and check keyboard focus and the document title. At mobile
widths, confirm navigation and form controls remain visible. Expire a session
with an unsaved edit, then sign back into the same account and save.

Targeted browser checks do not cover all assistive technologies. A
screen-reader walkthrough remains part of release acceptance.
