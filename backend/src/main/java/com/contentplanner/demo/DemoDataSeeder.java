package com.contentplanner.demo;

import com.contentplanner.auth.User;
import com.contentplanner.auth.UserRepository;
import com.contentplanner.media.MediaAsset;
import com.contentplanner.media.MediaKind;
import com.contentplanner.media.MediaRepository;
import com.contentplanner.media.StorageService;
import com.contentplanner.metrics.MetricSnapshot;
import com.contentplanner.metrics.MetricSnapshotRepository;
import com.contentplanner.post.Platform;
import com.contentplanner.post.Post;
import com.contentplanner.post.PostRepository;
import com.contentplanner.post.PostStatus;
import java.awt.Color;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * A fictional indoor-plant shop, "Green Corner", with ten weeks of published posts (and their
 * engagement history), a queue of scheduled posts, drafts and ideas. Rebuilt on every start, with
 * dates relative to today, so a public demo always looks current.
 */
@Component
@ConditionalOnProperty(prefix = "app.demo", name = "enabled", havingValue = "true")
public class DemoDataSeeder implements ApplicationRunner {

    public static final String DEMO_EMAIL = "demo@contentplanner.dev";
    public static final String DEMO_PASSWORD = "demo1234";
    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);

    private final UserRepository users;
    private final PostRepository posts;
    private final MediaRepository media;
    private final MetricSnapshotRepository snapshots;
    private final StorageService storage;
    private final PasswordEncoder passwordEncoder;
    private final NamedParameterJdbcTemplate jdbc;

    public DemoDataSeeder(UserRepository users, PostRepository posts, MediaRepository media,
            MetricSnapshotRepository snapshots, StorageService storage, PasswordEncoder passwordEncoder,
            NamedParameterJdbcTemplate jdbc) {
        this.users = users;
        this.posts = posts;
        this.media = media;
        this.snapshots = snapshots;
        this.storage = storage;
        this.passwordEncoder = passwordEncoder;
        this.jdbc = jdbc;
    }

    record Idea(String title, String caption, String tags, String category, String imageHeadline) {
    }

    /** Category → how well it tends to do (engagement multiplier). */
    static final Map<String, Double> CATEGORY_PULL = Map.of("Plant care tips", 1.5, "Behind the scenes", 1.15,
            "New arrivals", 0.9, "Community", 1.25, "Promotion", 0.6);

    static final List<Idea> CONTENT = List.of(
            new Idea("Watering 101", "Most houseplants die from too much love, not too little. Push a finger 2 cm into "
                    + "the soil: dry? Water. Damp? Wait.", "plantcare houseplants", "Plant care tips", "Watering 101"),
            new Idea("Monstera unboxing", "A fresh batch of Monstera deliciosa just arrived from our grower. Look at "
                    + "those leaves!", "monstera newarrivals", "New arrivals", "Just arrived: Monstera"),
            new Idea("Repotting day", "Sunday = repotting day in the shop. Here's how we pick the next pot size up.",
                    "repotting plantcare", "Behind the scenes", "Repotting day"),
            new Idea("Low-light heroes", "Dark flat? These five thrive with little light: snake plant, ZZ, pothos, "
                    + "cast-iron plant and peace lily.", "lowlight houseplants", "Plant care tips", "Low-light heroes"),
            new Idea("Customer shelfie", "Your shelfies make our week. This one from a reader in Leeds is pure goals.",
                    "shelfie plantcommunity", "Community", "Your shelfies"),
            new Idea("Weekend sale", "15% off all hanging planters this weekend, in store and online.",
                    "sale plantshop", "Promotion", "Weekend sale"),
            new Idea("Yellow leaves?", "Yellow leaves are a message, not a death sentence. Overwatering, low light or "
                    + "just an old leaf: here's how to tell.", "plantcare plantdoctor", "Plant care tips",
                    "Why leaves turn yellow"),
            new Idea("Meet the team", "Say hi to Priya, our propagation wizard. Her secret? Patience and a sunny sill.",
                    "meettheteam plantshop", "Behind the scenes", "Meet Priya"),
            new Idea("Propagation station", "Pothos cuttings in water: change it weekly, wait for 3 cm roots, then pot.",
                    "propagation pothos", "Plant care tips", "Propagation station"),
            new Idea("Plant swap recap", "40 people, 200 cuttings and a lot of tea. Thanks for coming to our swap!",
                    "plantswap plantcommunity", "Community", "Plant swap recap"),
            new Idea("Calathea care", "Calatheas fold their leaves at night, and they're picky about tap water. "
                    + "Filtered or rain water keeps the edges green.", "calathea plantcare", "Plant care tips",
                    "Calathea care"),
            new Idea("New: terracotta range", "Our new hand-thrown terracotta pots are in, in five sizes.",
                    "terracotta newarrivals", "New arrivals", "New terracotta"));

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        users.findByEmailIgnoreCase(DEMO_EMAIL).ifPresent(existing -> {
            List<String> keys = media.findByOwnerIdOrderByCreatedAtDesc(existing.getId()).stream()
                    .map(MediaAsset::getStorageKey).toList();
            jdbc.update("DELETE FROM posts WHERE owner_id = :id", Map.of("id", existing.getId()));
            users.delete(existing);
            users.flush();
            keys.forEach(k -> {
                try {
                    storage.delete(k);
                } catch (RuntimeException ignored) {
                    // best effort
                }
            });
        });
        User user = users.save(new User(DEMO_EMAIL, passwordEncoder.encode(DEMO_PASSWORD), "Green Corner"));
        Random random = new Random(42);

        Color[][] palettes = {
                {new Color(214, 234, 223), new Color(140, 190, 160)}, {new Color(250, 232, 214), new Color(232, 170, 120)},
                {new Color(222, 230, 250), new Color(150, 170, 230)}, {new Color(245, 240, 210), new Color(210, 190, 110)}};
        List<MediaAsset> images = new ArrayList<>();
        for (int i = 0; i < CONTENT.size(); i++) {
            Idea idea = CONTENT.get(i);
            Color[] c = palettes[i % palettes.length];
            images.add(image(user, idea.imageHeadline(), DemoImages.card(idea.imageHeadline(), c[0], c[1], i),
                    "Illustrated card: a potted plant with the text \"" + idea.imageHeadline() + "\""));
        }

        Instant now = Instant.now().truncatedTo(ChronoUnit.MINUTES);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Platform[] rotation = {Platform.INSTAGRAM, Platform.BLUESKY, Platform.LINKEDIN, Platform.BLUESKY, Platform.INSTAGRAM};
        // UTC hours that fall in the working day across Europe and India.
        int[] hours = {5, 7, 10, 12};

        // ~10 weeks of history: 3–4 posts a week on Mon/Wed/Fri/Sat.
        int n = 0;
        for (LocalDate day = today.minusWeeks(10); day.isBefore(today); day = day.plusDays(1)) {
            DayOfWeek dow = day.getDayOfWeek();
            if (dow != DayOfWeek.MONDAY && dow != DayOfWeek.WEDNESDAY && dow != DayOfWeek.FRIDAY
                    && !(dow == DayOfWeek.SATURDAY && n % 2 == 0)) {
                continue;
            }
            Idea idea = CONTENT.get(n % CONTENT.size());
            Platform platform = rotation[n % rotation.length];
            Instant scheduled = day.atStartOfDay(ZoneOffset.UTC).toInstant().plus(Duration.ofHours(hours[n % hours.length]));
            Post post = post(user, idea, platform, PostStatus.PUBLISHED, images.get(n % images.size()), platform != Platform.LINKEDIN || n % 2 == 0);
            post.setScheduledAt(scheduled);
            // Mostly on time; manual platforms sometimes go out a little late.
            post.setPublishedAt(platform.autoPublish ? scheduled.plusSeconds(20)
                    : scheduled.plus(Duration.ofMinutes(n % 3 == 0 ? 95 : 10)));
            post.setCreatedAt(scheduled.minus(Duration.ofDays(3)));
            posts.save(post);
            engagement(post, idea, dow, random, now);
            n++;
        }

        // Upcoming queue for the next two weeks, plus drafts and ideas.
        int[] offsets = {0, 1, 2, 4, 6, 8, 9, 11, 13};
        for (int i = 0; i < offsets.length; i++) {
            Idea idea = CONTENT.get((n + i) % CONTENT.size());
            Platform platform = rotation[(n + i) % rotation.length];
            Post post = post(user, idea, platform, PostStatus.SCHEDULED, images.get((n + i) % images.size()), true);
            Instant at = today.plusDays(offsets[i]).atStartOfDay(ZoneOffset.UTC).toInstant()
                    .plus(Duration.ofHours(hours[i % hours.length]));
            post.setScheduledAt(at.isBefore(now) ? now.plus(Duration.ofHours(3 + i)) : at);
            posts.save(post);
        }
        // One Instagram post that's due now (shows the "time to post" state).
        Post due = post(user, CONTENT.get(5), Platform.INSTAGRAM, PostStatus.SCHEDULED, images.get(5), true);
        due.setTitle("Flash sale: last day");
        due.setScheduledAt(now.minus(Duration.ofMinutes(40)));
        due.setRemindedAt(now.minus(Duration.ofMinutes(39)));
        posts.save(due);

        Post draft = post(user, CONTENT.get(6), Platform.BLUESKY, PostStatus.DRAFT, images.get(6), false);
        draft.setTitle("Thread: fungus gnats");
        draft.setCaption("Tiny black flies around your plants? That's fungus gnats. Let the top 3 cm of soil dry out, "
                + "add yellow sticky traps, and water from below for two weeks. Full guide on our blog: "
                + "https://example.com/blog/fungus-gnats");
        posts.save(draft);
        Post longDraft = post(user, CONTENT.get(3), Platform.LINKEDIN, PostStatus.DRAFT, null, false);
        longDraft.setTitle("What running a plant shop taught me about retention");
        longDraft.setCaption("Three years in, our best marketing is a follow-up message two weeks after a sale: "
                + "\"How is your new plant settling in?\"");
        posts.save(longDraft);
        for (String title : List.of("Plant care myths (carousel)", "Collab with the local café", "Holiday gift guide",
                "Time-lapse: a new leaf unfurling")) {
            Post idea = new Post();
            idea.setOwnerId(user.getId());
            idea.setTitle(title);
            idea.setPlatform(title.contains("carousel") || title.contains("Time-lapse") ? Platform.INSTAGRAM : Platform.BLUESKY);
            idea.setStatus(PostStatus.IDEA);
            idea.setCategory(title.contains("gift") ? "Promotion" : title.contains("café") ? "Community" : "Plant care tips");
            posts.save(idea);
        }
        log.info("Seeded demo account {} ({} published posts)", DEMO_EMAIL, n);
    }

    private MediaAsset image(User user, String name, byte[] png, String alt) {
        MediaAsset asset = new MediaAsset();
        asset.setOwnerId(user.getId());
        asset.setFileName(name.toLowerCase().replaceAll("[^a-z0-9]+", "-") + ".png");
        asset.setContentType("image/png");
        asset.setKind(MediaKind.IMAGE);
        asset.setSizeBytes(png.length);
        asset.setWidth(1080);
        asset.setHeight(1080);
        asset.setAltText(alt);
        asset.setStorageKey("users/" + user.getId() + "/demo-" + java.util.UUID.randomUUID() + ".png");
        storage.put(asset.getStorageKey(), png, "image/png");
        return media.save(asset);
    }

    private Post post(User user, Idea idea, Platform platform, PostStatus status, MediaAsset image, boolean withImage) {
        Post post = new Post();
        post.setOwnerId(user.getId());
        post.setTitle(idea.title());
        post.setCaption(idea.caption());
        post.setHashtags(idea.tags());
        post.setPlatform(platform);
        post.setCategory(idea.category());
        post.setStatus(status);
        if (image != null && (withImage || platform == Platform.INSTAGRAM)) {
            post.getMediaIds().add(image.getId());
        }
        return post;
    }

    /** A few snapshots per post that grow and level off, like real engagement does. */
    private void engagement(Post post, Idea idea, DayOfWeek dow, Random random, Instant now) {
        double base = switch (post.getPlatform()) {
            case INSTAGRAM -> 70;
            case BLUESKY -> 34;
            case LINKEDIN -> 45;
            default -> 20;
        };
        double weekend = dow == DayOfWeek.SATURDAY ? 1.3 : dow == DayOfWeek.FRIDAY ? 1.1 : 1.0;
        // A slowly growing audience over the ten weeks.
        double growth = 0.75 + 0.5 * (1 - Duration.between(post.getPublishedAt(), now).toDays() / 70.0);
        double total = base * CATEGORY_PULL.getOrDefault(idea.category(), 1.0) * weekend * growth
                * (0.7 + random.nextDouble() * 0.6);
        String source = post.getPlatform() == Platform.BLUESKY ? MetricSnapshot.BLUESKY : MetricSnapshot.MANUAL;
        double[] curve = {0.45, 0.8, 0.95, 1.0};
        long[] hoursAfter = {3, 24, 72, 168};
        for (int i = 0; i < curve.length; i++) {
            Instant at = post.getPublishedAt().plus(Duration.ofHours(hoursAfter[i]));
            if (at.isAfter(now)) {
                break;
            }
            double t = total * curve[i];
            int likes = (int) Math.round(t * 0.72);
            int reposts = (int) Math.round(t * 0.12);
            int replies = (int) Math.round(t * 0.13);
            int quotes = post.getPlatform() == Platform.BLUESKY ? (int) Math.round(t * 0.03) : 0;
            Integer impressions = post.getPlatform() == Platform.BLUESKY ? null : (int) Math.round(t * 22);
            snapshots.save(new MetricSnapshot(post.getId(), at, likes, reposts, replies, quotes, impressions, source));
        }
    }
}
