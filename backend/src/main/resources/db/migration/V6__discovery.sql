CREATE TABLE discovery_preferences (
    user_id uuid PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    discoverable boolean NOT NULL DEFAULT false,
    mode varchar(8) NOT NULL DEFAULT 'ANYWHERE' CHECK (mode IN ('ANYWHERE', 'NEARBY')),
    radius_km integer NOT NULL DEFAULT 50 CHECK (radius_km BETWEEN 5 AND 100),
    location public.geography(Point, 4326),
    CHECK (mode <> 'NEARBY' OR location IS NOT NULL)
);

CREATE INDEX discovery_locations_gist ON discovery_preferences
    USING gist (location) WHERE discoverable AND location IS NOT NULL;

CREATE TABLE discovery_ignores (
    user_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    ignored_id uuid NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, ignored_id),
    CHECK (user_id <> ignored_id)
);
CREATE INDEX discovery_ignores_by_target ON discovery_ignores (ignored_id);
