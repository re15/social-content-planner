package com.contentplanner.metrics;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MetricSnapshotRepository extends JpaRepository<MetricSnapshot, Long> {

    List<MetricSnapshot> findByPostIdOrderByCapturedAtAsc(Long postId);

    Optional<MetricSnapshot> findFirstByPostIdOrderByCapturedAtDescIdDesc(Long postId);

    /** Latest snapshot per post (Postgres DISTINCT ON). */
    @Query(value = "SELECT DISTINCT ON (post_id) * FROM metric_snapshots WHERE post_id IN (:ids) "
            + "ORDER BY post_id, captured_at DESC, id DESC", nativeQuery = true)
    List<MetricSnapshot> latestFor(@Param("ids") Collection<Long> postIds);
}
