package showroomz.api.admin.product.service;

import showroomz.domain.message.service.MessageProductChannelGateway;
import showroomz.domain.common.AdminDuePolicy;
import java.time.LocalDateTime;
import showroomz.api.common.product.service.CategoryPaths;
import showroomz.api.common.product.service.ProductNoticeViews;
import showroomz.domain.product.type.WithdrawalRestrictionPolicy;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.service.NotificationCommand;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.product.DTO.AdminProductDto;
import showroomz.api.admin.product.DTO.AdminProductSearchCondition;
import showroomz.api.common.product.service.ProductProcessingHistoryService;
import showroomz.api.seller.product.DTO.ProductDto;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductImage;
import showroomz.domain.product.entity.ProductOption;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.domain.product.service.ProductDisplayPolicy;
import showroomz.domain.product.type.ProductDisplayStatus;
import showroomz.domain.product.type.ProductGroupBuyStatus;
import showroomz.domain.product.type.ProductHideReasonType;
import showroomz.domain.product.type.ProductListSortType;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class AdminProductService {

    /** 알림 본문 열 길이(notification.body). */
    private static final int NOTIFICATION_BODY_MAX = 500;

    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ProductProcessingHistoryService processingHistoryService;
    private final ProductHiddenSnapshotService hiddenSnapshotService;
    private final AdminDuePolicy duePolicy;
    private final NotificationPublisher notificationPublisher;
    private final MessageProductChannelGateway channelGateway;
    private final ProductDisplayPolicy displayPolicy;
    private final ProductNoticeViews noticeViews;

    /**
     * 관리자 상품 목록 조회 (전체 브랜드)
     */
    @Transactional(readOnly = true)
    public AdminProductDto.ProductListResponse getProductList(
            AdminProductSearchCondition condition,
            PagingRequest pagingRequest
    ) {
        Pageable pageable = pagingRequest.toPageable(Sort.unsorted());

        ProductDisplayStatus displayStatusFilter = condition != null ? condition.getDisplayStatus() : null;
        ProductGroupBuyStatus groupBuyStatusFilter = condition != null ? condition.getGroupBuyStatus() : null;
        String keyword = (condition != null && condition.getKeyword() != null && !condition.getKeyword().trim().isEmpty())
                ? condition.getKeyword().trim() : null;
        Long marketId = condition != null ? condition.getMarketId() : null;
        ProductListSortType sortType = condition != null && condition.getSortType() != null
                ? condition.getSortType()
                : ProductListSortType.CREATED_AT;

        Page<Product> productPage = productRepository.searchAdminProducts(
                displayStatusFilter,
                groupBuyStatusFilter,
                keyword,
                marketId,
                sortType,
                pageable
        );

        List<Long> productIds = productPage.getContent().stream()
                .map(Product::getProductId)
                .collect(Collectors.toList());
        Map<Long, Integer> stockSumMap = toStockSumMap(
                productIds.isEmpty() ? List.of() : productVariantRepository.sumStockByProductIds(productIds));

        List<AdminProductDto.ProductListItem> productList = productPage.getContent().stream()
                .map(product -> convertToProductListItem(
                        product,
                        stockSumMap.getOrDefault(product.getProductId(), 0)))
                .collect(Collectors.toList());

        AdminProductDto.DisplayStatusCounts displayStatusCounts = buildDisplayStatusCounts(
                groupBuyStatusFilter, keyword, marketId);
        AdminProductDto.GroupBuyStatusCounts groupBuyStatusCounts = buildGroupBuyStatusCounts(
                displayStatusFilter, keyword, marketId);

        return new AdminProductDto.ProductListResponse(
                productList, productPage, displayStatusCounts, groupBuyStatusCounts);
    }

    /**
     * 관리자 상품 상세 조회 (브랜드 개별 조회와 동일, 마켓 소유권 검증 없음)
     */
    @Transactional(readOnly = true)
    public ProductDto.ProductDetailResponse getProductById(Long productId) {
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        return convertToProductDetailResponse(product);
    }

    private ProductDto.ProductDetailResponse convertToProductDetailResponse(Product product) {
        String createdAtStr = product.getCreatedAt() != null
                ? product.getCreatedAt().toString()
                : null;

        String representativeImageUrl = product.getThumbnailUrl();

        List<String> coverImageUrls = product.getProductImages().stream()
                .filter(image -> image.getOrder() != null && image.getOrder() >= 1)
                .sorted(Comparator.comparing(ProductImage::getOrder))
                .map(ProductImage::getUrl)
                .collect(Collectors.toList());

        List<ProductDto.OptionGroupInfo> optionGroups = product.getOptionGroups().stream()
                .map(group -> {
                    List<ProductDto.OptionInfo> options = group.getOptions().stream()
                            .map(option -> ProductDto.OptionInfo.builder()
                                    .optionId(option.getOptionId())
                                    .name(option.getName())
                                    .price(option.getPrice())
                                    .build())
                            .collect(Collectors.toList());

                    return ProductDto.OptionGroupInfo.builder()
                            .optionGroupId(group.getOptionGroupId())
                            .name(group.getName())
                            .options(options)
                            .build();
                })
                .collect(Collectors.toList());

        List<ProductDto.VariantInfo> variants = product.getVariants().stream()
                .map(variant -> {
                    List<Long> optionIds = variant.getOptions().stream()
                            .map(ProductOption::getOptionId)
                            .collect(Collectors.toList());

                    return ProductDto.VariantInfo.builder()
                            .variantId(variant.getVariantId())
                            .name(variant.getName())
                            .regularPrice(variant.getRegularPrice())
                            .stock(variant.getStock())
                            .isRepresentative(variant.getIsRepresentative())
                            .optionIds(optionIds)
                            .build();
                })
                .collect(Collectors.toList());

        return ProductDto.ProductDetailResponse.builder()
                .productId(product.getProductId())
                .productNumber(product.getProductNumber())
                .marketId(product.getMarket() != null ? product.getMarket().getId() : null)
                .marketName(product.getMarket() != null ? product.getMarket().getMarketName() : null)
                .categoryId(product.getCategory() != null ? product.getCategory().getCategoryId() : null)
                .categoryName(product.getCategory() != null ? product.getCategory().getName() : null)
                .name(product.getName())
                .sellerProductCode(product.getSellerProductCode())
                .representativeImageUrl(representativeImageUrl)
                .coverImageUrls(coverImageUrls)
                .regularPrice(product.getRegularPrice())
                .displayStatus(product.getDisplayStatus())
                .groupBuyStatus(product.getGroupBuyStatus() != null
                        ? product.getGroupBuyStatus()
                        : ProductGroupBuyStatus.NOT_CONNECTED)
                .latestHideInfo(processingHistoryService.getLatestHideInfo(product))
                .processingHistory(processingHistoryService.getHistoryItems(product.getProductId()))
                .isRecommended(product.getIsRecommended())
                .productNotice(product.getProductNotice())
                .categoryPath(CategoryPaths.names(product.getCategory()))
                .categoryLegacy(product.getCategory() != null && product.getCategory().isLegacy())
                .noticeType(product.getNoticeType())
                .noticeTypeLabel(product.getNoticeType().getLabel())
                .noticeTypeOverridden(product.isNoticeTypeOverridden())
                .productNoticeItems(noticeViews.items(product))
                .openedWithdrawalRestricted(product.isOpenedWithdrawalRestricted())
                .withdrawalRestrictionNotice(WithdrawalRestrictionPolicy.noticeOf(
                        product.isOpenedWithdrawalRestricted(), product.getNoticeType()))
                .description(product.getDescription())
                .createdAt(createdAtStr)
                .reviewDueAt(reviewDueAt(product))
                .reviewOverdue(AdminDuePolicy.isOverdue(reviewDueAt(product), LocalDateTime.now()))
                .changes(hiddenSnapshotService.changes(product))
                .deletedAt(product.getDeletedAt() != null ? product.getDeletedAt().toString() : null)
                .optionGroups(optionGroups)
                .variants(variants)
                .build();
    }

    private AdminProductDto.DisplayStatusCounts buildDisplayStatusCounts(
            ProductGroupBuyStatus groupBuyStatus,
            String keyword,
            Long marketId
    ) {
        long display = 0L;
        long hidden = 0L;
        long pendingReview = 0L;
        long hideRequest = 0L;

        List<Object[]> rows = productRepository.countAdminProductsByDisplayStatus(groupBuyStatus, keyword, marketId);
        for (Object[] row : rows) {
            if (row.length < 2 || !(row[0] instanceof ProductDisplayStatus status) || !(row[1] instanceof Number countNum)) {
                continue;
            }
            long count = countNum.longValue();
            switch (status) {
                case DISPLAY -> display = count;
                case HIDDEN -> hidden = count;
                case PENDING_REVIEW -> pendingReview = count;
                case HIDE_REQUEST -> hideRequest = count;
            }
        }

        return AdminProductDto.DisplayStatusCounts.builder()
                .all(display + hidden + pendingReview + hideRequest)
                .display(display)
                .hidden(hidden)
                .pendingReview(pendingReview)
                .hideRequest(hideRequest)
                .build();
    }

    private AdminProductDto.GroupBuyStatusCounts buildGroupBuyStatusCounts(
            ProductDisplayStatus displayStatus,
            String keyword,
            Long marketId
    ) {
        long preparing = 0L;
        long ready = 0L;
        long inProgress = 0L;
        long notConnected = 0L;

        List<Object[]> rows = productRepository.countAdminProductsByGroupBuyStatus(displayStatus, keyword, marketId);
        for (Object[] row : rows) {
            if (row.length < 2 || !(row[0] instanceof ProductGroupBuyStatus status) || !(row[1] instanceof Number countNum)) {
                continue;
            }
            long count = countNum.longValue();
            switch (status) {
                case PREPARING -> preparing = count;
                case READY -> ready = count;
                case IN_PROGRESS -> inProgress = count;
                case NOT_CONNECTED -> notConnected = count;
            }
        }

        return AdminProductDto.GroupBuyStatusCounts.builder()
                .all(preparing + ready + inProgress + notConnected)
                .preparing(preparing)
                .ready(ready)
                .inProgress(inProgress)
                .notConnected(notConnected)
                .build();
    }

    private AdminProductDto.ProductListItem convertToProductListItem(Product product, Integer stock) {
        ProductDisplayStatus displayStatus = product.getDisplayStatus() != null
                ? product.getDisplayStatus()
                : ProductDisplayStatus.DISPLAY;

        String createdAtStr = product.getCreatedAt() != null
                ? product.getCreatedAt().toString()
                : null;
        String modifiedAtStr = product.getModifiedAt() != null
                ? product.getModifiedAt().toString()
                : createdAtStr;

        String marketName = product.getMarket() != null ? product.getMarket().getMarketName() : null;

        return AdminProductDto.ProductListItem.builder()
                .productId(product.getProductId())
                .productNumber(product.getProductNumber())
                .sellerProductCode(product.getSellerProductCode())
                .marketName(marketName)
                .thumbnailUrl(product.getThumbnailUrl())
                .name(product.getName())
                .regularPrice(product.getRegularPrice())
                .createdAt(createdAtStr)
                .modifiedAt(modifiedAtStr)
                .displayStatus(displayStatus)
                .groupBuyStatus(product.getGroupBuyStatus() != null
                        ? product.getGroupBuyStatus()
                        : ProductGroupBuyStatus.NOT_CONNECTED)
                .stock(stock)
                .reviewDueAt(reviewDueAt(product))
                .reviewOverdue(AdminDuePolicy.isOverdue(reviewDueAt(product), LocalDateTime.now()))
                .deletedAt(product.getDeletedAt() != null ? product.getDeletedAt().toString() : null)
                .build();
    }

    private Map<Long, Integer> toStockSumMap(List<Object[]> rows) {
        Map<Long, Integer> map = new HashMap<>();
        if (rows == null) {
            return map;
        }
        for (Object[] row : rows) {
            if (row.length >= 2 && row[0] instanceof Long productId && row[1] instanceof Number sum) {
                map.put(productId, sum.intValue());
            }
        }
        return map;
    }

    /**
     * 상품 추천 상태 변경
     */
    public AdminProductDto.UpdateRecommendationResponse updateRecommendation(
            Long productId,
            AdminProductDto.UpdateRecommendationRequest request
    ) {
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        product.setIsRecommended(request.getIsRecommended());
        Product savedProduct = productRepository.save(product);

        return AdminProductDto.UpdateRecommendationResponse.builder()
                .productId(savedProduct.getProductId())
                .productNumber(savedProduct.getProductNumber())
                .isRecommended(savedProduct.getIsRecommended())
                .message("상품 추천 상태가 성공적으로 변경되었습니다.")
                .build();
    }

    /**
     * 관리자 미진열 / 다시 진열 처리
     */
    public AdminProductDto.UpdateDisplayStatusResponse updateDisplayStatus(
            Long productId,
            AdminProductDto.UpdateDisplayStatusRequest request,
            Long adminSellerId
    ) {
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        if (product.isDeleted()) {
            throw new BusinessException(ErrorCode.PRODUCT_ALREADY_DELETED);
        }

        boolean changed = applyDisplayStatusChange(product, request.getDisplayStatus(), request.getHideReasonType(),
                request.getHideDetail(), adminSellerId);
        if (changed) {
            productRepository.save(product);
            notifyBrand(product);
        }

        return AdminProductDto.UpdateDisplayStatusResponse.builder()
                .productId(product.getProductId())
                .productNumber(product.getProductNumber())
                .displayStatus(product.getDisplayStatus())
                .hideReasonType(product.getHideReasonType())
                .hideDetail(product.getHideDetail())
                .message(buildMessage(request.getDisplayStatus(), 1))
                .build();
    }

    /**
     * 재검토 뒤 미진열 유지(1226 AG-2) — 재검토 대기에서만. 미진열로 돌아가고, 그때의 상품 정보를 새로 저장한다. 브랜드가 또 고치면 다시
     * 재검토 대기가 된다.
     */
    public AdminProductDto.UpdateDisplayStatusResponse keepHidden(Long productId, AdminProductDto.KeepHiddenRequest request,
                                                                  Long adminSellerId) {
        Product product = productRepository.findByProductId(productId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        if (product.isDeleted()) {
            throw new BusinessException(ErrorCode.PRODUCT_ALREADY_DELETED);
        }
        if (product.getDisplayStatus() != ProductDisplayStatus.PENDING_REVIEW) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_PENDING_REVIEW);
        }
        String detail = request.getHideDetail() == null || request.getHideDetail().isBlank() ? null : request.getHideDetail().trim();
        if (request.getHideReasonType() == ProductHideReasonType.BRAND_REQUEST) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "브랜드 요청은 미진열 유지 사유로 고를 수 없습니다.");
        }
        if (request.getHideReasonType() == ProductHideReasonType.OTHER && detail == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "기타 사유는 상세 사유가 필요합니다.");
        }

        product.setDisplayStatus(ProductDisplayStatus.HIDDEN);
        product.setHideReasonType(request.getHideReasonType());
        product.setHideDetail(detail);
        product.setBrandEditedAt(null);
        productRepository.save(product);
        processingHistoryService.recordHideKept(product, ProductDisplayStatus.PENDING_REVIEW, adminSellerId);
        hiddenSnapshotService.capture(product, LocalDateTime.now());
        notifyBrand(product, "상품 노출 중지가 이어져요");

        return AdminProductDto.UpdateDisplayStatusResponse.builder()
                .productId(product.getProductId())
                .productNumber(product.getProductNumber())
                .displayStatus(product.getDisplayStatus())
                .hideReasonType(product.getHideReasonType())
                .hideDetail(product.getHideDetail())
                .message("상품 미진열을 유지했습니다.")
                .build();
    }

    private LocalDateTime reviewDueAt(Product product) {
        return product.getDisplayStatus() == ProductDisplayStatus.PENDING_REVIEW && !product.isDeleted()
                ? duePolicy.productReviewDueAt(product.getBrandEditedAt()) : null;
    }

    /**
     * 관리자 미진열 / 다시 진열 일괄 처리
     */
    public AdminProductDto.BulkUpdateDisplayStatusResponse bulkUpdateDisplayStatus(
            AdminProductDto.BulkUpdateDisplayStatusRequest request,
            Long adminSellerId
    ) {
        if (request.getProductIds() == null || request.getProductIds().isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "상품 ID 목록은 필수입니다.");
        }

        List<Product> products = productRepository.findAllById(request.getProductIds());
        if (products.size() != request.getProductIds().size()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }

        if (products.stream().anyMatch(Product::isDeleted)) {
            throw new BusinessException(ErrorCode.PRODUCT_ALREADY_DELETED);
        }

        List<Long> processed = new ArrayList<>();
        for (Product product : products) {
            boolean changed = applyDisplayStatusChange(product, request.getDisplayStatus(), request.getHideReasonType(),
                    request.getHideDetail(), adminSellerId);
            if (changed) {
                productRepository.save(product);
                notifyBrand(product);
            }
            processed.add(product.getProductId());
        }

        return AdminProductDto.BulkUpdateDisplayStatusResponse.builder()
                .productIds(processed)
                .count(processed.size())
                .displayStatus(request.getDisplayStatus())
                .message(buildMessage(request.getDisplayStatus(), processed.size()))
                .build();
    }

    /** 파트너 알림 「상품 › 직권 미진열」(16 알림 표) — 상품 수정 화면으로 간다. 미진열이면 사유와 상세 사유를 싣는다(AG-5 · 약관 제11조③). */
    private void notifyBrand(Product product) {
        notifyBrand(product, product.getDisplayStatus() != ProductDisplayStatus.DISPLAY
                ? "상품이 노출 중지됐어요" : "상품 노출이 다시 시작됐어요");
    }

    private void notifyBrand(Product product, String title) {
        if (product.getMarket() == null) {
            return;
        }
        boolean hidden = product.getDisplayStatus() != ProductDisplayStatus.DISPLAY;
        notificationPublisher.publish(NotificationCommand.toSeller(product.getMarket().getId(),
                        hidden ? NotificationType.PRODUCT_UNLISTED_BY_ADMIN : NotificationType.PRODUCT_RELISTED_BY_ADMIN)
                .actorType(NotificationActorType.OPERATOR)
                .title(title)
                .body(hidden ? hiddenBody(product) : product.getName())
                .targetType(NotificationTargetType.PRODUCT).targetId(product.getProductId()).build());
    }

    private static String hiddenBody(Product product) {
        String body = product.getName() + " · 사유: " + product.getHideReasonType().getDescription()
                + (product.getHideDetail() == null ? "" : " — " + product.getHideDetail());
        return body.length() <= NOTIFICATION_BODY_MAX ? body : body.substring(0, NOTIFICATION_BODY_MAX - 1) + "…";
    }

    /** @return 상태가 실제로 바뀌었는지 — 그대로면 이력도 알림도 남기지 않는다 */
    private boolean applyDisplayStatusChange(
            Product product,
            ProductDisplayStatus next,
            ProductHideReasonType hideReasonType,
            String hideDetail,
            Long adminSellerId
    ) {
        if (next != ProductDisplayStatus.HIDDEN && next != ProductDisplayStatus.DISPLAY) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "관리자는 HIDDEN(미진열) 또는 DISPLAY(다시 진열)만 처리할 수 있습니다.");
        }

        ProductDisplayStatus previous = product.getDisplayStatus();

        // 이미 동일 상태면 이력 저장 없이 성공 처리 (멱등)
        if (next == previous) {
            return false;
        }

        if (next == ProductDisplayStatus.HIDDEN) {
            if (hideReasonType == null) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "미진열 처리 시 hideReasonType은 필수입니다.");
            }
            ProductDisplayStatus hiddenStatus = displayPolicy.hiddenStatusFor(hideReasonType);
            if (hiddenStatus == previous) {
                return false;
            }
            product.setDisplayStatus(hiddenStatus);
            product.setHideReasonType(hideReasonType);
            product.setHideDetail(hideDetail != null && !hideDetail.isBlank() ? hideDetail.trim() : null);
            product.setBrandEditedAt(null);
            if (hiddenStatus == ProductDisplayStatus.HIDDEN) {
                hiddenSnapshotService.capture(product, LocalDateTime.now());
            }
            processingHistoryService.recordHidden(
                    product, previous, hideReasonType, product.getHideDetail(), adminSellerId);
            channelGateway.hidden(product, adminSellerId, LocalDateTime.now());
            return true;
        }

        displayPolicy.requireAdminRedisplayable(product);
        product.setDisplayStatus(ProductDisplayStatus.DISPLAY);
        product.setHideReasonType(null);
        product.setHideDetail(null);
        product.setBrandEditedAt(null);
        hiddenSnapshotService.discard(product.getProductId());
        processingHistoryService.recordRedisplayed(product, previous, adminSellerId);
        channelGateway.relisted(product, adminSellerId, LocalDateTime.now());
        return true;
    }

    private String buildMessage(ProductDisplayStatus status, int count) {
        if (status == ProductDisplayStatus.HIDDEN) {
            return count == 1
                    ? "상품이 미진열 처리되었습니다."
                    : count + "개 상품이 미진열 처리되었습니다.";
        }
        return count == 1
                ? "상품이 다시 진열되었습니다."
                : count + "개 상품이 다시 진열되었습니다.";
    }
}
