# Phase 2 account flows

The account API is under /api/auth. Public mutations require a CSRF token. Fetch /api/auth/csrf with credentials, then submit the returned headerName and token with the mutation. The token cookie is HttpOnly, SameSite=Lax, scoped to /api and valid for at most seven days. Logout deletes its server session. Password reset deletes all sessions for the account.

## Endpoints

| Method | Path after /api/auth | Purpose |
|---|---|---|
| GET | /csrf | Obtain a CSRF header and token |
| POST | /register | Register email and password and send verification |
| POST | /login | Issue cookie and return safe account data |
| GET | /me | Restore the signed-in account |
| POST | /logout | Revoke the current session |
| POST | /verification | Resend verification with a one-minute cooldown |
| POST | /verify | Consume the verification link |
| POST | /forgot-password | Request a reset link with a one-minute cooldown |
| POST | /reset-password | Consume the link and replace the password |

Passwords require at least 12 characters and at most 72 UTF-8 bytes. Recovery and verification use random 256-bit single-use links, stored as SHA-256 digests with a one-hour expiry. Mutating auth routes permit up to 30 attempts per minute per remote address across application instances. Configure trusted proxy forwarding at deployment so the application receives the intended client address.

Unverified accounts can sign in and resend verification. Connection and chat features in later phases must require verified email.

## Local configuration

Set DATABASE_PASSWORD, JWT_SECRET and COOKIE_SECURE=false in the backend shell. JWT_SECRET must be a random secret of at least 32 bytes. The checked-in .env.example documents the variables. Spring Boot reads environment variables from its process, so export them in the shell. Docker Compose reads its .env file separately.

Run docker compose up -d --wait from backend. The mail service listens at localhost:1025 and its inbox opens at http://localhost:8025. Verification and reset messages contain frontend links. Set FRONTEND_URL to the exact frontend origin you use. Production requires COOKIE_SECURE=true and HTTPS.

Mail is sent synchronously in the account transaction. SMTP failure rolls back the challenge or new registration. Durable delivery retries are scheduled for Phase 7. Database passwords, JWT secrets and provider credentials stay outside Git.

## Google and GitHub

Activate the oauth Spring profile and supply GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, GITHUB_CLIENT_ID and GITHUB_CLIENT_SECRET. Set VITE_OAUTH_ENABLED=true in the frontend environment and restart Vite.

For a local frontend proxy at http://localhost:5173, register callbacks http://localhost:8080/api/login/oauth2/code/google and http://localhost:8080/api/login/oauth2/code/github when using Vite's configured changeOrigin proxy. The callback base must match the externally visible backend URL in production.

Google requires a verified email claim. GitHub selects the verified primary email from its email API. Existing identities are matched by provider subject. Email collisions require the user to sign in with their existing method. Automatic email-based linking is rejected.

## Verification

Run mvn verify against an isolated PostGIS database and npm run build in frontend. Tests use fixture signing keys and a mocked mail sender. They cover safe user responses, verification and recovery reuse, revocation, mail failure rollback, CSRF, rate limits and OAuth identity collisions.

Live OAuth provider approval, real SMTP delivery and visual browser acceptance require the configured external services. The code does not provision credentials.
