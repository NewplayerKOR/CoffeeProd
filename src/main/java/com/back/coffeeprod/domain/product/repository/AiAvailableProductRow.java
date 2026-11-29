package com.back.coffeeprod.domain.product.repository;

import com.back.coffeeprod.domain.product.entity.RoastLevel;

// 응답을 만들 때 영속성 컨텍스트의 기존 엔티티 대신 DB의 현재 값을 읽는다.
public record AiAvailableProductRow(
        Long productId,
        String name,
        int price,
        int stockQuantity,
        int weightGrams,
        RoastLevel roastLevel,
        boolean decaf,
        short acidity,
        short body,
        short sweetness,
        short aroma
) {
}
