package com.contentplanner.publish;

import com.contentplanner.bluesky.BlueskyClient;
import com.contentplanner.bluesky.BlueskyClient.BlueskyException;
import com.contentplanner.bluesky.BlueskyService;
import com.contentplanner.bluesky.ImagePrep;
import com.contentplanner.bluesky.RichText;
import com.contentplanner.common.BadRequestException;
import com.contentplanner.common.ConflictException;
import com.contentplanner.common.ExternalServiceException;
import com.contentplanner.media.MediaAsset;
import com.contentplanner.media.MediaKind;
import com.contentplanner.media.MediaRepository;
import com.contentplanner.media.MediaService;
import com.contentplanner.post.Platform;
import com.contentplanner.post.PlatformRules;
import com.contentplanner.post.Post;
import com.contentplanner.post.PostRepository;
import com.contentplanner.post.PostService;
import com.contentplanner.post.PostStatus;
import com.contentplanner.post.PostText;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Publishes Bluesky posts. The slow network part (image uploads, createRecord) runs outside any
 * database transaction; the post is first <i>claimed</i> by moving it to PUBLISHING in one
 * conditional UPDATE, so a post can never be published twice by two triggers or two instances.
 */
@Service
public class PublishService {

    public static final int MAX_ATTEMPTS = 3;
    private static final Logger log = LoggerFactory.getLogger(PublishService.class);

    private final PostRepository posts;
    private final PostService postService;
    private final MediaRepository mediaRepository;
    private final MediaService mediaService;
    private final BlueskyService bluesky;
    private final BlueskyClient client;
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public PublishService(PostRepository posts, PostService postService, MediaRepository mediaRepository,
            MediaService mediaService, BlueskyService bluesky, BlueskyClient client, NamedParameterJdbcTemplate jdbc,
            TransactionTemplate tx) {
        this.posts = posts;
        this.postService = postService;
        this.mediaRepository = mediaRepository;
        this.mediaService = mediaService;
        this.bluesky = bluesky;
        this.client = client;
        this.jdbc = jdbc;
        this.tx = tx;
    }

    public enum Outcome { PUBLISHED, RETRY, FAILED }

    /** "Publish now" from the UI: validates, claims, publishes, and reports errors directly. */
    public void publishNow(Long ownerId, Long postId) {
        Post post = postService.find(ownerId, postId);
        if (post.getPlatform() != Platform.BLUESKY) {
            throw new BadRequestException("Only Bluesky posts are published automatically; use Mark as published");
        }
        if (!bluesky.connected(ownerId)) {
            throw new BadRequestException("Connect your Bluesky account in Settings first");
        }
        List<PlatformRules.Issue> issues = PlatformRules.check(post.getPlatform(),
                PostText.compose(post.getCaption(), post.hashtagList()), mediaInfo(ownerId, post), true);
        if (PlatformRules.hasErrors(issues)) {
            throw new BadRequestException(issues.stream().filter(i -> i.level() == PlatformRules.Level.ERROR)
                    .map(PlatformRules.Issue::message).reduce((a, b) -> a + "; " + b).orElse(""));
        }
        int claimed = jdbc.update("""
                UPDATE posts SET status = 'PUBLISHING', scheduled_at = coalesce(scheduled_at, now()),
                       attempts = attempts + 1, updated_at = now()
                WHERE id = :id AND owner_id = :owner AND status IN ('IDEA', 'DRAFT', 'SCHEDULED', 'FAILED')
                """, Map.of("id", postId, "owner", ownerId));
        if (claimed == 0) {
            throw new ConflictException("This post is already being published or is published");
        }
        Outcome outcome = publishClaimed(postId, true);
        if (outcome != Outcome.PUBLISHED) {
            String error = posts.findById(postId).map(Post::getPublishError).orElse("Publishing failed");
            throw new ExternalServiceException(error);
        }
    }

    /** Publishes a post that is already in PUBLISHING; records the outcome. Never throws. */
    public Outcome publishClaimed(Long postId, boolean manual) {
        Post post = posts.findById(postId).orElse(null);
        if (post == null || post.getStatus() != PostStatus.PUBLISHING) {
            return Outcome.FAILED;
        }
        try {
            BlueskyClient.Created created = publish(post);
            tx.executeWithoutResult(s -> posts.findById(postId).ifPresent(p -> {
                p.setStatus(PostStatus.PUBLISHED);
                p.setPublishedAt(Instant.now());
                p.setExternalUri(created.uri());
                p.setExternalCid(created.cid());
                p.setExternalUrl(webUrl(created.uri(), bluesky.status(p.getOwnerId()).handle()));
                p.setPublishError(null);
            }));
            log.info("Published post {} to Bluesky as {}", postId, created.uri());
            return Outcome.PUBLISHED;
        } catch (BlueskyException e) {
            boolean retry = !manual && e.transientFailure() && post.getAttempts() < MAX_ATTEMPTS;
            return recordFailure(postId, e.getMessage(), retry, post.getAttempts());
        } catch (RuntimeException e) {
            log.warn("Publishing post {} failed: {}", postId, e.toString());
            return recordFailure(postId, e.getMessage() == null ? "Publishing failed" : e.getMessage(), false,
                    post.getAttempts());
        }
    }

