package com.back.coffeeprod.domain.review.service;

import com.back.coffeeprod.domain.member.service.MemberService;
import com.back.coffeeprod.domain.order.repository.OrderRepository;
import com.back.coffeeprod.domain.product.entity.Product;
import com.back.coffeeprod.domain.product.entity.ProductStatus;
import com.back.coffeeprod.domain.product.repository.ProductRepository;
import com.back.coffeeprod.domain.review.dto.ReviewDto;
import com.back.coffeeprod.domain.review.entity.Review;
import com.back.coffeeprod.domain.review.repository.ReviewRepository;
import com.back.coffeeprod.global.exception.CustomException;
import com.back.coffeeprod.global.exception.ErrorCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@Service
public class ReviewService {
    private final ReviewRepository reviewRepository;
    private final OrderRepository orderRepository;
    private final ProductRepository productRepository;
    private final MemberService memberService;
    private final ReviewImages images;
    private final TransactionTemplate writes;

    public ReviewService(ReviewRepository reviewRepository, OrderRepository orderRepository,
                         ProductRepository productRepository, MemberService memberService,
                         ReviewImages images, PlatformTransactionManager manager) {
        this.reviewRepository = reviewRepository;
        this.orderRepository = orderRepository;
        this.productRepository = productRepository;
        this.memberService = memberService;
        this.images = images;
        this.writes = new TransactionTemplate(manager);
    }

    @Transactional(readOnly = true)
    public Page<ReviewDto.Response> getReviews(Long productId, Pageable pageable) {
        findVisibleProduct(productId);
        var page = reviewRepository.findByProductId(productId, pageable);
        var attachments = images.byReviewIds(page.stream().map(Review::getId).toList());
        return page.map(review -> new ReviewDto.Response(review, attachments.getOrDefault(review.getId(), List.of())));
    }

    public ReviewDto.Response create(Long memberId, Long productId, ReviewDto.Request request) {
        return create(memberId, productId, request, List.of());
    }

    public ReviewDto.Response create(Long memberId, Long productId, ReviewDto.Request request, List<MultipartFile> files) {
        if (!files.isEmpty()) {
            requirePurchase(memberId, productId);
        }
        var keys = images.stage(files);
        return writes.execute(status -> {
            var member = memberService.lockActiveForMedia(memberId);
            Product product = findVisibleProduct(productId);
            requirePurchase(memberId, productId);
            Review review = reviewRepository.save(new Review(member, product, request.getRating(), request.getContent()));
            return new ReviewDto.Response(review, images.apply(review, List.of(), keys));
        });
    }

    public ReviewDto.Response update(Long memberId, Long reviewId, ReviewDto.Request request) {
        return update(memberId, reviewId, request.getRating(), request.getContent(), List.of(), List.of());
    }

    public ReviewDto.Response update(Long memberId, Long reviewId, int rating, String content,
                                     List<Long> removedImageIds, List<MultipartFile> files) {
        if (!files.isEmpty() || !removedImageIds.isEmpty()) {
            // 사진을 처리하기 전에 권한과 요청을 검증하고 반영 시 잠금 아래 다시 확인한다.
            writes.executeWithoutResult(status -> {
                validateOwner(reviewRepository.findById(reviewId).orElseThrow(this::missingReview), memberId);
                images.validateChange(reviewId, removedImageIds, files.size());
            });
        }
        var keys = images.stage(files);
        return writes.execute(status -> {
            memberService.lockActiveForMedia(memberId);
            var review = lockedReview(reviewId, memberId);
            var attachments = images.apply(review, removedImageIds, keys);
            review.update(rating, content);
            return new ReviewDto.Response(review, attachments);
        });
    }

    @Transactional
    public void delete(Long memberId, Long reviewId) {
        memberService.lockActiveForMedia(memberId);
        var review = lockedReview(reviewId, memberId);
        images.removeForReview(reviewId);
        reviewRepository.delete(review);
    }

    private void requirePurchase(Long memberId, Long productId) {
        if (!orderRepository.existsPurchasedProduct(memberId, productId)) {
            throw new CustomException(ErrorCode.REVIEW_PURCHASE_REQUIRED);
        }
        if (reviewRepository.existsByMemberIdAndProductId(memberId, productId)) {
            throw new CustomException(ErrorCode.REVIEW_ALREADY_EXISTS);
        }
    }

    private Product findVisibleProduct(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new CustomException(ErrorCode.PRODUCT_NOT_FOUND));
        if (product.getStatus() == ProductStatus.HIDDEN) {
            throw new CustomException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        return product;
    }

    private Review lockedReview(Long reviewId, Long memberId) {
        var review = reviewRepository.findLockedById(reviewId).orElseThrow(this::missingReview);
        validateOwner(review, memberId);
        return review;
    }

    private CustomException missingReview() {
        return new CustomException(ErrorCode.REVIEW_NOT_FOUND);
    }

    private void validateOwner(Review review, Long memberId) {
        if (!review.getMember().getId().equals(memberId)) {
            throw new CustomException(ErrorCode.REVIEW_ACCESS_DENIED);
        }
    }
}
