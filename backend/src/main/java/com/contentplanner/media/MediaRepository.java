package com.contentplanner.media;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MediaRepository extends JpaRepository<MediaAsset, Long> {

    Optional<MediaAsset> findByIdAndOwnerId(Long id, Long ownerId);

    List<MediaAsset> findByOwnerIdOrderByCreatedAtDesc(Long ownerId);

    List<MediaAsset> findByIdInAndOwnerId(List<Long> ids, Long ownerId);

    @Query(value = "SELECT count(*) FROM post_media WHERE media_id = :id", nativeQuery = true)
    long usageCount(@Param("id") Long mediaId);
}
