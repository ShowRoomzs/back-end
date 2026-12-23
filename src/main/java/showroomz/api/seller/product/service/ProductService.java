package showroomz.api.seller.product.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.product.service.ProductProcessingHistoryService;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.product.DTO.ProductDto;
import showroomz.api.seller.product.DTO.SellerProductSearchCondition;
import showroomz.domain.category.entity.Category;
import showroomz.domain.category.repository.CategoryRepository;
import showroomz.domain.contract.repository.ContractItemRepository;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.domain.member.brand.type.BrandBlockedAction;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.product.entity.*;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.domain.product.type.ProductDisplayStatus;
import showroomz.domain.product.type.ProductGroupBuyStatus;
import showroomz.domain.product.type.ProductHideReasonType;
import showroomz.domain.product.type.ProductListSortType;
import showroomz.domain.product.type.WithdrawalRestrictionPolicy;
import showroomz.api.common.product.service.CategoryPaths;
import showroomz.api.common.product.service.ProductNoticeViews;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service("sellerProductService")
@RequiredArgsConstructor
@Slf4j
@Transactional
public class ProductService {

    private final ProductRepository productRepository;
    private final BrandSanctionGuard brandSanctionGuard;
    private final ProductVariantRepository productVariantRepository;
    private final CategoryRepository categoryRepository;
    private final SellerRepository adminRepository;
    private final MarketRepository marketRepository;
    private final ProductNoticeWriter noticeWriter;
    private final ProductNoticeViews noticeViews;
    private final ProductProcessingHistoryService processingHistoryService;
    private final ContractItemRepository contractItemRepository;
    private final OrderProductRepository orderProductRepository;

    public ProductDto.CreateProductResponse createProduct(String adminEmail, ProductDto.CreateProductRequest request) {
        // 1. 카테고리 조회 및 검증 (카테고리 ID로 조회)
        if (!categoryRepository.existsById(request.getCategoryId())) {
            throw new BusinessException(ErrorCode.CATEGORY_NOT_FOUND);
        }

        // 2. 마켓 조회 (관리자의 마켓 사용)
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        // 정지 중에는 새 상품을 등록하지 않는다(§51-1 · 52 설계서 7절) — 기존 상품 수정 · 품절 처리는 그대로다.
        brandSanctionGuard.requireNotSuspended(market,
                showroomz.domain.member.brand.type.BrandBlockedAction.PRODUCT_CREATE);

        // 3. 상품 번호 생성 (SRZ-YYYYMMDD-XXX 형식)
        String productNumber = generateProductNumber();

        // 4. Product 엔티티 생성
        Product product = new Product();
        // 카테고리(소분류) · 고시 양식 · 고시 칸(64 설계서 4절)
        noticeWriter.applyNew(product, request.getCategoryId(), request.getNoticeType(), request.getProductNotice());
        product.setMarket(market);
        product.setName(request.getName());
        product.setSellerProductCode(request.getSellerProductCode());
        product.setRegularPrice(request.getRegularPrice());
        // 할인가는 계약 단계에서 결정 — 등록 시점에는 판매가와 동일하게 저장
        product.setSalePrice(request.getRegularPrice());
        product.setDisplayStatus(ProductDisplayStatus.DISPLAY);
        product.setGroupBuyStatus(ProductGroupBuyStatus.NOT_CONNECTED);
        product.setIsOutOfStockForced(false);
        product.setIsRecommended(false);
        product.setDescription(request.getDescription());
        product.setProductNumber(productNumber);
        // 청약철회 제한 표시 — 생략하면 화장품 양식만 켠다(Y-2).
        product.setOpenedWithdrawalRestricted(request.getOpenedWithdrawalRestricted() != null
                ? request.getOpenedWithdrawalRestricted()
                : WithdrawalRestrictionPolicy.defaultFor(product.getNoticeType()));

        // 6. 대표 이미지 설정
        if (request.getRepresentativeImageUrl() != null) {
            product.setThumbnailUrl(request.getRepresentativeImageUrl());
        }

        // 7. 이미지 저장
        List<ProductImage> productImages = new ArrayList<>();
        int imageOrder = 0;
        
        // 대표 이미지 추가
        if (request.getRepresentativeImageUrl() != null) {
            ProductImage representativeImage = new ProductImage(product, request.getRepresentativeImageUrl(), imageOrder++);
            productImages.add(representativeImage);
        }
        
        // 커버 이미지 추가 (최대 4개)
        if (request.getCoverImageUrls() != null && !request.getCoverImageUrls().isEmpty()) {
            for (String coverImageUrl : request.getCoverImageUrls()) {
                if (imageOrder >= 5) break; // 대표 이미지 포함 최대 5개
                ProductImage coverImage = new ProductImage(product, coverImageUrl, imageOrder++);
                productImages.add(coverImage);
            }
        }
        
        product.setProductImages(productImages);

        // 8. 옵션 그룹 및 옵션 생성
        Map<String, Map<String, ProductOption>> optionMap = new HashMap<>(); // 그룹명 -> (옵션명 -> ProductOption)
        
        if (request.getOptionGroups() != null && !request.getOptionGroups().isEmpty()) {
            for (ProductDto.OptionGroupRequest groupRequest : request.getOptionGroups()) {
                ProductOptionGroup optionGroup = new ProductOptionGroup(product, groupRequest.getName());
                product.getOptionGroups().add(optionGroup);
                
                Map<String, ProductOption> optionsInGroup = new HashMap<>();
                for (ProductDto.OptionRequest optionRequest : groupRequest.getOptions()) {
                    ProductOption option = new ProductOption(optionGroup, optionRequest.getName(), optionRequest.getPrice());
                    optionGroup.getOptions().add(option);
                    optionsInGroup.put(optionRequest.getName(), option);
                }
                optionMap.put(groupRequest.getName(), optionsInGroup);
            }
        }

        // 9. Variant 생성 및 옵션 매핑
        boolean hasVariantRequests = request.getVariants() != null && !request.getVariants().isEmpty();
        boolean hasOptionGroups = request.getOptionGroups() != null && !request.getOptionGroups().isEmpty();

        if (hasOptionGroups && !hasVariantRequests) {
            throw new BusinessException(
                    ErrorCode.INVALID_VARIANT_OPTIONS,
                    "최소 한 개 이상의 옵션 조합을 등록해야 합니다."
            );
        }

        if (hasVariantRequests) {
            for (ProductDto.VariantRequest variantRequest : request.getVariants()) {
                // 옵션명으로 옵션 조합 생성
                List<ProductOption> variantOptions = new ArrayList<>();
                
                if (request.getOptionGroups() != null) {
                    int optionIndex = 0;
                    for (ProductDto.OptionGroupRequest groupRequest : request.getOptionGroups()) {
                        if (optionIndex >= variantRequest.getOptionNames().size()) {
                            throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
                        }
                        String optionName = variantRequest.getOptionNames().get(optionIndex);
                        Map<String, ProductOption> optionsInGroup = optionMap.get(groupRequest.getName());
                        if (optionsInGroup == null || !optionsInGroup.containsKey(optionName)) {
                            throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
                        }
                        variantOptions.add(optionsInGroup.get(optionName));
                        optionIndex++;
                    }
                    if (optionIndex != variantRequest.getOptionNames().size()) {
                        throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
                    }
                }
                
                // Variant 이름 생성 (옵션명을 조합)
                String variantName = variantRequest.getOptionNames().stream()
                        .collect(Collectors.joining(" / "));
                
                ProductVariant variant = new ProductVariant(
                        product,
                        variantName,
                        variantRequest.getRegularPrice(),
                        variantRequest.getRegularPrice(),
                        variantRequest.getStock(),
                        variantRequest.getIsRepresentative() != null ? variantRequest.getIsRepresentative() : false
                );
                
                variant.setOptions(variantOptions);
                product.getVariants().add(variant);
            }
        } else {
            // 옵션이 없는 경우: stock으로 단일 Variant 생성
            int stock = request.getStock() != null ? request.getStock() : 0;
            ProductVariant variant = new ProductVariant(
                    product,
                    null,
                    request.getRegularPrice(),
                    request.getRegularPrice(),
                    stock,
                    true
            );
            product.getVariants().add(variant);
        }

        // 10. Product 저장
        Product savedProduct = productRepository.save(product);
        processingHistoryService.recordCreated(savedProduct);

        // 11. 응답 생성
        return ProductDto.CreateProductResponse.builder()
                .productId(savedProduct.getProductId())
                .productNumber(savedProduct.getProductNumber())
                .message("상품이 성공적으로 등록되었습니다.")
                .build();
    }

