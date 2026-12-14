package com.contentplanner.media;

import com.contentplanner.auth.AuthUtils;
import com.contentplanner.common.NotFoundException;
import com.contentplanner.media.MediaDtos.AltTextRequest;
import com.contentplanner.media.MediaDtos.MediaResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@Tag(name = "Media")
public class MediaController {

    private final MediaService service;
    private final MediaUrlSigner signer;

    public MediaController(MediaService service, MediaUrlSigner signer) {
        this.service = service;
        this.signer = signer;
    }

    @PostMapping(value = "/api/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload an image (JPEG/PNG/GIF/WebP, 10 MB) or video (MP4/MOV, 25 MB)")
    public MediaResponse upload(@AuthenticationPrincipal Jwt jwt, @RequestPart("file") MultipartFile file,
            @RequestParam(required = false) String altText) throws IOException {
        return service.upload(AuthUtils.userId(jwt), file.getOriginalFilename(), file.getBytes(), altText);
    }

    @GetMapping("/api/media")
    @Operation(summary = "Your media library, newest first, with how many posts use each file")
    public List<MediaResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return service.list(AuthUtils.userId(jwt));
    }

    @PatchMapping("/api/media/{id}")
    @Operation(summary = "Set the alt text (used as the image description on Bluesky)")
    public MediaResponse altText(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id,
            @Valid @RequestBody AltTextRequest request) {
        return service.updateAltText(AuthUtils.userId(jwt), id, request.altText());
    }

    @DeleteMapping("/api/media/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a file that no post uses")
    public void delete(@AuthenticationPrincipal Jwt jwt, @PathVariable Long id) {
        service.delete(AuthUtils.userId(jwt), id);
    }

    @GetMapping("/api/public/media/{id}")
    @Operation(summary = "File content via a signed, expiring URL (for <img> and <video> tags)")
    public ResponseEntity<InputStreamResource> content(@PathVariable long id, @RequestParam long exp,
            @RequestParam String sig) {
        if (!signer.verify(id, exp, sig)) {
            throw new NotFoundException("File not found or link expired");
        }
        MediaService.Content content = service.content(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.asset().getContentType()))
                .contentLength(content.asset().getSizeBytes())
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(new InputStreamResource(content.stream()));
    }
}
