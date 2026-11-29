package com.back.coffeeprod.domain.review.service;

import com.back.coffeeprod.domain.member.entity.MemberStatus;
import com.back.coffeeprod.domain.review.dto.ReviewDto;
import com.back.coffeeprod.domain.review.entity.Review;
import com.back.coffeeprod.domain.review.entity.ReviewImage;
import com.back.coffeeprod.domain.review.repository.ReviewImageRepository;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import com.back.coffeeprod.global.media.ImageKind;
import com.back.coffeeprod.global.media.ImageObjects;
import com.back.coffeeprod.global.media.ImageTransformer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ReviewImages {
    private static final int MAX_IMAGES = 3;

    private final ReviewImageRepository repository;
    private final ImageObjects objects;
    private final ImageTransformer transformer;

    public byte[] read(long reviewId, long imageId) {
        String key = visibleKey(reviewId, imageId);
        byte[] jpeg;
        try {
            jpeg = objects.read(ImageKind.REVIEW, key);
        } catch (CustomException e) {
            // 숨김·삭제와 객체 읽기가 겹치면 공개 범위를 다시 확인한다.
            visibleKey(reviewId, imageId);
            throw e;
        }
        visibleKey(reviewId, imageId);
        return jpeg;
    }

    List<String> stage(List<MultipartFile> files) {
        if (files.size() > MAX_IMAGES) {
            throw new CustomException(ErrorCode.REVIEW_IMAGE_LIMIT);
        }
        var bytes = files.stream().map(file -> transformer.toJpeg(file, ImageKind.REVIEW)).toList();
        return objects.stage(ImageKind.REVIEW, bytes);
    }

    void validateChange(long reviewId, List<Long> removedIds, int newCount) {
        validateChange(repository.findByReviewIdOrderById(reviewId), removedIds, newCount);
    }

    List<ReviewDto.ImageResponse> apply(Review review, List<Long> removedIds, List<String> newKeys) {
        var current = repository.findByReviewIdOrderById(review.getId());
        var removed = validateChange(current, removedIds, newKeys.size());
        var kept = new ArrayList<ReviewDto.ImageResponse>();
        for (var image : current) {
            if (removed.contains(image.getId())) {
                remove(image);
            } else {
                kept.add(dto(image));
            }
        }
        for (var key : newKeys) {
            objects.publish(key);
            kept.add(dto(repository.save(new ReviewImage(review, key))));
        }
        return List.copyOf(kept);
    }

    Map<Long, List<ReviewDto.ImageResponse>> byReviewIds(Collection<Long> reviewIds) {
        if (reviewIds.isEmpty()) {
            return Map.of();
        }
        var found = new HashMap<Long, List<ReviewDto.ImageResponse>>();
        for (var image : repository.findByReviewIdInOrderById(reviewIds)) {
            found.computeIfAbsent(image.getReview().getId(), key -> new ArrayList<>()).add(dto(image));
        }
        return found;
    }

    void removeForReview(long reviewId) {
        repository.findByReviewIdOrderById(reviewId).forEach(this::remove);
    }

    ReviewDto.Response response(Review review, List<ReviewDto.ImageResponse> attachments) {
        var author = review.getMember();
        String avatar = author.getStatus() == MemberStatus.WITHDRAWN
                ? null : objects.publicUrl(ImageKind.PROFILE, author.getProfileImageKey());
        return new ReviewDto.Response(review, attachments, avatar);
    }

    private HashSet<Long> validateChange(List<ReviewImage> current, List<Long> removedIds, int newCount) {
        var removed = new HashSet<>(removedIds);
        int matches = 0;
        for (var image : current) {
            if (removed.contains(image.getId())) {
                matches++;
            }
        }
        if (matches != removedIds.size()) {
            throw new CustomException(ErrorCode.REVIEW_IMAGE_INVALID_REMOVAL);
        }
        if (newCount > MAX_IMAGES || current.size() - matches + newCount > MAX_IMAGES) {
            throw new CustomException(ErrorCode.REVIEW_IMAGE_LIMIT);
        }
        return removed;
    }

    private void remove(ReviewImage image) {
        objects.retire(image.getObjectKey());
        repository.delete(image);
    }

    private String visibleKey(long reviewId, long imageId) {
        return repository.findVisibleKey(reviewId, imageId).orElseThrow(() -> new CustomException(ErrorCode.IMAGE_NOT_FOUND));
    }

    private ReviewDto.ImageResponse dto(ReviewImage image) {
        long id = image.getId();
        String url = objects.publicUrl(ImageKind.REVIEW, image.getObjectKey());
        if (url == null) {
            url = "/api/v1/reviews/" + image.getReview().getId() + "/images/" + id;
        }
        return new ReviewDto.ImageResponse(id, url);
    }
}