    /**
     * 상품 번호 생성 (SRZ-YYYYMMDD-XXX 형식)
     * XXX는 해당 일자의 순차 번호 (001, 002, ...)
     */
    private String generateProductNumber() {
        String datePrefix = KstDates.today().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        String prefix = "SRZ-" + datePrefix + "-";
        
        // 해당 일자의 마지막 상품 번호 찾기
        Optional<Product> lastProduct = productRepository.findAll().stream()
                .filter(p -> p.getProductNumber() != null && p.getProductNumber().startsWith(prefix))
                .max(Comparator.comparing(Product::getProductNumber));
        
        int sequenceNumber = 1;
        if (lastProduct.isPresent()) {
            String lastNumber = lastProduct.get().getProductNumber();
            String lastSequence = lastNumber.substring(lastNumber.lastIndexOf("-") + 1);
            try {
                sequenceNumber = Integer.parseInt(lastSequence) + 1;
            } catch (NumberFormatException e) {
                sequenceNumber = 1;
            }
        }
        
        return prefix + String.format("%03d", sequenceNumber);
    }


    @Transactional(readOnly = true)
    public ProductDto.ProductListResponse getProductList(
            String adminEmail,
            SellerProductSearchCondition condition,
            PagingRequest pagingRequest
    ) {
        // 1. Admin과 Market 조회
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        // 2. 페이징 정보 생성 (정렬은 쿼리에서 처리)
        Pageable pageable = pagingRequest.toPageable(Sort.unsorted());
        
        // 3. 필터 파라미터 설정
        ProductDisplayStatus displayStatusFilter = condition != null ? condition.getDisplayStatus() : null;
        ProductGroupBuyStatus groupBuyStatusFilter = condition != null ? condition.getGroupBuyStatus() : null;
        String keyword = (condition != null && condition.getKeyword() != null && !condition.getKeyword().trim().isEmpty())
                ? condition.getKeyword().trim() : null;
        ProductListSortType sortType = condition != null && condition.getSortType() != null
                ? condition.getSortType()
                : ProductListSortType.CREATED_AT;
        
        // 4. 필터링된 상품 조회
        Page<Product> productPage = productRepository.searchSellerProducts(
                market.getId(),
                displayStatusFilter,
                groupBuyStatusFilter,
                keyword,
                sortType,
                pageable
        );

        // 5. 상품별 재고 합계 일괄 조회
        List<Long> productIds = productPage.getContent().stream()
                .map(Product::getProductId)
                .collect(Collectors.toList());
        // 셀러가 보는 재고는 실물 재고다 — DB 값(가용 재고)에 결제 대기 예약 수량을 더한다(선행 수정 계획서 3-8).
        Map<Long, Integer> stockSumMap = toStockSumMap(
                productIds.isEmpty() ? List.of() : productVariantRepository.sumStockByProductIds(productIds));
        toStockSumMap(productIds.isEmpty() ? List.of() : orderProductRepository.sumReservedQuantityByProductIds(productIds))
                .forEach((productId, reserved) -> stockSumMap.merge(productId, reserved, Integer::sum));

        // 6. ProductListItem으로 변환
        List<ProductDto.ProductListItem> productList = productPage.getContent().stream()
                .map(product -> convertToProductListItem(
                        product,
                        stockSumMap.getOrDefault(product.getProductId(), 0)))
                .collect(Collectors.toList());

        // 7. 진열/공구 상태별 건수
        // - displayStatusCounts: 검색어·공구상태 반영, 진열상태 필터 미반영
        // - groupBuyStatusCounts: 검색어·진열상태 반영, 공구상태 필터 미반영
        ProductDto.DisplayStatusCounts displayStatusCounts = buildDisplayStatusCounts(
                market.getId(), groupBuyStatusFilter, keyword);
        ProductDto.GroupBuyStatusCounts groupBuyStatusCounts = buildGroupBuyStatusCounts(
                market.getId(), displayStatusFilter, keyword);
        
        return new ProductDto.ProductListResponse(
                productList, productPage, displayStatusCounts, groupBuyStatusCounts);
    }

