package com.back.coffeeprod.domain.review.dto;

import com.back.coffeeprod.domain.review.entity.Review;
import com.back.coffeeprod.global.common.time.BusinessTime;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.List;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public class ReviewDto {

    @Getter
    @NoArgsConstructor
    public static class Request {
        @Min(1)
        @Max(5)
        private int rating;

        @NotBlank
        @Size(max = 1000)
        private String content;
    }

    public record ImageUpdateRequest(@Min(1) @Max(5) int rating, @NotBlank @Size(max = 1000) String content,
                                     @Size(max = 3) List<@NotNull @Positive Long> removedImageIds) {
        public ImageUpdateRequest {
            removedImageIds = removedImageIds == null ? List.of() : removedImageIds;
        }
    }

    public record ImageResponse(long id, String url) {
    }

    @Getter
    public static class Response {
        private final Long id;
        private final String nickname;
        private final int rating;
        private final String content;
        private final OffsetDateTime createdAt;

        private final List<ImageResponse> images;
        private final String authorAvatarUrl;

        public Response(Review review, List<ImageResponse> images, String authorAvatarUrl) {
            this.images = List.copyOf(images);
            this.authorAvatarUrl = authorAvatarUrl;
            this.id = review.getId();
            this.nickname = review.getMember().getNickname();
            this.rating = review.getRating();
            this.content = review.getContent();
            this.createdAt = BusinessTime.toSeoul(review.getCreatedAt());
        }
    }
}
