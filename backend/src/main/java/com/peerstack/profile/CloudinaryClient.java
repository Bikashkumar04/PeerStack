package com.peerstack.profile;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE;

@Component
public class CloudinaryClient {
    private final RestClient client;
    private final boolean configured;

    public CloudinaryClient(@Value("${CLOUDINARY_CLOUD_NAME:}") String cloud,
            @Value("${CLOUDINARY_API_KEY:}") String key,
            @Value("${CLOUDINARY_API_SECRET:}") String secret) {
        configured = cloud.matches("[a-zA-Z0-9_-]+") && !key.isBlank() && !secret.isBlank();
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(20));
        client = RestClient.builder().requestFactory(factory)
                .baseUrl("https://api.cloudinary.com/v1_1/" + (configured ? cloud : "unconfigured") + "/image")
                .defaultHeaders(headers -> headers.setBasicAuth(key, secret)).build();
    }

    public String upload(String publicId, byte[] image) {
        requireConfiguration();
        var body = new LinkedMultiValueMap<String, Object>();
        body.add("public_id", publicId);
        body.add("overwrite", "false");
        body.add("file", new ByteArrayResource(image) {
            @Override public String getFilename() { return "avatar.png"; }
        });
        try {
            var result = client.post().uri("/upload").contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(body).retrieve().body(Map.class);
            if (result == null || !publicId.equals(result.get("public_id"))
                    || !(result.get("secure_url") instanceof String url)
                    || !url.startsWith("https://res.cloudinary.com/")) {
                throw new IllegalStateException("Unexpected image provider response");
            }
            return (String) result.get("secure_url");
        } catch (RuntimeException error) {
            throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Avatar upload is temporarily unavailable.");
        }
    }

    public void delete(String publicId) {
        requireConfiguration();
        var body = new LinkedMultiValueMap<String, String>();
        body.add("public_id", publicId);
        body.add("invalidate", "true");
        var result = client.post().uri("/destroy").contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(body).retrieve().body(Map.class);
        if (result == null || !java.util.Set.of("ok", "not found").contains(result.get("result"))) {
            throw new IllegalStateException("Image deletion was not confirmed");
        }
    }

    private void requireConfiguration() {
        if (!configured) throw new ResponseStatusException(SERVICE_UNAVAILABLE, "Avatar uploads are not configured yet.");
    }
}
