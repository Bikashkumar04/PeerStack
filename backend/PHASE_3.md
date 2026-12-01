# Phase 3 — Developer profiles

Profile code lives in com.peerstack.profile. Authentication remains in identity.
This phase adds self-service profiles; discovery and viewing other members belong to Phase 5.

## Database

Flyway V4 adds profiles (one row per users.id), profile_skills (normalized lowercase skill names,
unique per owner), ordered profile_education and profile_experience collections, and avatar_cleanup.
All profile child rows cascade on profile deletion. Dates use PostgreSQL date; timestamps use
timestamptz. Avatar storage identifiers are internal and are never accepted from a client.
The city field is a display label; coordinates and radius preferences arrive in Phase 5.

JPA owns the profile aggregate. Updating details replaces its skill and history collections in
one transaction. An account row lock serializes profile creation, edits and avatar changes.
History entries have no independent identity in this phase: their array order is their position.

## API

All paths below have the /api prefix. All require the token session cookie.
Mutations also require the existing CSRF cookie/header flow.

| Method | Path | Input |
|---|---|---|
| GET | /profiles/me | None |
| PUT | /profiles/me | Complete details object |
| POST | /profiles/me/avatar | Multipart file field named file |
| DELETE | /profiles/me/avatar | None |

Every successful endpoint returns the same shape:

```json
{
  "userId": "UUID",
  "details": {
    "displayName": "Ada",
    "headline": "Developer",
    "bio": "I build useful tools.",
    "city": "London",
    "website": "https://example.com",
    "githubUrl": "https://github.com/ada",
    "linkedinUrl": "",
    "skills": ["java", "react"],
    "education": [
      { "institution": "University", "degree": "Computer science", "startDate": "2018-01-01", "endDate": "2021-01-01" }
    ],
    "experience": [
      { "company": "Studio", "role": "Engineer", "startDate": "2022-01-01", "endDate": null }
    ]
  },
  "avatarUrl": null,
  "updatedAt": "ISO-8601 timestamp"
}
```

Before the first save, GET returns empty details and arrays without inserting a row.
PUT requires a nonblank name, all other string fields (empty is allowed), and all three arrays.
Limits: name 80, headline 160, bio 2000, city 100, URLs 300 characters; 30 skills at 50 characters
each; 10 education and 10 experience entries with labels at 160 characters.
Dates cannot be in the future, and end cannot precede start. A null end means ongoing.
Only HTTPS links are accepted. GitHub and LinkedIn links must use their actual domains.

Validation failures return 400 with a message; missing authentication 401; CSRF denial 403;
oversized multipart requests 413; unavailable image storage 503. No endpoint accepts an owner ID,
password, email, avatar URL or provider public ID as writable profile data.

## Cloudinary configuration

Set CLOUDINARY_CLOUD_NAME, CLOUDINARY_API_KEY and CLOUDINARY_API_SECRET in the backend environment.
The application can start without them; uploads then return a clear 503 message.
Secrets must never be placed in frontend environment variables. The application does not
automatically load .env files; export these variables in the shell or deployment platform.

The adapter uses backend HTTP Basic authentication over HTTPS, following the
[Cloudinary Upload API](https://cloudinary.com/documentation/image_upload_api_reference).
Uploads accept PNG/JPEG up to 5 MB and 4096 pixels per dimension. The server decodes, resizes to
at most 512 pixels, and re-encodes PNG, discarding original metadata and file names.
Each upload receives a server-generated unique public ID. Avatars use public delivery URLs.

A durable cleanup record is inserted before upload. Successful profile assignment removes that
record and queues the previous avatar in the same database transaction. Failed uploads and
database failures retain cleanup records. Removal immediately clears the profile reference.
A worker retries unreferenced assets older than one hour, every minute, up to 20 at a time.
Deletion includes CDN invalidation; cached copies can take additional time to disappear.
Monitor queue size/age in production. Account deletion must enqueue its avatar when that
feature is implemented; foreign-key cascade alone does not remove Cloudinary objects.

## Verification and remaining acceptance

Run mvn verify with PostgreSQL/PostGIS available. Profile integration tests cover persistence,
normalization, nested replacement, ownership, CSRF, unsafe URLs, invalid dates and collection
limits, invalid images, upload failure preservation, replacement/removal and cleanup retries.
Cloudinary is mocked in these tests. Frontend transport tests cover JSON, multipart and CSRF.

Before production, verify an upload, replacement and removal with real Cloudinary credentials,
including eventual CDN invalidation. Interactive browser, keyboard and mobile acceptance
remain manual checks; a production build alone does not verify visual behavior.
