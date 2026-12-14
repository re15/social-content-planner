package com.contentplanner.post;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostRepository extends JpaRepository<Post, Long>, JpaSpecificationExecutor<Post> {

    Optional<Post> findByIdAndOwnerId(Long id, Long ownerId);

    @Query("SELECT DISTINCT p.category FROM Post p WHERE p.ownerId = :owner AND p.category IS NOT NULL ORDER BY p.category")
    List<String> categories(@Param("owner") Long ownerId);
}
