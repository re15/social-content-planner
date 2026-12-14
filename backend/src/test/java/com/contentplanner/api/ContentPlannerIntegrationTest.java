package com.contentplanner.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.contentplanner.PostgresTestBase;
import com.contentplanner.config.AppProperties;
import com.contentplanner.metrics.MetricsService;
import com.contentplanner.publish.PublishJob;
import com.contentplanner.publish.PublishService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

@AutoConfigureMockMvc
class ContentPlannerIntegrationTest extends PostgresTestBase {

    private static final FakeBluesky BLUESKY;

    static {
        try {
            BLUESKY = new FakeBluesky();
        } catch (java.io.IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void bluesky(DynamicPropertyRegistry registry) {
        registry.add("app.bluesky.service-url", BLUESKY::url);
        registry.add("app.bluesky.appview-url", BLUESKY::url);
    }

    @AfterAll
    static void stop() {
        BLUESKY.stop();
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired NamedParameterJdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired PublishService publisher;
    @Autowired MetricsService metrics;
    @Autowired AppProperties properties;
    @Autowired ObjectProvider<JavaMailSender> mail;

    private PublishJob job;

    @BeforeEach
    void setUp() {
        BLUESKY.reset();
        // The test database is shared between runs: leave no other queued posts behind.
        jdbc.update("UPDATE posts SET status = 'DRAFT' WHERE status IN ('SCHEDULED', 'PUBLISHING')", Map.of());
        job = new PublishJob(publisher, jdbc, tx, mail, "", properties);
    }

    // ---------------- helpers ----------------

    private String register() throws Exception {
        String email = "u" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        JsonNode body = body(mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "password123", "displayName", "Test"))))
                .andExpect(status().isCreated()));
        return body.get("token").asText();
    }

    private ResultActions call(String token, MockHttpServletRequestBuilder request, Object payload) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (payload != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload));
        }
        return mvc.perform(request);
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsByteArray());
    }

    private long upload(String token) throws Exception {
        BufferedImage img = new BufferedImage(1200, 800, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, "png", out);
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", out.toByteArray());
        JsonNode media = body(mvc.perform(multipart("/api/media").file(file).header("Authorization", "Bearer " + token))
                .andExpect(status().isCreated()));
        assertThat(media.get("width").asInt()).isEqualTo(1200);
        return media.get("id").asLong();
    }

    private long createPost(String token, String platform, String caption, long... mediaIds) throws Exception {
        Map<String, Object> request = Map.of("title", "Test post", "caption", caption, "hashtags", "plants",
                "platform", platform, "category", "Tips", "mediaIds", mediaIds);
        return body(call(token, post("/api/posts"), request).andExpect(status().isCreated())).get("id").asLong();
    }

    private void connect(String token) throws Exception {
        call(token, post("/api/integrations/bluesky"), Map.of("handle", "@tester.bsky.social", "appPassword", FakeBluesky.PASSWORD))
                .andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(true));
    }

    private Map<String, Object> row(long postId) {
        return jdbc.queryForMap("SELECT * FROM posts WHERE id = :id", Map.of("id", postId));
    }

    private void scheduleInPast(long postId) {
        jdbc.update("UPDATE posts SET status = 'SCHEDULED', scheduled_at = now() - interval '1 minute' WHERE id = :id",
                Map.of("id", postId));
    }

    // ---------------- tests ----------------

    @Test
    void connectingNeedsAnAppPasswordAndStoresOnlyEncryptedTokens() throws Exception {
        String token = register();
        call(token, post("/api/integrations/bluesky"), Map.of("handle", "tester.bsky.social", "appPassword", "my-real-password"))
                .andExpect(status().isBadRequest());
        assertThat(BLUESKY.requests).as("never sent to Bluesky").isEmpty();
        call(token, post("/api/integrations/bluesky"), Map.of("handle", "tester.bsky.social", "appPassword", "aaaa-bbbb-cccc-dddd"))
                .andExpect(status().isBadRequest());

        connect(token);
        Map<String, Object> account = jdbc.queryForMap(
                "SELECT * FROM bluesky_accounts ORDER BY connected_at DESC LIMIT 1", Map.of());
        assertThat(account.get("did")).isEqualTo(FakeBluesky.DID);
        assertThat(account.get("access_jwt_enc").toString()).doesNotContain("access-");
        assertThat(account.toString()).doesNotContain(FakeBluesky.PASSWORD);
    }

    @Test
    void scheduledBlueskyPostIsPublishedWithImageAltTextAndRichText() throws Exception {
        String token = register();
        connect(token);
        long media = upload(token);
        call(token, patch("/api/media/" + media), Map.of("altText", "A green plant")).andExpect(status().isOk());
        long id = createPost(token, "BLUESKY", "🌿 Care guide: https://example.com/care thanks @alice.test", media);

        call(token, post("/api/posts/" + id + "/schedule"),
                Map.of("scheduledAt", Instant.now().plus(1, ChronoUnit.HOURS).toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SCHEDULED"));
        scheduleInPast(id);

        job.publishDue(Instant.now());

        Map<String, Object> post = row(id);
        assertThat(post.get("status")).isEqualTo("PUBLISHED");
        assertThat(post.get("external_url").toString()).startsWith("https://bsky.app/profile/tester.bsky.social/post/3kpost");

        JsonNode record = BLUESKY.calls("createRecord").get(0).json().get("record");
        assertThat(record.get("text").asText()).endsWith("@alice.test\n\n#plants");
        assertThat(record.get("facets")).hasSize(3); // link, mention, tag
        JsonNode image = record.at("/embed/images/0");
        assertThat(image.get("alt").asText()).isEqualTo("A green plant");
        assertThat(image.at("/aspectRatio/width").asInt()).isEqualTo(1200);
        assertThat(BLUESKY.calls("uploadBlob").get(0).auth()).isEqualTo("Bearer access-" + sessionNumber());

        // A second run doesn't publish it again.
        job.publishDue(Instant.now());
        assertThat(BLUESKY.calls("createRecord")).hasSize(1);
        call(token, get("/api/posts/" + id), null).andExpect(jsonPath("$.status").value("PUBLISHED"));
        call(token, post("/api/posts/" + id + "/schedule"), Map.of("scheduledAt", Instant.now().plusSeconds(3600).toString()))
                .andExpect(status().isConflict());
    }

    private String sessionNumber() {
        String auth = BLUESKY.calls("createRecord").get(0).auth();
        return auth.substring(auth.lastIndexOf('-') + 1);
    }

    @Test
    void expiredSessionIsRefreshedOnce() throws Exception {
        String token = register();
        connect(token);
        long id = createPost(token, "BLUESKY", "Hello");
        BLUESKY.failNext("com.atproto.repo.createRecord", 400, "ExpiredToken");

        call(token, post("/api/posts/" + id + "/publish-now"), null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));
        assertThat(BLUESKY.calls("refreshSession")).hasSize(1);
        assertThat(BLUESKY.calls("createRecord")).hasSize(2);
    }

    @Test
    void temporaryOutagesAreRetriedWithBackoffThenMarkedFailed() throws Exception {
        String token = register();
        connect(token);
        long id = createPost(token, "BLUESKY", "Retry me");
        scheduleInPast(id);
        for (int i = 0; i < PublishService.MAX_ATTEMPTS; i++) {
            BLUESKY.failNext("com.atproto.repo.createRecord", 503, "Unavailable");
        }

        job.publishDue(Instant.now());
        Map<String, Object> first = row(id);
        assertThat(first.get("status")).isEqualTo("SCHEDULED");
        assertThat(first.get("attempts")).isEqualTo(1);
        assertThat(((java.sql.Timestamp) first.get("scheduled_at")).toInstant()).isAfter(Instant.now().plusSeconds(60));

        for (int i = 1; i < PublishService.MAX_ATTEMPTS; i++) {
            scheduleInPast(id);
            job.publishDue(Instant.now());
        }
        Map<String, Object> last = row(id);
        assertThat(last.get("status")).isEqualTo("FAILED");
        assertThat(last.get("publish_error").toString()).contains("503");
    }

    @Test
    void rejectedPostsFailWithoutRetrying() throws Exception {
        String token = register();
        connect(token);
        long id = createPost(token, "BLUESKY", "Bad");
        scheduleInPast(id);
        BLUESKY.failNext("com.atproto.repo.createRecord", 400, "InvalidRequest");

        job.publishDue(Instant.now());
        assertThat(row(id).get("status")).isEqualTo("FAILED");
        assertThat(BLUESKY.calls("createRecord")).hasSize(1);
    }

    @Test
    void aLostResponseIsNeverRetriedBecauseThePostMayAlreadyBeLive() throws Exception {
        String token = register();
        connect(token);
        long id = createPost(token, "BLUESKY", "Maybe posted");
        scheduleInPast(id);
        BLUESKY.dropNext("com.atproto.repo.createRecord");

        job.publishDue(Instant.now());
        Map<String, Object> post = row(id);
        assertThat(post.get("status")).isEqualTo("FAILED");
        assertThat(post.get("publish_error").toString()).contains("Check Bluesky before retrying");
        assertThat(BLUESKY.calls("createRecord")).hasSize(1);
    }

    @Test
    void engagementIsReadFromTheAppViewAndFeedsTheReport() throws Exception {
        String token = register();
        connect(token);
        long id = createPost(token, "BLUESKY", "Count me");
        call(token, post("/api/posts/" + id + "/publish-now"), null).andExpect(status().isOk());
        String uri = row(id).get("external_uri").toString();
        BLUESKY.counts.put(uri, new int[] {12, 3, 2, 1});

        call(token, post("/api/metrics/refresh"), null).andExpect(jsonPath("$.updated").value(1));
        call(token, post("/api/metrics/refresh"), null).andExpect(jsonPath("$.updated").value(0)); // unchanged

        call(token, get("/api/posts/" + id), null).andExpect(jsonPath("$.metrics.engagement").value(18));
        call(token, get("/api/reports?period=WEEK"), null)
                .andExpect(jsonPath("$.totals.posts").value(1))
                .andExpect(jsonPath("$.totals.engagement").value(18))
                .andExpect(jsonPath("$.top[0].id").value(id));
        call(token, post("/api/posts/" + id + "/metrics"), Map.of("likes", 1, "reposts", 0, "replies", 0, "quotes", 0))
                .andExpect(status().isBadRequest());
    }

    @Test
    void manualPlatformsAreRemindedOnceAndMarkedPublishedByHand() throws Exception {
        String token = register();
        long media = upload(token);
        long id = createPost(token, "INSTAGRAM", "Weekend sale", media);
        scheduleInPast(id);

        job.publishDue(Instant.now());
        assertThat(row(id).get("status")).as("never auto-published").isEqualTo("SCHEDULED");
        call(token, get("/api/posts/" + id), null).andExpect(jsonPath("$.dueForManualPosting").value(true));

        job.remindManual(Instant.now());
        Object remindedAt = row(id).get("reminded_at");
        assertThat(remindedAt).isNotNull();
        job.remindManual(Instant.now());
        assertThat(row(id).get("reminded_at")).as("claimed only once").isEqualTo(remindedAt);

        call(token, post("/api/posts/" + id + "/mark-published"), Map.of("url", "https://instagram.com/p/abc"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PUBLISHED"));
        call(token, post("/api/posts/" + id + "/metrics"),
                Map.of("likes", 40, "reposts", 2, "replies", 5, "quotes", 0, "impressions", 900))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.engagement").value(47));
    }

    @Test
    void platformRulesBlockSchedulingAndUsersCannotTouchEachOthersData() throws Exception {
        String alice = register();
        String bob = register();
        long aliceMedia = upload(alice);

        long instagram = createPost(alice, "INSTAGRAM", "No picture");
        call(alice, post("/api/posts/" + instagram + "/schedule"), Map.of("scheduledAt", Instant.now().plusSeconds(3600).toString()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("at least one image")));

        call(bob, get("/api/posts/" + instagram), null).andExpect(status().isNotFound());
        call(bob, post("/api/posts"), Map.of("title", "Steal", "platform", "BLUESKY", "mediaIds", new long[] {aliceMedia}))
                .andExpect(status().isNotFound());
        call(bob, delete("/api/media/" + aliceMedia), null).andExpect(status().isNotFound());

        createPost(alice, "BLUESKY", "Uses it", aliceMedia);
        call(alice, delete("/api/media/" + aliceMedia), null).andExpect(status().isConflict());
        call(alice, get("/api/posts?q=uses"), null).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/posts")).andExpect(status().isUnauthorized());
    }
}
