# PeerStack

PeerStack is a new developer networking application. The implementation follows the fresh-project phases agreed in this conversation. The older migration documents are retained as historical planning material.

## Phase 1 — Foundation

Implemented Java 21 with Spring Boot 3.5.16, PostgreSQL 17 with PostGIS 3.5, Flyway, a React 19 frontend, Vite 8 and CI. The first migration creates users with UUID identifiers and normalized unique email addresses. Feature tables arrive with their owning phases.

## Local setup

Prerequisites are Java 21, Maven 3.6.3+, Node 22.12+ and Docker.

Set DATABASE_PASSWORD to a local development password in each shell that starts the database or backend. Use the same value in both shells. For the backend, also set JWT_SECRET to a random secret of at least 32 bytes and COOKIE_SECURE=false for local HTTP development.

From backend, run:

```sh
docker compose up -d --wait
mvn verify
mvn spring-boot:run
```

From frontend, run:

```sh
npm ci
npm run dev
```

Open http://localhost:5173. Vite forwards /api requests to localhost:8080. The backend health endpoint is http://localhost:8080/api/actuator/health and includes database connectivity. Account endpoints are available under /api/auth. See [Phase 2 setup](backend/PHASE_2.md) for email, signing keys and OAuth configuration.

The database uses localhost port 5433. Override DATABASE_URL and DATABASE_USER to use another PostgreSQL instance. Flyway owns the peerstack schema and provisions PostGIS in public. The database provisioning role needs extension creation rights.

## Checks

Backend integration tests run against the configured PostGIS database and verify application startup, Flyway, extension availability, health and access restrictions. Run mvn verify a second time against the same database to verify migration repeatability. Frontend production validation uses npm run build.

## Phases and commit messages

| Phase | Scope | Suggested commit |
|---|---|---|
| 1 | Application foundation, local database, migration and CI | feat: initialize PeerStack frontend and backend foundation |
| 2 | Accounts, sessions, verification, recovery and OAuth | feat: implement account authentication and recovery |
| 3 | Profiles, skills, education, experience and avatars | feat: implement developer profiles |
| 4 | Connection requests and accepted connections | feat: implement developer connections |
| 5 | Discovery, radius filtering and recommendations | feat: implement nearby developer discovery |
| 6 | Chat, message history and read status | feat: implement realtime messaging |
| 7 | Reliability, accessibility and responsive completion | feat: complete application reliability and accessibility |
| 8 | Deployment, backups and monitoring | chore: prepare production deployment |

Review and commit each completed phase before beginning the next.

## Phase 3 — Profiles

Implemented profile editing, skills, education, experience, social links and Cloudinary avatar management. See [backend setup and API](backend/PHASE_3.md) and [frontend behavior and acceptance](frontend/PHASE_3.md). Configure Cloudinary credentials on the backend to enable uploads. Run npm test in frontend for API transport checks.

## Phase 4 — Connections

Verified members can share a connection link, send and respond to requests, and view accepted connections. See the [backend API and rules](backend/PHASE_4.md) and [frontend walkthrough](frontend/PHASE_4.md).

## Phase 5 — Discovery

Verified members can browse recommended developers anywhere or within a saved radius. See the [backend design and API](backend/PHASE_5.md) and [frontend walkthrough](frontend/PHASE_5.md).

## Phase 6 — Chat

Verified members can message accepted connections with real-time updates, saved history, and read receipts. See the [backend API and transport](backend/PHASE_6.md) and [frontend walkthrough](frontend/PHASE_6.md).
