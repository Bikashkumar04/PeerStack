# Phase 3 — Profile editor

After sign-in, the application opens the profile editor. Account settings remain below it
and are reachable from the header. Components are kept under src/features/profile:

- ProfilePage loads and saves the editable details and reports loading, errors and success.
- HistoryEditor handles education and experience rows.
- AvatarEditor handles independent multipart upload and photo removal.
- src/lib/api.js sends cookies and obtains CSRF tokens for all mutations, including DELETE.

The existing React/Vite setup is retained. No new UI dependencies are needed.
The layout uses a short introduction beside a single form on larger screens and stacks on mobile.
All controls have labels, field errors remain visible, and loading/success messages use live regions.
Unsaved edits trigger the browser's unload warning; saving canonicalizes skills.
Photo updates do not discard unsaved text fields.

## Local verification

Run npm test and npm run build from frontend. Start the backend and npm run dev for interactive
checks. Cloudinary credentials belong only in the backend environment.

Manual acceptance:

1. Sign in, edit a name, headline, bio, city and skills, then save and reload.
2. Add and remove education and experience; verify ongoing entries and invalid date feedback.
3. Check HTTPS social links and empty optional fields.
4. Upload a PNG/JPEG, replace it and remove it; test invalid/oversized images.
5. Disconnect the backend and verify useful errors and initial-load retry.
6. Navigate by keyboard and check narrow mobile widths.
7. Confirm existing login, verification, recovery and sign-out flows still work.

Coordinates, radius preferences, connection screens and other members' profiles are later phases.
