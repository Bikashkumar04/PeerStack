package com.peerstack.profile;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.*;
import org.springframework.stereotype.Component;

@Component
@EnableScheduling
public class AvatarCleanup {
    private static final Logger log = LoggerFactory.getLogger(AvatarCleanup.class);
    private final JdbcTemplate jdbc;
    private final CloudinaryClient cloudinary;

    public AvatarCleanup(JdbcTemplate jdbc, CloudinaryClient cloudinary) {
        this.jdbc = jdbc;
        this.cloudinary = cloudinary;
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 60000)
    public void deleteUnusedImages() {
        // The delay leaves time for in-flight uploads to finish. Never delete a referenced asset.
        var ids = jdbc.queryForList("""
                select public_id from avatar_cleanup c
                where created_at < now() - interval '1 hour'
                and not exists (select 1 from profiles p where p.avatar_public_id = c.public_id)
                order by created_at limit 20
                """, String.class);
        for (String id : ids) {
            try {
                cloudinary.delete(id);
                jdbc.update("delete from avatar_cleanup where public_id = ?", id);
            } catch (RuntimeException error) {
                log.warn("Avatar cleanup will retry an image deletion.");
                break;
            }
        }
    }
}
