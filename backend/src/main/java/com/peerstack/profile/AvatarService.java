package com.peerstack.profile;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AvatarService {
    private final ProfileService profiles;
    private final CloudinaryClient cloudinary;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate transaction;

    public AvatarService(ProfileService profiles, CloudinaryClient cloudinary,
            JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.profiles = profiles;
        this.cloudinary = cloudinary;
        this.jdbc = jdbc;
        transaction = new TransactionTemplate(transactionManager);
    }

    public Profile.View upload(UUID userId, MultipartFile file) {
        byte[] image = AvatarImage.prepare(file);
        String publicId = "peerstack/avatars/" + userId + "/" + UUID.randomUUID();
        // Record the asset before contacting the provider, including ambiguous timeout outcomes.
        queueDeletion(publicId);
        String url = cloudinary.upload(publicId, image);
        return transaction.execute(status -> {
            Profile profile = profiles.lock(userId);
            queueDeletion(profile.avatarPublicId());
            profile.avatar(url, publicId);
            jdbc.update("delete from avatar_cleanup where public_id = ?", publicId);
            return profile.view();
        });
    }

    public Profile.View remove(UUID userId) {
        return transaction.execute(status -> {
            Profile profile = profiles.lock(userId);
            queueDeletion(profile.avatarPublicId());
            profile.avatar(null, null);
            return profile.view();
        });
    }

    private void queueDeletion(String publicId) {
        if (publicId != null) jdbc.update(
                "insert into avatar_cleanup(public_id) values (?) on conflict do nothing", publicId);
    }
}
