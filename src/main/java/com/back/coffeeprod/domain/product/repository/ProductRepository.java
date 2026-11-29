package com.back.coffeeprod.domain.product.repository;

import com.back.coffeeprod.domain.coffeeprofile.entity.BeanType;
import com.back.coffeeprod.domain.product.entity.Product;
import com.back.coffeeprod.domain.product.entity.ProductStatus;
import com.back.coffeeprod.domain.product.entity.RoastLevel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Product p where p.id = :id")
    Optional<Product> findLockedById(@org.springframework.data.repository.query.Param("id") Long id);


    // 상품 목록 조회 시 카테고리와 커피 프로필을 함께 조회함
    @EntityGraph(attributePaths = {"category", "coffeeProfile"})
    @Query("""
            SELECT p
            FROM Product p
            LEFT JOIN p.coffeeProfile coffeeProfile
            LEFT JOIN coffeeProfile.processingMethod processingMethod
            WHERE (:categoryId IS NULL OR p.category.id = :categoryId)
            AND (:coffeeProfileId IS NULL OR coffeeProfile.id = :coffeeProfileId)
            AND (:processingMethodId IS NULL OR processingMethod.id = :processingMethodId)
            AND (:beanType IS NULL OR coffeeProfile.beanType = :beanType)
            AND (:decaf IS NULL OR coffeeProfile.decaf = :decaf)
            AND (:roastLevel IS NULL OR p.roastLevel = :roastLevel)
            AND (:status IS NULL OR p.status = :status)
            AND (:keyword IS NULL OR p.name LIKE %:keyword%)
            """)
    Page<Product> findAllWithFilters(
            @Param("categoryId") Long categoryId,
            @Param("coffeeProfileId") Long coffeeProfileId,
            @Param("processingMethodId") Long processingMethodId,
            @Param("beanType") BeanType beanType,
            @Param("decaf") Boolean decaf,
            @Param("roastLevel") RoastLevel roastLevel,
            @Param("status") ProductStatus status,
            @Param("keyword") String keyword,
            Pageable pageable
    );

    // 상품 상세 응답에 필요한 연관 데이터를 함께 조회함
    @EntityGraph(attributePaths = {
            "category",
            "coffeeProfile",
            "coffeeProfile.processingMethod"
    })
    @Query("""
            SELECT p
            FROM Product p
            WHERE p.id = :productId
            """)
    Optional<Product> findDetailById(@Param("productId") Long productId);

    // 전체 추천 후보에서는 점수 계산과 정렬에 필요한 값만 조회함
    @Query("""
            SELECT new com.back.coffeeprod.domain.product.repository.RecommendationCandidateRow(
                p.id, p.price, coffeeProfile.roastLevel, coffeeProfile.beanType,
                processingMethod.id, coffeeProfile.acidity, coffeeProfile.body,
                coffeeProfile.sweetness, coffeeProfile.aroma
            )
            FROM Product p
            JOIN p.coffeeProfile coffeeProfile
            LEFT JOIN coffeeProfile.processingMethod processingMethod
            WHERE p.status = :status
            AND p.stockQuantity > 0
            AND (:decaf IS NULL OR coffeeProfile.decaf = :decaf)
            """)
    List<RecommendationCandidateRow> findRecommendationCandidates(
            @Param("status") ProductStatus status,
            @Param("decaf") Boolean decaf
    );

    // 선정된 상품만 응답에 필요한 단일 연관과 함께 읽음
    @EntityGraph(attributePaths = {"category", "coffeeProfile", "coffeeProfile.processingMethod"})
    @Query("SELECT p FROM Product p WHERE p.id IN :productIds")
    List<Product> findRecommendationDetailsByIdIn(@Param("productIds") List<Long> productIds);

    // AI 후보는 DB에서 최대 20개만 읽고 자유 형식 상품 설명을 외부에 보내지 않는다.
    @EntityGraph(attributePaths = {"coffeeProfile"})
    @Query("""
            SELECT p FROM Product p JOIN p.coffeeProfile c
            WHERE p.status = com.back.coffeeprod.domain.product.entity.ProductStatus.ON_SALE
              AND p.stockQuantity > 0
              AND (:decafRequired = false OR c.decaf = true)
            ORDER BY p.id
            """)
    List<Product> findAiCandidates(@Param("decafRequired") boolean decafRequired, Pageable pageable);

    @Query("""
            SELECT new com.back.coffeeprod.domain.product.repository.AiAvailableProductRow(
                p.id, p.name, p.price, p.stockQuantity, p.weightGrams, p.roastLevel,
                c.decaf, c.acidity, c.body, c.sweetness, c.aroma
            )
            FROM Product p JOIN p.coffeeProfile c
            WHERE p.id IN :ids
              AND p.status = com.back.coffeeprod.domain.product.entity.ProductStatus.ON_SALE
              AND p.stockQuantity > 0
              AND (:decafRequired = false OR c.decaf = true)
            """)
    List<AiAvailableProductRow> findAiAvailable(
            @Param("ids") List<Long> ids,
            @Param("decafRequired") boolean decafRequired
    );

    // 특정 카테고리에 연결된 상품 존재 여부를 확인함
    boolean existsByCategoryId(Long categoryId);

    // SKU 중복 여부를 확인함
    boolean existsBySku(String sku);

    // 수정 대상 외 SKU 중복 여부를 확인함
    boolean existsBySkuAndIdNot(String sku, Long productId);

    @Modifying(flushAutomatically = true)
    @Query("update Product p set p.stockQuantity = p.stockQuantity + :quantity where p.id = :id and p.stockQuantity <= 2147483647 - :quantity")
    int increaseStock(@Param("id") Long id, @Param("quantity") int quantity);

    // 재고를 조건부로 차감함
    @Modifying(flushAutomatically = true)
    @Query("""
            UPDATE Product p
            SET p.stockQuantity = p.stockQuantity - :quantity
            WHERE p.id = :productId
            AND p.stockQuantity >= :quantity
            """)
    int decreaseStockIfEnough(
            @Param("productId") Long productId,
            @Param("quantity") int quantity
    );
}
