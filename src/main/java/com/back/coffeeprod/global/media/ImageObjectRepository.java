package com.back.coffeeprod.global.media;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

interface ImageObjectRepository extends JpaRepository<ImageObject, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from ImageObject i where i.key = :key")
    Optional<ImageObject> lock(@Param("key") String key);

    @Query("""
            select (count(i) > 0) from ImageObject i
            where i.key = :key and (
                exists (select 1 from Member m where m.profileImageKey = i.key)
                or exists (select 1 from ReviewImage r where r.objectKey = i.key)
            )
            """)
    boolean isReferenced(@Param("key") String key);

    @Query("""
            select i.key from ImageObject i
            where i.kind = :kind and i.cleanupAt <= :now
            order by i.cleanupAt, i.key
            """)
    List<String> due(@Param("kind") ImageKind kind, @Param("now") Instant now, Pageable limit);
}
