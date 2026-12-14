package com.contentplanner.bluesky;

import com.contentplanner.common.ExternalServiceException;
import com.contentplanner.config.AppProperties;
import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

/** Minimal AT Protocol XRPC client for the calls this app needs. */
@Component
public class BlueskyClient {

    private static final Logger log = LoggerFactory.getLogger(BlueskyClient.class);

    private final RestClient http;
    private final String serviceUrl;
    private final String appviewUrl;

    public BlueskyClient(RestClient.Builder builder, AppProperties properties) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.http = builder.requestFactory(factory).build();
        this.serviceUrl = trim(properties.bluesky().serviceUrl());
        this.appviewUrl = trim(properties.bluesky().appviewUrl());
    }

    /** Failure categories that the publisher handles differently. */
    public static class BlueskyException extends RuntimeException {
        public enum Type { EXPIRED_TOKEN, AUTH, INVALID, RATE_LIMITED, UNAVAILABLE, NOT_CONNECTED, OUTCOME_UNKNOWN }

        public final Type type;

        public BlueskyException(Type type, String message) {
            super(message);
            this.type = type;
        }

        public boolean transientFailure() {
            return type == Type.RATE_LIMITED || type == Type.UNAVAILABLE;
        }
    }

    public record Session(String did, String handle, String accessJwt, String refreshJwt, String pdsUrl) {
    }

    public record Created(String uri, String cid) {
    }

    public record Counts(int likes, int reposts, int replies, int quotes) {
    }

    public Session createSession(String identifier, String appPassword) {
        JsonNode body = call(() -> http.post().uri(serviceUrl + "/xrpc/com.atproto.server.createSession")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("identifier", identifier, "password", appPassword))
                .retrieve().body(JsonNode.class));
        return session(body, serviceUrl);
    }

    public Session refreshSession(String pdsUrl, String refreshJwt) {
        JsonNode body = call(() -> http.post().uri(pdsUrl + "/xrpc/com.atproto.server.refreshSession")
                .headers(h -> h.setBearerAuth(refreshJwt)).retrieve().body(JsonNode.class));
        return session(body, pdsUrl);
    }

    /** Uploads image bytes and returns the blob reference to embed in a post record. */
    public JsonNode uploadBlob(String pdsUrl, String accessJwt, byte[] bytes, String contentType) {
        JsonNode body = call(() -> http.post().uri(pdsUrl + "/xrpc/com.atproto.repo.uploadBlob")
                .headers(h -> h.setBearerAuth(accessJwt)).contentType(MediaType.parseMediaType(contentType))
                .body(bytes).retrieve().body(JsonNode.class));
        if (body == null || !body.has("blob")) {
            throw new BlueskyException(BlueskyException.Type.UNAVAILABLE, "Bluesky returned an unexpected upload response");
        }
        return body.get("blob");
    }

    public Created createPost(String pdsUrl, String accessJwt, String did, Map<String, Object> record) {
        JsonNode body;
        try {
            body = createRecord(pdsUrl, accessJwt, did, record);
        } catch (BlueskyException e) {
            if (e.type == BlueskyException.Type.UNAVAILABLE && e.getCause() instanceof ResourceAccessException) {
                // The request may have reached Bluesky before the connection dropped: retrying could post twice.
                throw new BlueskyException(BlueskyException.Type.OUTCOME_UNKNOWN,
                        "Lost the connection while posting. Check Bluesky before retrying.");
            }
            throw e;
        }
        if (body == null || !body.hasNonNull("uri")) {
            throw new BlueskyException(BlueskyException.Type.OUTCOME_UNKNOWN,
                    "Bluesky returned an unexpected response. Check Bluesky before retrying.");
        }
        return new Created(body.get("uri").asText(), body.path("cid").asText(null));
    }

    private JsonNode createRecord(String pdsUrl, String accessJwt, String did, Map<String, Object> record) {
        return call(() -> http.post().uri(pdsUrl + "/xrpc/com.atproto.repo.createRecord")
                .headers(h -> h.setBearerAuth(accessJwt)).contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("repo", did, "collection", "app.bsky.feed.post", "record", record))
                .retrieve().body(JsonNode.class));
    }

    /** Resolves @handle → DID through the public AppView. Empty when the handle doesn't exist. */
    public Optional<String> resolveHandle(String handle) {
        try {
            JsonNode body = http.get().uri(UriComponentsBuilder.fromUriString(appviewUrl
                            + "/xrpc/com.atproto.identity.resolveHandle").queryParam("handle", handle).build().toUri())
                    .retrieve().body(JsonNode.class);
            return Optional.ofNullable(body).map(b -> b.path("did").asText(null));
        } catch (RestClientException e) {
            return Optional.empty();
        }
    }

    /** Engagement counts for up to 25 posts per call, from the public AppView (no login needed). */
    public Map<String, Counts> counts(List<String> uris) {
        Map<String, Counts> out = new HashMap<>();
        for (int i = 0; i < uris.size(); i += 25) {
            List<String> chunk = new ArrayList<>(uris.subList(i, Math.min(uris.size(), i + 25)));
            UriComponentsBuilder uri = UriComponentsBuilder.fromUriString(appviewUrl + "/xrpc/app.bsky.feed.getPosts");
            chunk.forEach(u -> uri.queryParam("uris", u));
            JsonNode body = call(() -> http.get().uri(uri.encode().build().toUri()).retrieve().body(JsonNode.class));
            if (body == null || !body.path("posts").isArray()) {
                throw new BlueskyException(BlueskyException.Type.UNAVAILABLE, "Unexpected getPosts response");
            }
            for (JsonNode p : body.get("posts")) {
                out.put(p.path("uri").asText(), new Counts(p.path("likeCount").asInt(), p.path("repostCount").asInt(),
                        p.path("replyCount").asInt(), p.path("quoteCount").asInt()));
            }
        }
        return out;
    }

    private static Session session(JsonNode body, String fallbackPds) {
        if (body == null || !body.hasNonNull("accessJwt") || !body.hasNonNull("did")) {
            throw new BlueskyException(BlueskyException.Type.UNAVAILABLE, "Bluesky returned an unexpected session");
        }
        // Accounts on other PDSes: the DID document names the right server to talk to.
        String pds = fallbackPds;
        for (JsonNode service : body.path("didDoc").path("service")) {
            if (service.path("id").asText().endsWith("#atproto_pds")) {
                pds = trim(service.path("serviceEndpoint").asText(fallbackPds));
            }
        }
        return new Session(body.get("did").asText(), body.path("handle").asText(), body.get("accessJwt").asText(),
                body.path("refreshJwt").asText(), pds);
    }

    private static <T> T call(java.util.function.Supplier<T> request) {
        try {
            return request.get();
        } catch (HttpStatusCodeException e) {
            String error = "";
            String message = "";
            try {
                JsonNode body = new com.fasterxml.jackson.databind.ObjectMapper().readTree(e.getResponseBodyAsString());
                error = body.path("error").asText("");
                message = body.path("message").asText("");
            } catch (Exception ignored) {
                // non-JSON error body
            }
            int status = e.getStatusCode().value();
            log.debug("Bluesky error {} {} {}", status, error, message);
            if ("ExpiredToken".equals(error)) {
                throw new BlueskyException(BlueskyException.Type.EXPIRED_TOKEN, "Session expired");
            }
            if (status == 401 || "AuthenticationRequired".equals(error) || "AuthFactorTokenRequired".equals(error)) {
                throw new BlueskyException(BlueskyException.Type.AUTH,
                        "Bluesky rejected the login" + (message.isBlank() ? "" : ": " + message));
            }
            if (status == 429) {
                throw new BlueskyException(BlueskyException.Type.RATE_LIMITED, "Bluesky rate limit reached; will retry");
            }
            if (status >= 500) {
                throw new BlueskyException(BlueskyException.Type.UNAVAILABLE, "Bluesky is having problems (" + status + ")");
            }
            throw new BlueskyException(BlueskyException.Type.INVALID,
                    "Bluesky rejected the post" + (message.isBlank() ? " (" + status + ")" : ": " + message));
        } catch (RestClientException e) {
            BlueskyException ex = new BlueskyException(BlueskyException.Type.UNAVAILABLE, "Bluesky is not reachable right now");
            ex.initCause(e);
            throw ex;
        }
    }

    private static String trim(String url) {
        return url == null ? null : url.replaceAll("/+$", "");
    }

    /** Thrown as ExternalServiceException (503) when surfaced directly to an API caller. */
    public static ExternalServiceException asApiError(BlueskyException e) {
        return new ExternalServiceException(e.getMessage());
    }
}
