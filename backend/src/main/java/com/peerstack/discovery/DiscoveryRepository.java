package com.peerstack.discovery;

import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class DiscoveryRepository {
    record Match(UUID memberId, int sharedSkills, boolean educationMatch, boolean experienceMatch, Integer distanceKm) {}

    // Nearby searches add the spatial predicate before scoring. Anywhere ignores location entirely.
    private static final String RECOMMENDATIONS = """
            WITH viewer AS (
                SELECT location, radius_km FROM discovery_preferences WHERE user_id = :viewer
            ), viewer_skills AS (
                SELECT skill FROM profile_skills WHERE user_id = :viewer
            ), candidates AS (
                SELECT p.user_id, %s AS meters
                FROM discovery_preferences d
                JOIN profiles p ON p.user_id = d.user_id
                JOIN users u ON u.id = d.user_id
                %s
                WHERE d.discoverable AND u.email_verified AND p.display_name <> ''
                    AND d.user_id <> :viewer
                    %s
                    AND NOT EXISTS (
                        SELECT 1 FROM discovery_ignores i
                        WHERE i.user_id = :viewer AND i.ignored_id = d.user_id
                    )
                    AND NOT EXISTS (
                        SELECT 1 FROM connections c
                        WHERE least(c.requester_id, c.recipient_id) = least(:viewer, d.user_id)
                          AND greatest(c.requester_id, c.recipient_id) = greatest(:viewer, d.user_id)
                    )
            ), signals AS (
                SELECT candidate.*,
                    skills.shared, skills.total,
                    EXISTS (
                        SELECT 1 FROM profile_education own
                        JOIN profile_education peer ON peer.user_id = candidate.user_id
                        WHERE own.user_id = :viewer
                            AND (lower(own.institution) = lower(peer.institution)
                                OR lower(own.degree) = lower(peer.degree))
                    ) AS education_match,
                    EXISTS (
                        SELECT 1 FROM profile_experience own
                        JOIN profile_experience peer ON peer.user_id = candidate.user_id
                        WHERE own.user_id = :viewer
                            AND (lower(own.company) = lower(peer.company) OR lower(own.role) = lower(peer.role))
                    ) AS experience_match
                FROM candidates candidate
                CROSS JOIN LATERAL (
                    SELECT count(*) FILTER (WHERE viewer_skills.skill IS NOT NULL) AS shared,
                        count(*) AS total
                    FROM profile_skills peer
                    LEFT JOIN viewer_skills USING (skill)
                    WHERE peer.user_id = candidate.user_id
                ) skills
            )
            SELECT user_id, shared, education_match, experience_match,
                (round(meters / 5000) * 5)::integer AS distance_km
            FROM signals
            ORDER BY (
                coalesce(50.0 * shared / nullif(total + (SELECT count(*) FROM viewer_skills) - shared, 0), 0)
                + CASE WHEN education_match THEN 20 ELSE 0 END
                + CASE WHEN experience_match THEN 15 ELSE 0 END
                + %s
            ) DESC, user_id ASC
            LIMIT 12
            """;
    private static final String ANYWHERE = RECOMMENDATIONS.formatted("NULL::double precision", "", "", "0");
    private static final String NEARBY = RECOMMENDATIONS.formatted(
            "public.ST_Distance(d.location, viewer.location)",
            "CROSS JOIN viewer",
            "AND d.location IS NOT NULL AND public.ST_DWithin(d.location, viewer.location, viewer.radius_km * 1000)",
            "15 * greatest(0, 1 - meters / (SELECT radius_km * 1000 FROM viewer))");

    private final JdbcClient jdbc;

    DiscoveryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    DiscoveryService.Preferences preferences(UUID userId) {
        return jdbc.sql("""
                SELECT mode, radius_km, discoverable, location IS NOT NULL AS has_location
                FROM discovery_preferences WHERE user_id = :user
                """).param("user", userId)
                .query((rs, row) -> new DiscoveryService.Preferences(
                        DiscoveryService.Mode.valueOf(rs.getString("mode")), rs.getInt("radius_km"),
                        rs.getBoolean("discoverable"), rs.getBoolean("has_location")))
                .optional().orElse(new DiscoveryService.Preferences(DiscoveryService.Mode.ANYWHERE, 50, false, false));
    }

    void save(UUID userId, DiscoveryService.PreferenceUpdate update, Double latitude, Double longitude) {
        jdbc.sql("""
                INSERT INTO discovery_preferences (user_id, mode, radius_km, discoverable, location)
                VALUES (:user, :mode, :radius, :discoverable,
                    coalesce(
                        public.ST_SetSRID(public.ST_MakePoint(:longitude, :latitude), 4326)::public.geography,
                        (SELECT location FROM discovery_preferences WHERE user_id = :user)
                    ))
                ON CONFLICT (user_id) DO UPDATE
                SET mode = excluded.mode, radius_km = excluded.radius_km,
                    discoverable = excluded.discoverable, location = excluded.location
                """)
                .param("user", userId).param("mode", update.mode().name()).param("radius", update.radiusKm())
                .param("discoverable", update.discoverable())
                .param("latitude", latitude, java.sql.Types.DOUBLE)
                .param("longitude", longitude, java.sql.Types.DOUBLE).update();
    }

    void clearLocation(UUID userId) {
        jdbc.sql("UPDATE discovery_preferences SET mode = 'ANYWHERE', location = NULL WHERE user_id = :user")
                .param("user", userId).update();
    }

    List<Match> recommendations(UUID viewer, DiscoveryService.Mode mode) {
        return jdbc.sql(mode == DiscoveryService.Mode.NEARBY ? NEARBY : ANYWHERE)
                .param("viewer", viewer).query((rs, row) -> new Match(
                        rs.getObject("user_id", UUID.class), rs.getInt("shared"), rs.getBoolean("education_match"),
                        rs.getBoolean("experience_match"), rs.getObject("distance_km", Integer.class))).list();
    }

    void ignore(UUID userId, UUID ignoredId) {
        jdbc.sql("""
                INSERT INTO discovery_ignores (user_id, ignored_id)
                SELECT :user, d.user_id FROM discovery_preferences d
                WHERE d.user_id = :ignored AND d.discoverable
                ON CONFLICT DO NOTHING
                """).param("user", userId).param("ignored", ignoredId).update();
    }
}