    private ProductDto.DisplayStatusCounts buildDisplayStatusCounts(
            Long marketId,
            ProductGroupBuyStatus groupBuyStatus,
            String keyword
    ) {
        long display = 0L;
        long hidden = 0L;
        long pendingReview = 0L;
        long hideRequest = 0L;

        List<Object[]> rows = productRepository.countSellerProductsByDisplayStatus(
                marketId, groupBuyStatus, keyword);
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

        return ProductDto.DisplayStatusCounts.builder()
                .all(display + hidden + pendingReview + hideRequest)
                .display(display)
                .hidden(hidden)
                .pendingReview(pendingReview)
                .hideRequest(hideRequest)
                .build();
    }

    private ProductDto.GroupBuyStatusCounts buildGroupBuyStatusCounts(
            Long marketId,
            ProductDisplayStatus displayStatus,
            String keyword
    ) {
        long preparing = 0L;
        long ready = 0L;
        long inProgress = 0L;
        long notConnected = 0L;

        List<Object[]> rows = productRepository.countSellerProductsByGroupBuyStatus(
                marketId, displayStatus, keyword);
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

        return ProductDto.GroupBuyStatusCounts.builder()
                .all(preparing + ready + inProgress + notConnected)
                .preparing(preparing)
                .ready(ready)
                .inProgress(inProgress)
                .notConnected(notConnected)
                .build();
    }
    
