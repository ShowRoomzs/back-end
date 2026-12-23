package showroomz.domain.product.repository;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import showroomz.domain.market.entity.Market;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.type.ProductDisplayStatus;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product>, ProductRepositoryCustom {
    Optional<Product> findByProductId(Long productId);
    Optional<Product> findByProductNumber(String productNumber);

    List<Product> findByProductIdIn(Collection<Long> productIds);

    @Query("SELECT p FROM Product p JOIN FETCH p.market m JOIN FETCH m.seller WHERE p.productId = :productId")
    Optional<Product> findByProductIdWithMarketAndSeller(@Param("productId") Long productId);

    @Query("SELECT p FROM Product p WHERE p.productId IN :productIds AND p.market.seller.id = :sellerId")
    List<Product> findAllByProductIdsAndSellerId(@Param("productIds") Collection<Long> productIds, @Param("sellerId") Long sellerId);

    /**
     * C7 상품 상세용 단건 조회.
     * 판매자 정보 탭이 셀러의 사업자 정보를 쓰므로 market과 seller까지 함께 가져온다.
     */
    @Query("SELECT DISTINCT p FROM Product p " +
           "LEFT JOIN FETCH p.market m " +
           "LEFT JOIN FETCH m.seller " +
           "LEFT JOIN FETCH p.category " +
           "LEFT JOIN FETCH p.productImages " +
           "WHERE p.productId = :productId")
    Optional<Product> findDetailByProductId(@Param("productId") Long productId);
    
    // 특정 마켓의 상품만 조회
    Page<Product> findByMarket_Id(Long marketId, Pageable pageable);

    /** 마켓 상태 변경 때 진열 상태를 함께 바꿀 상품 — 삭제한 상품은 마켓이 다시 활성화돼도 되살아나지 않게 뺀다. */
    @Query("SELECT p FROM Product p WHERE p.market = :market AND p.deletedAt IS NULL")
    List<Product> findAllByMarket(@Param("market") Market market);

    /** 등록 상품 수 — 삭제한 상품은 세지 않는다. */
    @Query("SELECT COUNT(p) FROM Product p WHERE p.market.id = :marketId AND p.deletedAt IS NULL")
    long countByMarket_Id(@Param("marketId") Long marketId);

    // 검색어로 상품 검색 (상품명, 상품번호, 판매자코드)
    @Query("SELECT p FROM Product p WHERE p.market.id = :marketId " +
           "AND (p.name LIKE %:searchTerm% OR p.productNumber LIKE %:searchTerm% OR p.sellerProductCode LIKE %:searchTerm%)")
    Page<Product> findByMarketIdAndSearchTerm(@Param("marketId") Long marketId, @Param("searchTerm") String searchTerm, Pageable pageable);
    
    // 카테고리로 필터링
    @Query("SELECT p FROM Product p WHERE p.market.id = :marketId AND p.category.categoryId = :categoryId")
    Page<Product> findByMarketIdAndCategoryId(@Param("marketId") Long marketId, @Param("categoryId") Long categoryId, Pageable pageable);
    
    // 등록일 범위로 필터링
    @Query("SELECT p FROM Product p WHERE p.market.id = :marketId " +
           "AND p.createdAt >= :startDate AND p.createdAt <= :endDate")
    Page<Product> findByMarketIdAndCreatedAtBetween(@Param("marketId") Long marketId, 
                                                    @Param("startDate") Instant startDate, 
                                                    @Param("endDate") Instant endDate, 
                                                    Pageable pageable);
    
    /** 삭제하지 않은 상품이 아직 쓰는 옛 카테고리(64 설계서 2-2). */
    @Query("SELECT DISTINCT p.category.categoryId FROM Product p WHERE p.category.legacy = true AND p.deletedAt IS NULL")
    List<Long> findLegacyCategoryIdsInUse();

    /** 운영팀의 카테고리 옮기기 — 고시 양식 · 칸은 건드리지 않는다. */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE Product p SET p.category = :target WHERE p.category = :source")
    int moveCategory(@Param("source") showroomz.domain.category.entity.Category source,
                     @Param("target") showroomz.domain.category.entity.Category target);

    // 특정 카테고리를 사용하는 상품 조회
    @Query("SELECT p FROM Product p WHERE p.category.categoryId = :categoryId")
    List<Product> findByCategory_CategoryId(@Param("categoryId") Long categoryId);
    
    // Market별 상품 조회 (페이징, 필터링, 검색 포함)
    // 품절 상태는 variants의 stock 합계를 기반으로 계산
    // categoryIds는 상위 카테고리를 포함한 모든 하위 카테고리 ID 리스트
    // displayStatus가 null이면 전체 조회
    @Query("SELECT DISTINCT p FROM Product p " +
           "LEFT JOIN p.variants v " +
           "WHERE p.market.id = :marketId " +
           "AND (:categoryIds IS NULL OR p.category.categoryId IN :categoryIds) " +
           "AND (:displayStatus IS NULL OR p.displayStatus = :displayStatus) " +
           "AND (p.isOutOfStockForced = true OR " +
           "     (:stockStatus = 'ALL') OR " +
           "     (:stockStatus = 'OUT_OF_STOCK' AND (p.isOutOfStockForced = true OR " +
           "          (SELECT COALESCE(SUM(v2.stock), 0) FROM ProductVariant v2 WHERE v2.product = p) = 0)) OR " +
           "     (:stockStatus = 'IN_STOCK' AND p.isOutOfStockForced = false AND " +
           "          (SELECT COALESCE(SUM(v2.stock), 0) FROM ProductVariant v2 WHERE v2.product = p) > 0)) " +
           "AND (:keyword IS NULL OR :keyword = '' OR " +
           "     (:keywordType = 'productNumber' AND p.productNumber LIKE %:keyword%) OR " +
           "     (:keywordType = 'sellerProductCode' AND p.sellerProductCode LIKE %:keyword%) OR " +
           "     (:keywordType = 'name' AND p.name LIKE %:keyword%) OR " +
           "     (:keywordType IS NULL AND (p.productNumber LIKE %:keyword% OR p.sellerProductCode LIKE %:keyword% OR p.name LIKE %:keyword%)))")
    Page<Product> findByMarketIdWithFilters(
            @Param("marketId") Long marketId,
            @Param("categoryIds") List<Long> categoryIds,
            @Param("displayStatus") ProductDisplayStatus displayStatus,
            @Param("stockStatus") String stockStatus,
            @Param("keyword") String keyword,
            @Param("keywordType") String keywordType,
            Pageable pageable
    );

    /**
     * 마켓별 대표 상품 3개 조회
     * - isRecommended=true 우선, 그 다음 최신순
     * - displayStatus=DISPLAY인 상품만
     * - 카테고리 필터링 지원
     */
    @Query("SELECT p FROM Product p " +
           "LEFT JOIN FETCH p.productImages " +
           "LEFT JOIN FETCH p.category " +
           "WHERE p.market.id = :marketId " +
           "AND p.displayStatus = :displayStatus " +
           "AND (:categoryIds IS NULL OR p.category.categoryId IN :categoryIds) " +
           "ORDER BY p.isRecommended DESC, p.createdAt DESC")
    List<Product> findTop3RepresentativeProductsByMarket(
            @Param("marketId") Long marketId,
            @Param("categoryIds") List<Long> categoryIds,
            @Param("displayStatus") ProductDisplayStatus displayStatus,
            Pageable pageable
    );

    /**
     * 여러 마켓의 전시 중인 상품 일괄 조회 (Batch Fetching)
     * - displayStatus=DISPLAY인 상품만
     * - 마켓별 정렬: isRecommended DESC, createdAt DESC
     * - Market JOIN FETCH로 N+1 방지
     */
    @Query("SELECT p FROM Product p JOIN FETCH p.market " +
           "WHERE p.market.id IN :marketIds AND p.displayStatus = :displayStatus " +
           "ORDER BY p.market.id, p.isRecommended DESC, p.createdAt DESC")
    List<Product> findByMarketIdInAndDisplayStatus(
            @Param("marketIds") List<Long> marketIds,
            @Param("displayStatus") ProductDisplayStatus displayStatus
    );

    /**
     * 팔로우한 쇼룸이 진행 중인 공구 상품 (C8 장바구니 하단 "팔로우한 쇼룸의 공구").
     *
     * <p>"쇼룸의 공구"는 <b>연결(CONNECTED)된 브랜드의 진열 중 상품 가운데 공구 진행중(IN_PROGRESS)</b>으로
     * 판별한다. 아바타 링({@code findCreatorIdsWithOngoingGroupBuy})은 공구 게시물 기준으로 바뀌었고
     * (공구 게시물 설계 4-5), 이 쿼리는 그 설계 범위 밖이라 옛 기준 그대로다.
     *
     * <p>{@code excludedProductIds}로 이미 담아 둔 상품을 뺀다. 장바구니에 있는 상품을 그 아래에서
     * 다시 권하면 목록을 두 번 읽게 만든다.
     */
    @Query("SELECT DISTINCT p FROM Product p JOIN FETCH p.market m " +
           "WHERE EXISTS (SELECT c.id FROM Connection c " +
           "              WHERE c.market = m " +
           "              AND c.creator.id IN :creatorIds " +
           "              AND c.status = showroomz.domain.connection.type.ConnectionStatus.CONNECTED) " +
           "AND p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.DISPLAY " +
           "AND p.groupBuyStatus = showroomz.domain.product.type.ProductGroupBuyStatus.IN_PROGRESS " +
           "AND p.productId NOT IN :excludedProductIds " +
           "ORDER BY p.isRecommended DESC, p.createdAt DESC")
    List<Product> findOngoingGroupBuyProductsOfShowrooms(
            @Param("creatorIds") Collection<Long> creatorIds,
            @Param("excludedProductIds") Collection<Long> excludedProductIds,
            Pageable pageable
    );

    /**
     * 계약 작성 폼의 「상품」 드롭다운(설계서 4-1) — 진열 상품 <b>전량</b>이 정가와 함께 필요하다.
     * 페이징·필터가 붙은 상품 목록 API와 쓰임이 다르다.
     */
    @Query("SELECT p FROM Product p WHERE p.market.id = :marketId " +
           "AND p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.DISPLAY " +
           "ORDER BY p.name ASC")
    List<Product> findDisplayedByMarketId(@Param("marketId") Long marketId);

    /**
     * 공구 모듈의 상품 공구 상태 동기화(공구 설계서 1-11). 값이 같은 행은 건드리지 않는다.
     * clearAutomatically는 쓰지 않는다 — 호출자가 붙들고 있는 공구·계약 엔티티가 준영속으로 떨어진다.
     */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE Product p SET p.groupBuyStatus = :status " +
           "WHERE p.productId IN :productIds AND p.groupBuyStatus <> :status")
    int updateGroupBuyStatus(@Param("productIds") Collection<Long> productIds,
                             @Param("status") showroomz.domain.product.type.ProductGroupBuyStatus status);

    // ------------------------------------------------------------------ 어드민 브랜드 상세(52 설계서 2-4 · 4-3)

    /** 판매중 — 진열 중 ∧ 품절 아님(강제 품절 아님 ∧ 옵션 재고 합 > 0). 품절식은 판매자 목록 필터와 같다. */
    @Query("SELECT COUNT(p) FROM Product p WHERE p.market.id = :marketId "
            + "AND p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.DISPLAY "
            + "AND p.isOutOfStockForced = false "
            + "AND (SELECT COALESCE(SUM(v.stock), 0) FROM ProductVariant v WHERE v.product = p) > 0")
    long countSellingByMarket(@Param("marketId") Long marketId);

    /** 품절 — 진열 중 ∧ (강제 품절 ∨ 옵션 재고 합 0). */
    @Query("SELECT COUNT(p) FROM Product p WHERE p.market.id = :marketId "
            + "AND p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.DISPLAY "
            + "AND (p.isOutOfStockForced = true "
            + "     OR (SELECT COALESCE(SUM(v.stock), 0) FROM ProductVariant v WHERE v.product = p) = 0)")
    long countSoldOutByMarket(@Param("marketId") Long marketId);

    /** 탈퇴 승인 — 상품 전건 미진열(§51-5 「상품 · 공구 게시물 비공개」). 정지는 숨기지 않는다(판매 유지). */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true)
    @Query("UPDATE Product p SET p.displayStatus = showroomz.domain.product.type.ProductDisplayStatus.HIDDEN "
            + "WHERE p.market.id = :marketId "
            + "AND p.displayStatus <> showroomz.domain.product.type.ProductDisplayStatus.HIDDEN")
    int hideAllByMarket(@Param("marketId") Long marketId);

}