    private Outcome recordFailure(Long postId, String message, boolean retry, int attempts) {
        String error = message.length() > 480 ? message.substring(0, 480) : message;
        tx.executeWithoutResult(s -> posts.findById(postId).ifPresent(p -> {
            p.setPublishError(error);
            if (retry) {
                // Back off 2, 4, 8… minutes, keeping the post in the queue.
                p.setStatus(PostStatus.SCHEDULED);
                p.setScheduledAt(Instant.now().plus(Duration.ofMinutes(1L << attempts)));
            } else {
                p.setStatus(PostStatus.FAILED);
            }
        }));
        log.info("Post {} {}: {}", postId, retry ? "will be retried" : "failed", error);
        return retry ? Outcome.RETRY : Outcome.FAILED;
    }

    private BlueskyClient.Created publish(Post post) {
        BlueskyService.SessionInfo session = bluesky.session(post.getOwnerId())
                .orElseThrow(() -> new BlueskyException(BlueskyException.Type.NOT_CONNECTED,
                        "Bluesky isn't connected; connect it in Settings"));
        try {
            return attempt(post, session);
        } catch (BlueskyException e) {
            if (e.type != BlueskyException.Type.EXPIRED_TOKEN) {
                throw e;
            }
            return attempt(post, bluesky.refresh(post.getOwnerId()));
        }
    }

    private BlueskyClient.Created attempt(Post post, BlueskyService.SessionInfo session) {
        String text = PostText.compose(post.getCaption(), post.hashtagList());
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("$type", "app.bsky.feed.post");
        record.put("text", text);
        record.put("createdAt", Instant.now().toString());
        List<Map<String, Object>> facets = RichText.toRecord(RichText.facets(text, client::resolveHandle));
        if (!facets.isEmpty()) {
            record.put("facets", facets);
        }
        List<Map<String, Object>> images = new ArrayList<>();
        for (MediaAsset asset : orderedMedia(post)) {
            if (asset.getKind() != MediaKind.IMAGE) {
                continue;
            }
            ImagePrep.Prepared prepared = ImagePrep.forBluesky(mediaService.bytes(asset), asset.getContentType());
            JsonNode blob = client.uploadBlob(session.pdsUrl(), session.accessJwt(), prepared.bytes(),
                    prepared.contentType());
            Map<String, Object> image = new LinkedHashMap<>();
            image.put("alt", asset.getAltText() == null ? "" : asset.getAltText());
            image.put("image", blob);
            if (prepared.width() > 0 && prepared.height() > 0) {
                image.put("aspectRatio", Map.of("width", prepared.width(), "height", prepared.height()));
            }
            images.add(image);
        }
        if (!images.isEmpty()) {
            record.put("embed", Map.of("$type", "app.bsky.embed.images", "images", images));
        }
        return client.createPost(session.pdsUrl(), session.accessJwt(), session.did(), record);
    }

    private List<MediaAsset> orderedMedia(Post post) {
        Map<Long, MediaAsset> byId = new HashMap<>();
        mediaRepository.findByIdInAndOwnerId(post.getMediaIds(), post.getOwnerId()).forEach(m -> byId.put(m.getId(), m));
        return post.getMediaIds().stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
    }

    private List<PlatformRules.MediaInfo> mediaInfo(Long ownerId, Post post) {
        return mediaRepository.findByIdInAndOwnerId(post.getMediaIds(), ownerId).stream()
                .map(m -> new PlatformRules.MediaInfo(m.getKind(), m.getAltText() != null)).toList();
    }

    /** at://did:plc:x/app.bsky.feed.post/3k… → https://bsky.app/profile/handle/post/3k… */
    static String webUrl(String atUri, String handle) {
        String[] parts = atUri.replaceFirst("^at://", "").split("/");
        String who = handle != null && !handle.isBlank() ? handle : parts[0];
        return "https://bsky.app/profile/" + who + "/post/" + parts[parts.length - 1];
    }
}