    @Transactional(readOnly = true)
    public ProductDto.ProductDetailResponse getProductById(String adminEmail, Long productId) {
        // 1. Admin과 Market 조회
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        // 2. 상품 조회 및 권한 확인 (해당 Market의 상품인지 확인)
        Product product = productRepository.findByProductId(productId)
                .filter(found -> !found.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        
        // 3. 해당 seller의 상품인지 확인
        if (product.getMarket() == null || !product.getMarket().getId().equals(market.getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
        
        // 4. 품절 상태 계산
        String stockStatus = calculateStockStatus(product, null);
        
        // 5. 응답 생성 (모든 필드 포함)
        return convertToProductDetailResponse(product, stockStatus);
    }

    /**
     * 상품 개별 삭제
     */
    public ProductDto.DeleteProductResponse deleteProduct(String adminEmail, Long productId) {
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        Product product = productRepository.findByProductId(productId)
                .filter(found -> !found.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));

        if (product.getMarket() == null || !product.getMarket().getId().equals(market.getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        if (isDeleteBlocked(product)) {
            throw new BusinessException(ErrorCode.PRODUCT_DELETE_NOT_ALLOWED);
        }
        softDelete(product);

        return ProductDto.DeleteProductResponse.builder()
                .productId(productId)
                .message("상품이 성공적으로 삭제되었습니다.")
                .build();
    }

    /**
     * 선택된 상품들을 일괄 삭제
     */
    public ProductDto.BatchDeleteResponse batchDeleteProducts(String adminEmail, ProductDto.BatchDeleteRequest request) {
        // 1. Admin과 Market 조회
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        // 2. 상품 조회 및 존재 여부 확인
        List<Product> products = findUndeleted(request.getProductIds());
        
        // 존재하지 않는 상품 ID 찾기
        Set<Long> foundProductIds = products.stream()
                .map(Product::getProductId)
                .collect(java.util.stream.Collectors.toSet());
        List<Long> notFoundProductIds = request.getProductIds().stream()
                .filter(id -> !foundProductIds.contains(id))
                .collect(java.util.stream.Collectors.toList());
        
        if (!notFoundProductIds.isEmpty()) {
            String productIdsStr = notFoundProductIds.stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(", "));
            String errorMessage = String.format("productId: %s에 대한 상품이 존재하지 않습니다.", productIdsStr);
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND, errorMessage);
        }
        
        // 3. 본인의 상품인지 확인 및 삭제 대상 수집
        List<Long> deletedProductIds = new ArrayList<>();
        List<Long> unauthorizedProductIds = new ArrayList<>();
        
        for (Product product : products) {
            if (product.getMarket() == null || !product.getMarket().getId().equals(market.getId())) {
                unauthorizedProductIds.add(product.getProductId());
            } else {
                deletedProductIds.add(product.getProductId());
            }
        }
        
        // 권한이 없는 상품이 있으면 에러 발생
        if (!unauthorizedProductIds.isEmpty()) {
            String productIdsStr = unauthorizedProductIds.stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(", "));
            String errorMessage = String.format("productId: %s에 대한 권한이 없습니다.", productIdsStr);
            throw new BusinessException(ErrorCode.FORBIDDEN, errorMessage);
        }
        
        // 4. 막힌 상품이 하나라도 있으면 전체를 거부한다 — 일부만 지워지면 무엇이 남았는지 알 수 없다(D7)
        String blockedProductIds = products.stream()
                .filter(this::isDeleteBlocked)
                .map(product -> String.valueOf(product.getProductId()))
                .collect(java.util.stream.Collectors.joining(", "));
        if (!blockedProductIds.isEmpty()) {
            throw new BusinessException(ErrorCode.PRODUCT_DELETE_NOT_ALLOWED,
                    ErrorCode.PRODUCT_DELETE_NOT_ALLOWED.getMessage() + " (productId: " + blockedProductIds + ")");
        }
        products.forEach(this::softDelete);
        
        // 5. 응답 생성
        return ProductDto.BatchDeleteResponse.builder()
                .productIds(deletedProductIds)
                .count(deletedProductIds.size())
                .message(deletedProductIds.size() + "개의 상품이 성공적으로 삭제되었습니다.")
                .build();
    }
    
    private List<Product> findUndeleted(List<Long> productIds) {
        return productRepository.findAllById(productIds).stream()
                .filter(product -> !product.isDeleted())
                .toList();
    }

    /**
     * 공구에 연결됐거나, 운영팀 검토 ~ 공구 생성 사이의 계약에 담긴 상품은 삭제할 수 없다(1220 수정계획 6-1).
     * 뒤쪽은 아직 공구가 없어 공구 상태로는 「연결없음」이지만, 그대로 체결되면 삭제한 상품으로 공구가 열린다.
     */
    private boolean isDeleteBlocked(Product product) {
        ProductGroupBuyStatus groupBuyStatus = product.getGroupBuyStatus();
        if (groupBuyStatus != null && groupBuyStatus != ProductGroupBuyStatus.NOT_CONNECTED) {
            return true;
        }
        // 공구 상태를 전부 넘겨 「체결됐는데 공구가 아직 없는」 계약만 남긴다 — 공구가 있으면 위 연결 상태가 판정한다.
        return contractItemRepository.existsOpenContractForProduct(product.getProductId(),
                ContractStatus.SUBMITTED_BEFORE_CONCLUSION, List.of(GroupBuyStatus.values()));
    }

    /** 삭제 = 숨김. 주문 · 계약 · 장바구니가 옵션을 참조해 행은 남긴다. */
    private void softDelete(Product product) {
        ProductDisplayStatus previous = product.getDisplayStatus();
        product.markDeleted(java.time.Instant.now());
        processingHistoryService.recordDeleted(product, previous);
    }

    /**
     * 선택된 상품들의 품절 상태를 명시적으로 설정
     */
    public ProductDto.BatchUpdateResponse batchUpdateStockStatus(String adminEmail, ProductDto.BatchStockStatusRequest request) {
        // 1. Admin과 Market 조회
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        // 2. 상품 조회 및 권한 확인
        List<Product> products = findUndeleted(request.getProductIds());
        
        if (products.size() != request.getProductIds().size()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        
        // 3. 본인의 상품인지 확인 및 품절 상태 설정
        List<Long> processedProductIds = new ArrayList<>();
        List<Long> unauthorizedProductIds = new ArrayList<>();
        
        for (Product product : products) {
            if (product.getMarket() == null || !product.getMarket().getId().equals(market.getId())) {
                unauthorizedProductIds.add(product.getProductId());
            } else {
                // 요청받은 상태로 명시적 설정
                product.setIsOutOfStockForced(request.getIsOutOfStocked());
                processedProductIds.add(product.getProductId());
            }
        }
        
        // 권한이 없는 상품이 있으면 에러 발생
        if (!unauthorizedProductIds.isEmpty()) {
            String productIdsStr = unauthorizedProductIds.stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(", "));
            String errorMessage = String.format("productId: %s에 대한 권한이 없습니다.", productIdsStr);
            throw new BusinessException(ErrorCode.FORBIDDEN, errorMessage);
        }
        
        // 4. 저장
        productRepository.saveAll(products);
        
        // 5. 응답 메시지 생성
        String message;
        if (request.getIsOutOfStocked()) {
            message = String.format("%d개의 상품이 성공적으로 품절 처리되었습니다.", processedProductIds.size());
        } else {
            message = String.format("%d개의 상품이 성공적으로 품절 해제되었습니다.", processedProductIds.size());
        }
        
        // 6. 응답 생성
        return ProductDto.BatchUpdateResponse.builder()
                .productIds(processedProductIds)
                .count(processedProductIds.size())
                .message(message)
                .build();
    }
    
    /**
     * 선택된 상품들의 진열 상태를 명시적으로 설정
     */
    public ProductDto.BatchUpdateResponse batchUpdateDisplayStatus(String adminEmail, ProductDto.BatchDisplayStatusRequest request) {
        // 1. Admin과 Market 조회
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        // 2. 상품 조회 및 권한 확인
        List<Product> products = findUndeleted(request.getProductIds());
        
        if (products.size() != request.getProductIds().size()) {
            throw new BusinessException(ErrorCode.PRODUCT_NOT_FOUND);
        }
        
        // 3. 본인의 상품인지 확인 및 진열 상태 설정
        List<Long> processedProductIds = new ArrayList<>();
        List<Long> unauthorizedProductIds = new ArrayList<>();
        
        for (Product product : products) {
            if (product.getMarket() == null || !product.getMarket().getId().equals(market.getId())) {
                unauthorizedProductIds.add(product.getProductId());
            } else {
                // 요청된 상태로 명시적 설정
                ProductDisplayStatus previous = product.getDisplayStatus();
                applySellerDisplayStatusChange(product, previous, request.getDisplayStatus());
                processedProductIds.add(product.getProductId());
            }
        }
        
        // 권한이 없는 상품이 있으면 에러 발생
        if (!unauthorizedProductIds.isEmpty()) {
            String productIdsStr = unauthorizedProductIds.stream()
                    .map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(", "));
            String errorMessage = String.format("productId: %s에 대한 권한이 없습니다.", productIdsStr);
            throw new BusinessException(ErrorCode.FORBIDDEN, errorMessage);
        }
        
        // 4. 저장
        productRepository.saveAll(products);
        
        // 5. 응답 메시지 생성
        String message = String.format("%d개의 상품이 성공적으로 %s 처리되었습니다.",
                processedProductIds.size(),
                request.getDisplayStatus().getDescription());
        
        // 6. 응답 생성
        return ProductDto.BatchUpdateResponse.builder()
                .productIds(processedProductIds)
                .count(processedProductIds.size())
                .message(message)
                .build();
    }
    
