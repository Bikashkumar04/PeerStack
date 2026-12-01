# Phase 5 — Nearby discovery

The `com.peerstack.discovery` module uses PostgreSQL and PostGIS through
Spring JDBC for geospatial filtering and ranking. Spring Data JPA loads the
profile details for the final ranked set.

Flyway V6 adds `discovery_preferences` with a geography point and a partial
GiST index for discoverable locations. It also adds `discovery_ignores` to
track profiles a member has dismissed.

## Preferences and privacy

Verified members default to Anywhere, a 50 km radius, and discoverability off.
They can browse while hidden. Opting in lets verified members see their saved
profile details. A profile also needs a display name to appear in Discover.

The backend snaps coordinates to a 0.05-degree grid before storing them. Neither
viewer nor candidate coordinates are returned. Nearby results show distance
rounded to the nearest 5 km. Anywhere results omit distance by returning null.
Clearing the saved location switches the member back to Anywhere. Turning off
discoverability hides their profile from recommendations while retaining their
search settings. Previously shared connection links still work.

## Ranking

Nearby uses the viewer's saved location and radius of 5–100 km. PostGIS
`ST_DWithin` filters eligible geography points in meters, then `ST_Distance`
supplies the proximity signal. Anywhere includes eligible profiles with or
without a location.

| Signal | Maximum points | Rule |
| --- | --- | --- |
| Skills | 50 | Shared skills divided by the total number of distinct skills across both profiles |
| Education | 20 | At least one matching institution or degree, ignoring case |
| Experience | 15 | At least one matching company or role, ignoring case |
| Nearby distance | 15 | Linear decrease from the same location to the selected radius |

The query serves up to 12 results, ordered by score and then member ID. It
excludes the viewer, profiles they ignored, and pairs with existing pending,
declined, or accepted relationships. Connect uses the Phase 4 endpoint and
rules. Match reasons are returned without the raw score or precise distance.

## API

All endpoints are under `/api`, require a verified session, and return private
data under the current member's session. Mutations require CSRF.

| Method | Endpoint | Input and output |
| --- | --- | --- |
| GET | /discovery/preferences | Returns mode, radiusKm, discoverable and hasLocation |
| PUT | /discovery/preferences | Takes mode, radiusKm, discoverable and optional location with latitude and longitude. Returns the saved preferences. Omitted or null location leaves the saved location intact. |
| DELETE | /discovery/location | Removes saved location and returns the updated preferences |
| GET | /discovery/recommendations | Returns cards, member profile details, match reasons and nullable distanceKm |
| PUT | /discovery/ignores/{member} | Hides the member from future recommendations and returns a message |

Run `mvn verify` against a PostGIS database. The integration tests exercise
the real geography functions, ranking, visibility, private ignores, connection
exclusion, coordinate rounding and access control.
