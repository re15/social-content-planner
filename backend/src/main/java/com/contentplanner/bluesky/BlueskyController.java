package com.contentplanner.bluesky;

import com.contentplanner.auth.AuthUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/integrations/bluesky")
@Tag(name = "Bluesky")
public class BlueskyController {

    private final BlueskyService service;

    public BlueskyController(BlueskyService service) {
        this.service = service;
    }

    public record ConnectRequest(@NotBlank @Size(max = 255) String handle, @NotBlank @Size(max = 64) String appPassword) {
    }

    @GetMapping
    public BlueskyService.Status status(@AuthenticationPrincipal Jwt jwt) {
        return service.status(AuthUtils.userId(jwt));
    }

    @PostMapping
    @Operation(summary = "Connect with a handle and an app password (the password is not stored)")
    public BlueskyService.Status connect(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody ConnectRequest request) {
        return service.connect(AuthUtils.userId(jwt), request.handle(), request.appPassword());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@AuthenticationPrincipal Jwt jwt) {
        service.disconnect(AuthUtils.userId(jwt));
    }
}
