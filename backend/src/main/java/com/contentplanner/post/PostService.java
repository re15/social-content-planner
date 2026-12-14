package com.contentplanner.post;

import com.contentplanner.bluesky.BlueskyService;
import com.contentplanner.common.BadRequestException;
import com.contentplanner.common.ConflictException;
import com.contentplanner.common.NotFoundException;
import com.contentplanner.media.MediaAsset;
import com.contentplanner.media.MediaDtos.MediaResponse;
import com.contentplanner.media.MediaRepository;
import com.contentplanner.media.MediaService;
import com.contentplanner.metrics.MetricSnapshot;
import com.contentplanner.metrics.MetricsService;
import com.contentplanner.post.PostDtos.MarkPublishedRequest;
import com.contentplanner.post.PostDtos.Metrics;
import com.contentplanner.post.PostDtos.MetricsRequest;
import com.contentplanner.post.PostDtos.PostRequest;
import com.contentplanner.post.PostDtos.PostResponse;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PostService {

    private static final Map<Platform, Integer> LIMITS = Map.of(Platform.BLUESKY, 300, Platform.INSTAGRAM, 2200,
            Platform.LINKEDIN, 3000, Platform.TIKTOK, 2200, Platform.YOUTUBE, 5000);

    private final PostRepository posts;
    private final MediaRepository mediaRepository;
    private final MediaService mediaService;
    private final MetricsService metrics;
    private final BlueskyService bluesky;

    public PostService(PostRepository posts, MediaRepository mediaRepository, MediaService mediaService,
            MetricsService metrics, BlueskyService bluesky) {
        this.posts = posts;
        this.mediaRepository = mediaRepository;
        this.mediaService = mediaService;
        this.metrics = metrics;
        this.bluesky = bluesky;
    }

    public record Filter(String q, PostStatus status, Platform platform, String category, Instant from, Instant to) {
    }

    @Transactional(readOnly = true)
    public List<PostResponse> list(Long ownerId, Filter filter) {
        // PostgreSQL puts NULLs last in ascending order, so unscheduled posts follow the scheduled ones.
        List<Post> found = posts.findAll(spec(ownerId, filter),
                Sort.by(Sort.Order.asc("scheduledAt"), Sort.Order.desc("updatedAt")));
        return mapAll(ownerId, found);
    }

    @Transactional(readOnly = true)
    public PostResponse get(Long ownerId, Long id) {
        return mapAll(ownerId, List.of(find(ownerId, id))).get(0);
    }

    @Transactional(readOnly = true)
    public List<String> categories(Long ownerId) {
        return posts.categories(ownerId);
    }

    @Transactional
    public PostResponse create(Long ownerId, PostRequest request) {
        Post post = new Post();
        post.setOwnerId(ownerId);
        apply(ownerId, post, request);
        post.setStatus(request.status() == PostStatus.IDEA ? PostStatus.IDEA : PostStatus.DRAFT);
        posts.save(post);
        return get(ownerId, post.getId());
    }

    @Transactional
    public PostResponse update(Long ownerId, Long id, PostRequest request) {
        Post post = find(ownerId, id);
        requireEditable(post);
        apply(ownerId, post, request);
        if (post.getStatus() == PostStatus.SCHEDULED && PlatformRules.hasErrors(issues(ownerId, post))) {
            // An edit that breaks the platform rules takes the post out of the queue rather than failing later.
            post.setStatus(PostStatus.DRAFT);
        } else if (post.getStatus() == PostStatus.IDEA || post.getStatus() == PostStatus.DRAFT
                || post.getStatus() == PostStatus.FAILED) {
            post.setStatus(request.status() == PostStatus.IDEA ? PostStatus.IDEA : PostStatus.DRAFT);
        }
        return get(ownerId, id);
    }

    /** Schedules or reschedules (calendar drag-and-drop). Platform errors block scheduling. */
    @Transactional
    public PostResponse schedule(Long ownerId, Long id, Instant at) {
        Post post = find(ownerId, id);
        requireEditable(post);
        List<PlatformRules.Issue> issues = issues(ownerId, post);
        if (PlatformRules.hasErrors(issues)) {
            throw new BadRequestException("Fix these first: " + issues.stream()
                    .filter(i -> i.level() == PlatformRules.Level.ERROR).map(PlatformRules.Issue::message)
                    .reduce((a, b) -> a + "; " + b).orElse(""));
        }
        if (post.getPlatform().autoPublish && at.isBefore(Instant.now().minusSeconds(60))) {
            throw new BadRequestException("Choose a time in the future (or use Publish now)");
        }
        post.setScheduledAt(at);
        post.setStatus(PostStatus.SCHEDULED);
        post.setPublishError(null);
        post.setAttempts(0);
        post.setRemindedAt(null);
        return get(ownerId, id);
    }

    @Transactional
    public PostResponse unschedule(Long ownerId, Long id) {
        Post post = find(ownerId, id);
        requireEditable(post);
        post.setStatus(PostStatus.DRAFT);
        post.setPublishError(null);
        return get(ownerId, id);
    }

    /** For platforms published by hand: record that it went out (and where). */
    @Transactional
    public PostResponse markPublished(Long ownerId, Long id, MarkPublishedRequest request) {
        Post post = find(ownerId, id);
        if (post.getStatus() == PostStatus.PUBLISHED || post.getStatus() == PostStatus.PUBLISHING) {
            throw new ConflictException("This post is already published");
        }
        post.setStatus(PostStatus.PUBLISHED);
        post.setPublishedAt(request.publishedAt() != null ? request.publishedAt() : Instant.now());
        post.setExternalUrl(request.url() == null || request.url().isBlank() ? null : request.url().trim());
        post.setPublishError(null);
        return get(ownerId, id);
    }

    @Transactional
    public PostResponse duplicate(Long ownerId, Long id) {
        Post source = find(ownerId, id);
        Post copy = new Post();
        copy.setOwnerId(ownerId);
        copy.setTitle(trimTo(source.getTitle() + " (copy)", 200));
        copy.setCaption(source.getCaption());
        copy.setHashtags(source.getHashtags());
        copy.setPlatform(source.getPlatform());
        copy.setCategory(source.getCategory());
        copy.setNotes(source.getNotes());
        copy.setMediaIds(new ArrayList<>(source.getMediaIds()));
        copy.setStatus(PostStatus.DRAFT);
        posts.save(copy);
        return get(ownerId, copy.getId());
    }

    @Transactional
    public void delete(Long ownerId, Long id) {
        Post post = find(ownerId, id);
        if (post.getStatus() == PostStatus.PUBLISHING) {
            throw new ConflictException("This post is being published right now; try again in a moment");
        }
        posts.delete(post);
    }

    @Transactional
    public Metrics addMetrics(Long ownerId, Long id, MetricsRequest request) {
        Post post = find(ownerId, id);
        if (post.getStatus() != PostStatus.PUBLISHED) {
            throw new BadRequestException("Numbers can be added once the post is published");
        }
        if (post.getPlatform() == Platform.BLUESKY && post.getExternalUri() != null) {
            throw new BadRequestException("Bluesky numbers are collected automatically");
        }
        return toMetrics(metrics.recordManual(post, new MetricsService.Manual(request.likes(), request.reposts(),
                request.replies(), request.quotes(), request.impressions())));
    }

    @Transactional(readOnly = true)
    public List<Metrics> metricsHistory(Long ownerId, Long id) {
        find(ownerId, id);
        return metrics.history(id).stream().map(PostService::toMetrics).toList();
    }

    // ---------------- helpers ----------------

    private void apply(Long ownerId, Post post, PostRequest r) {
        post.setTitle(r.title().trim());
        post.setCaption(r.caption() == null ? "" : r.caption().strip());
        post.setHashtags(PostText.normaliseHashtags(r.hashtags()));
        post.setPlatform(r.platform());
        post.setCategory(r.category() == null || r.category().isBlank() ? null : r.category().trim());
        post.setNotes(r.notes() == null || r.notes().isBlank() ? null : r.notes().trim());
        List<Long> ids = r.mediaIds() == null ? List.of() : List.copyOf(new LinkedHashSet<>(r.mediaIds()));
        if (!ids.isEmpty() && mediaRepository.findByIdInAndOwnerId(ids, ownerId).size() != ids.size()) {
            throw new NotFoundException("One of the selected media files was not found");
        }
        post.getMediaIds().clear();
        post.getMediaIds().addAll(ids);
    }

    private static void requireEditable(Post post) {
        if (post.getStatus() == PostStatus.PUBLISHED || post.getStatus() == PostStatus.PUBLISHING) {
            throw new ConflictException("Published posts can't be changed; duplicate it to reuse the content");
        }
    }

    List<PlatformRules.Issue> issues(Long ownerId, Post post) {
        Map<Long, MediaAsset> media = new HashMap<>();
        mediaRepository.findByIdInAndOwnerId(post.getMediaIds(), ownerId).forEach(m -> media.put(m.getId(), m));
        return PlatformRules.check(post.getPlatform(), PostText.compose(post.getCaption(), post.hashtagList()),
                post.getMediaIds().stream().map(media::get).filter(java.util.Objects::nonNull)
                        .map(m -> new PlatformRules.MediaInfo(m.getKind(), m.getAltText() != null)).toList(),
                bluesky.connected(ownerId));
    }

    public Post find(Long ownerId, Long id) {
        return posts.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Post " + id + " not found"));
    }

    private List<PostResponse> mapAll(Long ownerId, List<Post> list) {
        Set<Long> mediaIds = new LinkedHashSet<>();
        list.forEach(p -> mediaIds.addAll(p.getMediaIds()));
        Map<Long, MediaAsset> media = new HashMap<>();
        if (!mediaIds.isEmpty()) {
            mediaRepository.findByIdInAndOwnerId(List.copyOf(mediaIds), ownerId).forEach(m -> media.put(m.getId(), m));
        }
        Map<Long, MetricSnapshot> latest = metrics.latest(list.stream().map(Post::getId).toList());
        boolean connected = bluesky.connected(ownerId);
        Instant now = Instant.now();
        return list.stream().map(p -> {
            List<MediaAsset> assets = p.getMediaIds().stream().map(media::get).filter(java.util.Objects::nonNull).toList();
            List<MediaResponse> mediaResponses = assets.stream().map(m -> mediaService.map(m, 0)).toList();
            String text = PostText.compose(p.getCaption(), p.hashtagList());
            List<PlatformRules.Issue> issues = PlatformRules.check(p.getPlatform(), text,
                    assets.stream().map(m -> new PlatformRules.MediaInfo(m.getKind(), m.getAltText() != null)).toList(),
                    connected);
            boolean due = !p.getPlatform().autoPublish && p.getStatus() == PostStatus.SCHEDULED
                    && p.getScheduledAt() != null && !p.getScheduledAt().isAfter(now);
            MetricSnapshot m = latest.get(p.getId());
            return new PostResponse(p.getId(), p.getTitle(), p.getCaption(), p.hashtagList(), p.getPlatform(),
                    p.getCategory(), p.getStatus(), p.getScheduledAt(), p.getPublishedAt(), p.getExternalUrl(),
                    p.getPublishError(), p.getAttempts(), p.getNotes(), mediaResponses, text, PostText.graphemes(text),
                    LIMITS.get(p.getPlatform()), issues, !PlatformRules.hasErrors(issues), due,
                    m == null ? null : toMetrics(m), p.getCreatedAt(), p.getUpdatedAt());
        }).toList();
    }

    static Metrics toMetrics(MetricSnapshot s) {
        return new Metrics(s.getLikes(), s.getReposts(), s.getReplies(), s.getQuotes(), s.getImpressions(),
                s.engagement(), s.getCapturedAt(), s.getSource());
    }

    private static Specification<Post> spec(Long ownerId, Filter f) {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("ownerId"), ownerId));
            if (f.status() != null) {
                p.add(cb.equal(root.get("status"), f.status()));
            }
            if (f.platform() != null) {
                p.add(cb.equal(root.get("platform"), f.platform()));
            }
            if (f.category() != null && !f.category().isBlank()) {
                p.add(cb.equal(root.get("category"), f.category()));
            }
            // Calendar range: by publish time when published, else by schedule.
            var when = cb.coalesce(root.<Instant>get("publishedAt"), root.<Instant>get("scheduledAt"));
            if (f.from() != null) {
                p.add(cb.greaterThanOrEqualTo(when, f.from()));
            }
            if (f.to() != null) {
                p.add(cb.lessThan(when, f.to()));
            }
            if (f.q() != null && !f.q().isBlank()) {
                String like = "%" + f.q().trim().toLowerCase(Locale.ROOT)
                        .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("title")), like, '\\'),
                        cb.like(cb.lower(root.get("caption")), like, '\\'),
                        cb.like(cb.lower(root.get("hashtags")), like, '\\')));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }

    private static String trimTo(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }
}
