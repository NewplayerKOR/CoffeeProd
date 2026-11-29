package com.back.coffeeprod.domain.review.repository;

import com.back.coffeeprod.domain.review.entity.ReviewImage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ReviewImageRepository extends JpaRepository<ReviewImage, Long> {
    List<ReviewImage> findByReviewIdOrderById(long reviewId);
    List<ReviewImage> findByReviewIdInOrderById(Collection<Long> reviewIds);
    List<ReviewImage> findByReviewMemberIdOrderById(long memberId);

    @Query("""
            select i.objectKey from ReviewImage i
            where i.id = :imageId and i.review.id = :reviewId
              and i.review.product.status <> 'HIDDEN' and i.review.member.status <> 'WITHDRAWN'
            """)
    Optional<String> findVisibleKey(@Param("reviewId") long reviewId, @Param("imageId") long imageId);
}