    public ProductDto.UpdateProductResponse updateProduct(String adminEmail, Long productId, ProductDto.UpdateProductRequest request) {
        // 1. Admin과 Market 조회
        Seller admin = adminRepository.findByEmail(adminEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        
        Market market = marketRepository.findBySeller(admin)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));

        // 2. 상품 조회 및 권한 확인
        Product product = productRepository.findByProductId(productId)
                .filter(found -> !found.isDeleted())
                .orElseThrow(() -> new BusinessException(ErrorCode.PRODUCT_NOT_FOUND));
        
        if (product.getMarket() == null || !product.getMarket().getId().equals(market.getId())) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }

        ProductDisplayStatus previousDisplayStatus = product.getDisplayStatus();
        int previousTotalStock = sumVariantStock(product);
        // 반품 제한 체크는 값이 달라질 때만 정보 수정이다 — 진열 중 공구 진행 상품은 다른 정보처럼 잠긴다.
        boolean hasInfoChange = hasProductInfoChange(request) || (request.getOpenedWithdrawalRestricted() != null
                && request.getOpenedWithdrawalRestricted() != product.isOpenedWithdrawalRestricted());
        boolean hasOptionStructureUpdate = request.getOptionGroups() != null && request.getVariants() != null;
        boolean hasStockOnlyUpdate = !hasOptionStructureUpdate && request.getVariants() != null;
        // 옵션 없는 상품(단일 variant · name=null)의 재고 — variants 로는 이름을 맞출 수 없어 stock 으로 받는다(통합 요청 C3).
        // 옵션 그룹이 있는 상품이면 stock 은 무시한다(옵션별 재고는 variants).
        boolean hasSingleStockUpdate = !hasOptionStructureUpdate && !hasStockOnlyUpdate && request.getStock() != null
                && (product.getOptionGroups() == null || product.getOptionGroups().isEmpty());
        boolean hasVariantUpdate = hasOptionStructureUpdate || hasStockOnlyUpdate || hasSingleStockUpdate;

        validateSellerProductEdit(product, hasInfoChange);
        if (hasOptionStructureUpdate) {
            requireOptionStructureUnlocked(product);
        }

        // 3. 카테고리 · 고시 양식 · 고시 칸 업데이트 (제공된 경우)
        noticeWriter.applyChange(product, request.getCategoryId(), request.getNoticeType(), request.getProductNotice());

        // 4. 기본 정보 업데이트
        if (request.getName() != null) {
            product.setName(request.getName());
        }
        if (request.getSellerProductCode() != null) {
            product.setSellerProductCode(request.getSellerProductCode());
        }
        if (request.getDisplayStatus() != null) {
            applySellerDisplayStatusChange(product, product.getDisplayStatus(), request.getDisplayStatus());
        }
        if (request.getRegularPrice() != null) {
            product.setRegularPrice(request.getRegularPrice());
            // 할인가는 계약 단계에서 결정 — 수정 시점에는 판매가와 동일하게 저장
            product.setSalePrice(request.getRegularPrice());
        }
        if (request.getGender() != null) {
            product.setGender(request.getGender());
        }
        if (request.getDescription() != null) {
            product.setDescription(request.getDescription());
        }
        if (request.getOpenedWithdrawalRestricted() != null) {
            product.setOpenedWithdrawalRestricted(request.getOpenedWithdrawalRestricted());
        }

        // 6. 이미지 업데이트 (제공된 경우)
        if (request.getRepresentativeImageUrl() != null || request.getCoverImageUrls() != null) {
            // 기존 이미지 삭제 (orphanRemoval을 위해 기존 컬렉션을 유지하고 clear 후 addAll 사용)
            List<ProductImage> existingImages = product.getProductImages();
            existingImages.clear();
            
            int imageOrder = 0;
            
            // 대표 이미지 추가
            if (request.getRepresentativeImageUrl() != null) {
                product.setThumbnailUrl(request.getRepresentativeImageUrl());
                ProductImage representativeImage = new ProductImage(product, request.getRepresentativeImageUrl(), imageOrder++);
                existingImages.add(representativeImage);
            }
            
            // 커버 이미지 추가 (최대 4개)
            if (request.getCoverImageUrls() != null && !request.getCoverImageUrls().isEmpty()) {
                for (String coverImageUrl : request.getCoverImageUrls()) {
                    if (imageOrder >= 5) break; // 대표 이미지 포함 최대 5개
                    ProductImage coverImage = new ProductImage(product, coverImageUrl, imageOrder++);
                    existingImages.add(coverImage);
                }
            }
        }

        // 7. 옵션 그룹 및 옵션 업데이트 (제공된 경우) / 재고만 업데이트
        if (hasOptionStructureUpdate) {
            // 기존 옵션 그룹 및 variant 삭제
            product.getOptionGroups().clear();
            product.getVariants().clear();
            
            Map<String, Map<String, ProductOption>> optionMap = new HashMap<>();
            
            // 옵션 그룹 생성
            for (ProductDto.OptionGroupRequest groupRequest : request.getOptionGroups()) {
                ProductOptionGroup optionGroup = new ProductOptionGroup(product, groupRequest.getName());
                product.getOptionGroups().add(optionGroup);
                
                Map<String, ProductOption> optionsInGroup = new HashMap<>();
                for (ProductDto.OptionRequest optionRequest : groupRequest.getOptions()) {
                    ProductOption option = new ProductOption(optionGroup, optionRequest.getName(), optionRequest.getPrice());
                    optionGroup.getOptions().add(option);
                    optionsInGroup.put(optionRequest.getName(), option);
                }
                optionMap.put(groupRequest.getName(), optionsInGroup);
            }

            // Variant 생성 및 옵션 매핑
            for (ProductDto.VariantRequest variantRequest : request.getVariants()) {
                List<ProductOption> variantOptions = new ArrayList<>();
                
                if (request.getOptionGroups() != null) {
                    int optionIndex = 0;
                    for (ProductDto.OptionGroupRequest groupRequest : request.getOptionGroups()) {
                        if (optionIndex >= variantRequest.getOptionNames().size()) {
                            throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
                        }
                        String optionName = variantRequest.getOptionNames().get(optionIndex);
                        Map<String, ProductOption> optionsInGroup = optionMap.get(groupRequest.getName());
                        if (optionsInGroup == null || !optionsInGroup.containsKey(optionName)) {
                            throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
                        }
                        variantOptions.add(optionsInGroup.get(optionName));
                        optionIndex++;
                    }
                }
                
                String variantName = variantRequest.getOptionNames().stream()
                        .collect(Collectors.joining(" / "));
                
                ProductVariant variant = new ProductVariant(
                        product,
                        variantName,
                        variantRequest.getRegularPrice(),
                        variantRequest.getRegularPrice(),
                        variantRequest.getStock(),
                        variantRequest.getIsRepresentative() != null ? variantRequest.getIsRepresentative() : false
                );
                
                variant.setOptions(variantOptions);
                product.getVariants().add(variant);
            }
        } else if (hasStockOnlyUpdate) {
            updateExistingVariantStocks(product, request.getVariants());
        } else if (hasSingleStockUpdate) {
            updateSingleVariantStock(product, request.getStock());
        }

        // 8. Product 저장
        Product savedProduct = productRepository.save(product);

        int newTotalStock = sumVariantStock(savedProduct);
        boolean stockChanged = hasVariantUpdate && previousTotalStock != newTotalStock;
        boolean displayOnlyChange = request.getDisplayStatus() != null
                && !hasInfoChange
                && !hasVariantUpdate;

        if (!displayOnlyChange) {
            boolean shouldRecordProcessing = hasInfoChange || hasOptionStructureUpdate || stockChanged;
            if (shouldRecordProcessing) {
                // 미진열(브랜드 요청 제외)이면 재검토 대기로 전환. 브랜드 요청 미진열은 상태 유지.
                processingHistoryService.moveToPendingReviewIfNeeded(savedProduct);
                if (stockChanged && !hasInfoChange && !hasOptionStructureUpdate) {
                    processingHistoryService.recordStockUpdated(
                            savedProduct, previousDisplayStatus, newTotalStock);
                } else if (hasInfoChange || hasOptionStructureUpdate) {
                    processingHistoryService.recordBrandInfoUpdated(
                            savedProduct, previousDisplayStatus);
                }
                productRepository.save(savedProduct);
            }
        }

        // 9. 응답 생성
        return ProductDto.UpdateProductResponse.builder()
                .productId(savedProduct.getProductId())
                .productNumber(savedProduct.getProductNumber())
                .message("상품이 성공적으로 수정되었습니다.")
                .build();
    }

    /**
     * 상품의 품절 상태 계산
     */
    private String calculateStockStatus(Product product, String requestedStockStatus) {
        // 강제 품절 처리된 경우
        if (Boolean.TRUE.equals(product.getIsOutOfStockForced())) {
            return "OUT_OF_STOCK";
        }
        
        // 모든 variant의 재고 확인
        boolean hasStock = product.getVariants().stream()
                .anyMatch(variant -> variant.getStock() > 0);
        
        return hasStock ? "IN_STOCK" : "OUT_OF_STOCK";
    }
    
    /**
     * 상품별 재고 합계 맵 변환
     */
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
     * Product 엔티티를 ProductListItem DTO로 변환
     */
    private ProductDto.ProductListItem convertToProductListItem(Product product, Integer stock) {
        // 진열 상태
        ProductDisplayStatus displayStatus = product.getDisplayStatus() != null
                ? product.getDisplayStatus()
                : ProductDisplayStatus.DISPLAY;

        // 등록일/수정일 포맷팅 (ISO 8601 형식)
        String createdAtStr = product.getCreatedAt() != null
                ? product.getCreatedAt().toString()
                : null;
        String modifiedAtStr = product.getModifiedAt() != null
                ? product.getModifiedAt().toString()
                : createdAtStr;

        // 공구 상태
        ProductGroupBuyStatus groupBuyStatus = product.getGroupBuyStatus() != null
                ? product.getGroupBuyStatus()
                : ProductGroupBuyStatus.NOT_CONNECTED;

        return ProductDto.ProductListItem.builder()
                .productId(product.getProductId())
                .productNumber(product.getProductNumber())
                .sellerProductCode(product.getSellerProductCode())
                .thumbnailUrl(product.getThumbnailUrl())
                .name(product.getName())
                .regularPrice(product.getRegularPrice())
                .createdAt(createdAtStr)
                .modifiedAt(modifiedAtStr)
                .displayStatus(displayStatus)
                .groupBuyStatus(groupBuyStatus)
                .stock(stock)
                .build();
    }
    
    /**
     * Product 엔티티를 ProductDetailResponse DTO로 변환
     */
    private ProductDto.ProductDetailResponse convertToProductDetailResponse(Product product, String stockStatus) {
        // 등록일 포맷팅 (ISO 8601 형식)
        String createdAtStr = product.getCreatedAt() != null 
                ? product.getCreatedAt().toString() 
                : null;
        
        // 대표 이미지 URL (product.thumbnail_url 값)
        String representativeImageUrl = product.getThumbnailUrl();
        
        // 커버 이미지 URL 목록 (product_image 테이블에서 order >= 1인 이미지들)
        List<String> coverImageUrls = product.getProductImages().stream()
                .filter(image -> image.getOrder() != null && image.getOrder() >= 1)
                .sorted(Comparator.comparing(ProductImage::getOrder))
                .map(ProductImage::getUrl)
                .collect(Collectors.toList());
        
        // 옵션 그룹 목록 변환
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
        
        // Variant 목록 변환 — 셀러가 보는 재고는 「저장값 + 결제 대기 예약 수량」이다(선행 수정 계획서 3-8).
        Map<Long, Integer> reservedByVariant = reservedQuantities(product);
        List<ProductDto.VariantInfo> variants = product.getVariants().stream()
                .map(variant -> {
                    List<Long> optionIds = variant.getOptions().stream()
                            .map(ProductOption::getOptionId)
                            .collect(Collectors.toList());
                    
                    return ProductDto.VariantInfo.builder()
                            .variantId(variant.getVariantId())
                            .name(variant.getName())
                            .regularPrice(variant.getRegularPrice())
                            .stock((variant.getStock() != null ? variant.getStock() : 0)
                                    + reservedByVariant.getOrDefault(variant.getVariantId(), 0))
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
                .optionGroups(optionGroups)
                .variants(variants)
                .build();
    }

    /**
     * 옵션 구조 변경(옵션 그룹 + 조합 동시 전달)은 variant를 전부 지우고 다시 만든다. 진행 중인 계약·공구가
     * 이 상품의 옵션을 참조하면 막는다 — 계약 옵션 행(옵션별 최소 물량)과 공구 판매 가격이 variant에 매달려 있어,
     * 재생성하면 작성 중 계약의 옵션이 사라지고 진행 중 공구의 상품이 살 수 없게 된다(옵션 계획서 6-1).
     * 재고만 수정·상품 정가 수정은 variant를 지우지 않으므로 막지 않는다.
     */
    private void requireOptionStructureUnlocked(Product product) {
        boolean locked = contractItemRepository.existsOpenContractForProduct(
                product.getProductId(), ContractStatus.BEFORE_CONCLUSION, GroupBuyStatus.TERMINAL);
        if (locked) {
            throw new BusinessException(ErrorCode.PRODUCT_OPTION_LOCKED_BY_CONTRACT);
        }
    }

    /**
     * 진열 + 공구 진행 중이면 상품 정보 수정 불가(옵션·재고만 허용).
     * 재고는 모든 상태에서 수정 가능.
     */
    private void validateSellerProductEdit(Product product, boolean hasInfoChange) {
        ProductDisplayStatus displayStatus = product.getDisplayStatus();
        ProductGroupBuyStatus groupBuyStatus = product.getGroupBuyStatus() != null
                ? product.getGroupBuyStatus()
                : ProductGroupBuyStatus.NOT_CONNECTED;

        boolean displayedAndInGroupBuy =
                displayStatus == ProductDisplayStatus.DISPLAY
                        && groupBuyStatus == ProductGroupBuyStatus.IN_PROGRESS;

        if (displayedAndInGroupBuy && hasInfoChange) {
            throw new BusinessException(ErrorCode.PRODUCT_EDIT_RESTRICTED);
        }
    }

    /**
     * 기존 variant 재고만 갱신 (optionGroups 없이 variants만 전달한 경우).
     */
    private void updateExistingVariantStocks(Product product, List<ProductDto.VariantRequest> variantRequests) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            throw new BusinessException(ErrorCode.VARIANT_NOT_FOUND);
        }

        Map<String, ProductVariant> byName = product.getVariants().stream()
                .collect(Collectors.toMap(
                        ProductVariant::getName,
                        v -> v,
                        (a, b) -> a
                ));

        // 셀러가 입력하는 값은 실물 재고다. DB 의 stock 은 가용 재고(주문 생성이 예약분을 이미 깎았다)라
        // 「입력값 − 결제 대기 예약 수량」을 저장한다 — 절대값을 그대로 넣으면 예약이 사라지고 만료 복원 뒤 실물보다 많아진다(선행 수정 계획서 3-8).
        Map<Long, Integer> reservedByVariant = reservedQuantities(product);
        for (ProductDto.VariantRequest variantRequest : variantRequests) {
            String variantName = variantRequest.getOptionNames().stream()
                    .collect(Collectors.joining(" / "));
            ProductVariant existing = byName.get(variantName);
            if (existing == null) {
                throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
            }
            int requested = variantRequest.getStock() != null ? variantRequest.getStock() : 0;
            applyRequestedStock(existing, requested, reservedByVariant);
        }
    }

    /** 옵션 없는 상품의 단일 variant 재고(통합 요청 C3) — 예약 수량을 빼는 계산은 옵션 상품과 같다. */
    private void updateSingleVariantStock(Product product, int requested) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            throw new BusinessException(ErrorCode.VARIANT_NOT_FOUND);
        }
        if (product.getVariants().size() != 1) {
            throw new BusinessException(ErrorCode.INVALID_VARIANT_OPTIONS);
        }
        applyRequestedStock(product.getVariants().get(0), requested, reservedQuantities(product));
    }

    /** 실물 재고 입력값 − 결제 대기 예약 수량을 가용 재고로 저장한다(선행 수정 계획서 3-8). 음수면 0. */
    private void applyRequestedStock(ProductVariant variant, int requested, Map<Long, Integer> reservedByVariant) {
        int reserved = reservedByVariant.getOrDefault(variant.getVariantId(), 0);
        int available = requested - reserved;
        if (available < 0) {
            log.warn("셀러 재고 입력값이 예약 수량보다 작다 - variantId: {}, 입력: {}, 예약: {} → 0 으로 저장",
                    variant.getVariantId(), requested, reserved);
            available = 0;
        }
        variant.setStock(available);
    }

    /** 옵션별 결제 대기 예약 수량 — 재고를 돌려놓은 주문은 세지 않는다. */
    private Map<Long, Integer> reservedQuantities(Product product) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            return Map.of();
        }
        List<Long> variantIds = product.getVariants().stream()
                .map(ProductVariant::getVariantId)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        if (variantIds.isEmpty()) {
            return Map.of();
        }
        return toStockSumMap(orderProductRepository.sumReservedQuantityByVariantIds(variantIds));
    }

    private void applySellerDisplayStatusChange(
            Product product,
            ProductDisplayStatus previous,
            ProductDisplayStatus next
    ) {
        if (next == null) {
            return;
        }
        if (next == previous) {
            return;
        }
        // 미진열 → 진열 복귀는 정지 중 막는다 — 사실상 새 상품을 내놓는 일이다(ui-partner-15 S2c · 1017 설계서 8-1).
        // 진열 → 미진열 · 품절 · 재고 · 일반 수정은 그대로다.
        if (next == ProductDisplayStatus.DISPLAY
                && (previous == ProductDisplayStatus.HIDDEN || previous == ProductDisplayStatus.HIDE_REQUEST)) {
            brandSanctionGuard.requireNotSuspended(product.getMarket(), BrandBlockedAction.PRODUCT_REDISPLAY);
        }
        product.setDisplayStatus(next);
        if (next == ProductDisplayStatus.HIDDEN) {
            product.setHideReasonType(ProductHideReasonType.BRAND_REQUEST);
            product.setHideDetail(null);
            processingHistoryService.recordHidden(
                    product, previous, ProductHideReasonType.BRAND_REQUEST, null, null);
        } else if (next == ProductDisplayStatus.DISPLAY) {
            product.setHideReasonType(null);
            product.setHideDetail(null);
            processingHistoryService.recordRedisplayed(product, previous, null);
        } else if (next == ProductDisplayStatus.HIDE_REQUEST) {
            product.setHideReasonType(ProductHideReasonType.BRAND_REQUEST);
            product.setHideDetail(null);
            processingHistoryService.recordHideRequested(product, previous);
        } else if (next == ProductDisplayStatus.PENDING_REVIEW) {
            processingHistoryService.recordPendingReview(product, previous);
        }
    }

    private int sumVariantStock(Product product) {
        if (product.getVariants() == null || product.getVariants().isEmpty()) {
            return 0;
        }
        return product.getVariants().stream()
                .mapToInt(v -> v.getStock() != null ? v.getStock() : 0)
                .sum();
    }

    private boolean hasProductInfoChange(ProductDto.UpdateProductRequest request) {
        return request.getCategoryId() != null
                || request.getName() != null
                || request.getSellerProductCode() != null
                || request.getRegularPrice() != null
                || request.getGender() != null
                || request.getDescription() != null
                || request.getProductNotice() != null
                || request.getNoticeType() != null
                || request.getRepresentativeImageUrl() != null
                || request.getCoverImageUrls() != null;
    }

    private boolean hasAnyUpdate(ProductDto.UpdateProductRequest request) {
        return hasProductInfoChange(request)
                || request.getDisplayStatus() != null
                || request.getVariants() != null;
    }

}
