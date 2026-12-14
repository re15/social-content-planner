package com.contentplanner.media;

import com.contentplanner.common.BadRequestException;
import com.contentplanner.common.ConflictException;
import com.contentplanner.common.NotFoundException;
import com.contentplanner.media.MediaDtos.MediaResponse;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class MediaService {

    static final long MAX_IMAGE_BYTES = 10L * 1024 * 1024;
    static final long MAX_VIDEO_BYTES = 25L * 1024 * 1024;
    private static final Logger log = LoggerFactory.getLogger(MediaService.class);

    private final MediaRepository media;
    private final StorageService storage;
    private final MediaUrlSigner signer;

    public MediaService(MediaRepository media, StorageService storage, MediaUrlSigner signer) {
        this.media = media;
        this.storage = storage;
        this.signer = signer;
    }

    @Transactional
    public MediaResponse upload(Long ownerId, String originalName, byte[] bytes, String altText) {
        if (bytes.length == 0) {
            throw new BadRequestException("The file is empty");
        }
        FileType type = FileType.detect(bytes).orElseThrow(() ->
                new BadRequestException("Unsupported file. Upload a JPEG, PNG, GIF or WebP image, or an MP4 or MOV video."));
        long limit = type.kind == MediaKind.IMAGE ? MAX_IMAGE_BYTES : MAX_VIDEO_BYTES;
        if (bytes.length > limit) {
            throw new BadRequestException((type.kind == MediaKind.IMAGE ? "Images" : "Videos") + " can be at most "
                    + limit / (1024 * 1024) + " MB");
        }
        MediaAsset asset = new MediaAsset();
        asset.setOwnerId(ownerId);
        asset.setFileName(cleanName(originalName, type));
        asset.setContentType(type.contentType);
        asset.setKind(type.kind);
        asset.setSizeBytes(bytes.length);
        asset.setAltText(altText == null || altText.isBlank() ? null : altText.trim());
        asset.setStorageKey("users/" + ownerId + "/" + UUID.randomUUID() + "." + type.extension);
        if (type.kind == MediaKind.IMAGE) {
            int[] size = dimensions(bytes);
            if (size != null) {
                asset.setWidth(size[0]);
                asset.setHeight(size[1]);
            } else if (type != FileType.WEBP) {
                throw new BadRequestException("The image could not be read; it may be damaged");
            }
        }
        storage.put(asset.getStorageKey(), bytes, type.contentType);
        // If the database insert fails, don't leave an orphaned file behind.
        String key = asset.getStorageKey();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) {
                        safeDelete(key);
                    }
                }
            });
        }
        media.save(asset);
        log.info("Stored media id={} type={} bytes={} in {}", asset.getId(), type, bytes.length, storage.name());
        return map(asset, 0);
    }

    @Transactional(readOnly = true)
    public List<MediaResponse> list(Long ownerId) {
        return media.findByOwnerIdOrderByCreatedAtDesc(ownerId).stream()
                .map(m -> map(m, media.usageCount(m.getId()))).toList();
    }

    @Transactional
    public MediaResponse updateAltText(Long ownerId, Long id, String altText) {
        MediaAsset asset = find(ownerId, id);
        asset.setAltText(altText == null || altText.isBlank() ? null : altText.trim());
        return map(asset, media.usageCount(id));
    }

    @Transactional
    public void delete(Long ownerId, Long id) {
        MediaAsset asset = find(ownerId, id);
        long used = media.usageCount(id);
        if (used > 0) {
            throw new ConflictException("This file is used in " + used + " post" + (used == 1 ? "" : "s")
                    + ". Remove it from them first.");
        }
        media.delete(asset);
        String key = asset.getStorageKey();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                safeDelete(key);
            }
        });
    }

    public record Content(MediaAsset asset, InputStream stream) {
    }

    @Transactional(readOnly = true)
    public Content content(Long id) {
        MediaAsset asset = media.findById(id).orElseThrow(() -> new NotFoundException("File not found"));
        return new Content(asset, storage.get(asset.getStorageKey()));
    }

    public byte[] bytes(MediaAsset asset) {
        try (InputStream in = storage.get(asset.getStorageKey())) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new IllegalStateException("Could not read media " + asset.getId(), e);
        }
    }

    public MediaAsset find(Long ownerId, Long id) {
        return media.findByIdAndOwnerId(id, ownerId).orElseThrow(() -> new NotFoundException("Media " + id + " not found"));
    }

    public MediaResponse map(MediaAsset m, long usedIn) {
        return new MediaResponse(m.getId(), m.getFileName(), m.getContentType(), m.getKind(), m.getSizeBytes(),
                m.getWidth(), m.getHeight(), m.getAltText(), signer.url(m.getId()), usedIn, m.getCreatedAt());
    }

    private void safeDelete(String key) {
        try {
            storage.delete(key);
        } catch (RuntimeException e) {
            log.warn("Could not delete stored file {}: {}", key, e.getMessage());
        }
    }

    static int[] dimensions(byte[] bytes) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            return image == null ? null : new int[] {image.getWidth(), image.getHeight()};
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    static String cleanName(String name, FileType type) {
        String base = name == null || name.isBlank() ? "upload" : name.replaceAll("^.*[\\\\/]", "");
        base = base.replaceAll("[^\\p{L}\\p{N}._ -]", "_").trim();
        if (base.length() > 200) {
            base = base.substring(0, 200);
        }
        return base.isEmpty() ? "upload." + type.extension : base;
    }
}
