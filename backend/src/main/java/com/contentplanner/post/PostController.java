package com.contentplanner.post;

import com.contentplanner.auth.AuthUtils;
import com.contentplanner.post.PostDtos.MarkPublishedRequest;
import com.contentplanner.post.PostDtos.Metrics;
import com.contentplanner.post.PostDtos.MetricsRequest;
import com.contentplanner.post.PostDtos.PostRequest;
import com.contentplanner.post.PostDtos.PostResponse;
import com.contentplanner.post.PostDtos.ScheduleRequest;
import com.contentplanner.publish.PublishService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/posts")
@Tag(name = "Posts")
public class PostController {

    private final PostService service;
    private final PublishService publisher;

    public PostController(PostService service, PublishService publisher) {
        this.service = service;
        this.publisher = publisher;
    }

    @GetMapping
    @Operation(summary = "Search and filter posts; from/to select a calendar range (publish or schedule time)")
    public List<PostResponse> list(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String q,
            @RequestParam(required = false) PostStatus status, @RequestParam(required = false) Platform platform,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return service.list(AuthUtils.userId(jwt), new PostService.Filter(q, status, platform, category, from, to));
    }

    @GetMapping("/categories")
    public List<String> categories(@AuthenticationPrincipal Jwt jwt) {
        return service.categories(AuthUtils.userId(jwt));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create an idea or draft")
    public PostResponse create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PostRequest request) {
        return service.create(AuthUtils.userId(jwt), request);
    }

    @GetMapping("/{id}")
    public PostResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.get(AuthUtils.userId(jwt), id);
    }

    @PutMapping("/{id}")
    public PostResponse update(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody PostRequest request) {
        return service.update(AuthUtils.userId(jwt), id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(AuthUtils.userId(jwt), id);
    }

    @PostMapping("/{id}/schedule")
    @Operation(summary = "Schedule or reschedule; checks the platform's limits first")
    public PostResponse schedule(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody ScheduleRequest request) {
        return service.schedule(AuthUtils.userId(jwt), id, request.scheduledAt());
    }

    @PostMapping("/{id}/unschedule")
    public PostResponse unschedule(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.unschedule(AuthUtils.userId(jwt), id);
    }

    @PostMapping("/{id}/publish-now")
    @Operation(summary = "Publish a Bluesky post immediately")
    public PostResponse publishNow(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        Long user = AuthUtils.userId(jwt);
        publisher.publishNow(user, id);
        return service.get(user, id);
    }

    @PostMapping("/{id}/mark-published")
    @Operation(summary = "Record that a manually posted item went out (optionally with its link)")
    public PostResponse markPublished(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody MarkPublishedRequest request) {
        return service.markPublished(AuthUtils.userId(jwt), id, request);
    }

    @PostMapping("/{id}/duplicate")
    @ResponseStatus(HttpStatus.CREATED)
    public PostResponse duplicate(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.duplicate(AuthUtils.userId(jwt), id);
    }

    @GetMapping("/{id}/metrics")
    @Operation(summary = "Engagement history of one post")
    public List<Metrics> metrics(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        return service.metricsHistory(AuthUtils.userId(jwt), id);
    }

    @PostMapping("/{id}/metrics")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Enter numbers by hand (platforms other than Bluesky)")
    public Metrics addMetrics(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody MetricsRequest request) {
        return service.addMetrics(AuthUtils.userId(jwt), id, request);
    }
}
