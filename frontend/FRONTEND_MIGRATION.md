# CodeConnect frontend migration plan

Keep the StackBuddy React/Vite app, Redux state, navigation and visual design while replacing the backend. Preserve the landing and policy pages, local and social sign-in, password recovery, self and peer profiles, avatar upload and removal, swipe cards, Recommended groups, received requests, accepted connections, and chat. The contact page displays a local confirmation after submission. Keep that scope during the migration. [SPA routes](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/App.jsx) · [Contact form](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/components/policy/ContactUs.jsx)

[Pinned frontend source](https://github.com/Bikashkumar04/stackbuddy-frontend/tree/cbe8d3a28bfec963ff0aa6cf512db7997662293c) · [Backend architecture and API inventory](../backend/BACKEND_ARCHITECTURE.md)

## Required changes

| Area | Frontend work |
|---|---|
| API access and session bootstrap | Consolidate request configuration into one Axios client. Use relative `/api` through a development proxy and the same prefix in production. Include credentials and attach the CSRF header on mutations. Bootstrap via `GET /profile/view` regardless of `document.cookie`. Wait for session resolution before showing protected screens, keep public routes accessible, handle expiry, and clear user-scoped Redux state on sign-out. |
| Login, signup and OAuth | Keep the forms and provider navigation to `/googlelogin` and `/githublogin`. Dispatch a user only when the response contains valid `data`. Handle consistent invalid-credentials responses and provider failures. Remove registration payload logging and rehydrate through `/profile/view` after OAuth and refresh. |
| Password flows | Keep `/edit/password`, `/forgot-password`, `/forgot-password/otp` and `/reset-password/:token`, plus the authenticated change-password modal. Use consistent recovery confirmation copy, show expired and invalid challenge states, respect resend limits, and update auth state after a password change revokes the session. Preserve password confirmation and visibility controls. |
| Self profile and picture | Keep profile fields and avatar preview/removal. Await requests before closing dialogs or showing success. Use the `profilePic` multipart key, omit multipart `userId`, and use `response.data.user` for image endpoints and `response.data.data` for edits. Normalize form types and release local preview URLs after use. |
| Peer profile | Keep `/profile/:id` and the existing feed, request and connection navigation state. Handle refresh or direct visits gracefully with available authorized profile data. A durable peer lookup endpoint remains a possible follow-up for independent deep links. |
| Requests and connections | Preserve request review controls and rely on the existing populated `fromUserId` and `{connectionId,user,status}` response shapes. Await send and review requests, show errors as readable text, and update Redux after success. Preserve the chat link from each connection. |
| Discover and Recommended | Keep both tabs, swipes, card details and recommendation group headings. Use backend `matchScore` and `matchReasons` after the feature switch. Reset in-flight requests, page state and card position when search criteria change. Deduplicate results by `_id` and keep search controls available in loading and empty states. |
| Chat | Replace `socket.io-client` with a STOMP client when Spring chat goes live. Retain `/chat/:targetUserId`, timestamps, the composer and older-history loading. Merge live events and history by server ID and sequence. Preserve scroll position on prepend and show failed or pending sends. Prefer the target name from authorized server data. Send a read update when the conversation is visible and the relevant message has been seen. |

The source gates session restoration on `document.cookie`, so the bootstrap must ship alongside the HttpOnly cookie. The chat client sends identity and timestamps from the browser today. Spring assigns them after the transport switch. Socket.IO and STOMP use different protocols, so release the client and backend chat changes together. [Session bootstrap](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/components/Body.jsx) · [Current chat](https://github.com/Bikashkumar04/stackbuddy-frontend/blob/cbe8d3a28bfec963ff0aa6cf512db7997662293c/src/components/AfterLogin/Chat.jsx) · [Socket.IO protocol overview](https://socket.io/docs/v4/)

## Nearby user flow

Offer **Anywhere** and **Nearby** in Discover and use the same search settings for Recommended. Start in Anywhere. Nearby exposes **Use my current location**, **Choose a city**, and a **5–100 km** control with an initial **50 km** radius. For a viewer in Bhopal at 50 km, candidates at 8.4 km and 32 km qualify. A candidate at 76 km falls outside the radius. Display rounded labels such as “About 8 km away” and identify city-based distances as approximate.

Request location after the user presses the button. Offer city selection and Anywhere when permission is denied, the location is unavailable, or the request times out. Provide **Update location** and **Clear location** in discovery preferences. Keep the typed profile location separate from the search point. Use one-shot geolocation on a secure origin. [Browser geolocation requirements](https://developer.mozilla.org/en-US/docs/Web/API/Geolocation/getCurrentPosition)

## Rollout and acceptance

| Phase | Frontend deliverable and exit gate |
|---|---|
| **0 · Screens and contract fixtures** | Capture current screens, payloads, response dependencies, redirects and timing-sensitive chat behavior. |
| **1–2 · API client and identity** | Verify anonymous landing, public recovery pages, refresh, login/signup, both OAuth providers, logout and expired sessions against staging. |
| **3 · Profiles and connections** | Verify every editable field, image upload and removal, missing profile data, request review and the accepted-connection chat link. Exercise provider and request failures. |
| **4 · Discovery** | Verify Anywhere parity, radius changes, city fallback, permission denial, clearing location, empty states, swipes, feed pagination and server score rendering. |
| **5 · Chat** | Use two browser sessions to verify live delivery, failed sends, older history, refresh and reconnect, cancellation during an open chat, and unread/read transitions. |
| **6 · Release** | Run Vite build and lint, browser end-to-end tests through the production-style proxy, and smoke tests for OAuth callback URLs, SPA deep links, cookies and WebSocket upgrades. |
