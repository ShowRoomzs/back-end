package showroomz.api.seller.contract.service;

import java.util.Comparator;
import java.time.LocalDateTime;
import showroomz.domain.contract.repository.ContractTerminationRequestRepository;
import showroomz.domain.contract.service.FixedFeeDueReader;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.contract.dto.ContractClausesResponse;
import showroomz.api.seller.contract.dto.ContractDetailResponse;
import showroomz.api.seller.contract.dto.ContractDocumentDownloadResponse;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.api.seller.contract.dto.ContractListItem;
import showroomz.api.seller.contract.dto.ContractSummaryResponse;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractClauseVersion;
import showroomz.domain.contract.entity.ContractDocument;
import showroomz.domain.contract.repository.ContractClauseVersionRepository;
import showroomz.domain.contract.repository.ContractDocumentRepository;
import showroomz.domain.contract.repository.ContractItemRepository;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.contract.service.PartyContractDocuments;
import showroomz.domain.contract.type.ContractClauseVersionStatus;
import showroomz.domain.contract.type.ContractDocumentType;
import showroomz.domain.contract.type.ContractSortType;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.domain.contract.type.ContractTab;
import showroomz.domain.market.entity.Market;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.product.repository.ProductRepository;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 파트너센터 계약 조회(설계서 4-1).
 *
 * <p>상세 13종(B2a~B8)이 같은 응답 하나를 쓰고 화면 분기는 FE가 값으로 고른다.
 * 버튼 노출 판정({@code permissions})만은 서버가 내려준다 — FE가 복제하면 서버 허용 집합과
 * 어긋나는 버튼이 생긴다(설계서 4-5).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SellerContractQueryService {
    private final showroomz.api.admin.contract.service.ContractDocumentStorage contractDocumentStorage;
    private final ContractProposalImporter proposalImporter;

    private final ContractAccessGuard accessGuard;
    private final ContractRepository contractRepository;
    private final ContractItemRepository contractItemRepository;
    private final PartyContractDocuments partyContractDocuments;
    private final ContractClauseVersionRepository clauseVersionRepository;
    private final ConnectionRepository connectionRepository;
    private final ProductRepository productRepository;
    private final ProductVariantRepository productVariantRepository;
    private final ContractDetailAssembler detailAssembler;
    private final FixedFeeDueReader fixedFeeDueReader;
    private final ContractTerminationRequestRepository terminationRequestRepository;

    /** 목록(A1) — 탭·검색·기간·정렬. */
    public PageResponse<ContractListItem> getContracts(String sellerEmail,
                                                       ContractTab tab,
                                                       String keyword,
                                                       LocalDate startDate,
                                                       LocalDate endDate,
                                                       ContractSortType sort,
                                                       PagingRequest pagingRequest) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Pageable pageable = PageRequest.of(
                Math.max(pagingRequest.getPage() - 1, 0), pagingRequest.getSize());

        LocalDateTime now = LocalDateTime.now();
        Page<Contract> page = sort == ContractSortType.DEADLINE_ASC
                ? deadlinePage(orderedIds(market.getId(), tab, keyword, startDate, endDate, sort, now), pageable)
                : contractRepository.searchForSeller(
                market.getId(),
                tab == null ? ContractTab.ALL : tab,
                keyword,
                startDate,
                endDate,
                sort == null ? ContractSortType.CREATED_DESC : sort,
                pageable);

        Map<Long, Long> itemCounts = countItems(page.getContent());
        Map<Long, LocalDateTime> fixedFeeDue = fixedFeeDue(page.getContent());
        Set<Long> terminating = terminating(page.getContent());
        List<ContractListItem> content = page.getContent().stream()
                .map(contract -> ContractListItem.of(contract, itemCounts.getOrDefault(contract.getId(), 0L),
                        fixedFeeDue.get(contract.getId()), terminating.contains(contract.getId()), now))
                .toList();

        return PageResponse.of(new PageImpl<>(content, pageable, page.getTotalElements()));
    }

    private Map<Long, LocalDateTime> fixedFeeDue(List<Contract> contracts) {
        return fixedFeeDueReader.dueAt(contracts.stream().filter(Contract::isObligationAlive).toList());
    }

    /** 해지 요청이 처리 대기 중인 계약 — 한 번에 읽는다. */
    private Set<Long> terminating(List<Contract> contracts) {
        return terminationRequestRepository.findPendingByContractIds(contracts.stream().map(Contract::getId).toList()).keySet();
    }

    /**
     * 목록 순서 — 목록과 상세의 이전 · 다음이 같은 순서를 쓴다. 기한순은 고정 지급비 기한이 영업일 계산이라 DB 에서 정렬할 수 없다.
     * 한 브랜드의 계약만 다루므로 조건에 맞는 계약을 모두 읽어 정렬한다. 기한이 같거나 없으면 최근 작성순이다.
     */
    private List<Long> orderedIds(Long marketId, ContractTab tab, String keyword, LocalDate startDate, LocalDate endDate,
                                  ContractSortType sort, LocalDateTime now) {
        List<Long> ids = contractRepository.findOrderedIdsForSeller(marketId, tab == null ? ContractTab.ALL : tab,
                keyword, startDate, endDate, sort == null ? ContractSortType.CREATED_DESC : sort);
        if (sort != ContractSortType.DEADLINE_ASC || ids.isEmpty()) {
            return ids;
        }
        List<Contract> contracts = contractRepository.findAllById(ids);
        Map<Long, LocalDateTime> fixedFeeDue = fixedFeeDue(contracts);
        Set<Long> terminating = terminating(contracts);
        Map<Long, LocalDateTime> deadlines = new HashMap<>();
        contracts.forEach(c -> deadlines.put(c.getId(),
                ContractListItem.nextActionOf(c, fixedFeeDue.get(c.getId()), terminating.contains(c.getId()), now).deadlineAt()));
        return ids.stream()
                .sorted(Comparator.comparing(deadlines::get, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
    }

    private Page<Contract> deadlinePage(List<Long> ids, Pageable pageable) {
        int from = (int) Math.min(pageable.getOffset(), ids.size());
        List<Long> pageIds = ids.subList(from, Math.min(from + pageable.getPageSize(), ids.size()));
        if (pageIds.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, ids.size());
        }
        Map<Long, Contract> byId = contractRepository.findWithCreatorByIds(pageIds).stream()
                .collect(Collectors.toMap(Contract::getId, contract -> contract));
        return new PageImpl<>(pageIds.stream().map(byId::get).toList(), pageable, ids.size());
    }

    /** 행마다 items를 지연 로딩하면 20건 목록이 21번 쿼리된다 — 한 번에 묶어 센다. */
    private Map<Long, Long> countItems(List<Contract> contracts) {
        if (contracts.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = contracts.stream().map(Contract::getId).toList();
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : contractItemRepository.countByContractIds(ids)) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    /** 탭 카운트 + GNB 배지(설계서 4-4). */
    public ContractSummaryResponse getSummary(String sellerEmail) {
        Market market = accessGuard.resolveMarket(sellerEmail);

        Map<ContractStatus, Long> byStatus = new HashMap<>();
        for (Object[] row : contractRepository.countByStatus(market.getId())) {
            byStatus.put((ContractStatus) row[0], (Long) row[1]);
        }

        // 탭 묶음은 서버가 소유한다 — FE가 9종을 6탭으로 접는 규칙을 복제하지 않게 한다(설계서 1-3).
        Map<String, Long> tabCounts = new LinkedHashMap<>();
        for (ContractTab tab : ContractTab.countable()) {
            long sum = tab.getStatuses().stream()
                    .mapToLong(status -> byStatus.getOrDefault(status, 0L))
                    .sum();
            tabCounts.put(tab.name(), sum);
        }

        return new ContractSummaryResponse(tabCounts, contractRepository.countActionRequired(market.getId()),
                contractRepository.countMySignatureRequired(market.getId()));
    }

    /** 파트너 홈 「내 서명 필요」(1017 설계서 4-1) — {@code countActionRequired}의 서명 쪽 절반. */
    public long countMySignatureNeeded(Long marketId) {
        return contractRepository.countSigningAwaitingBrand(marketId);
    }

    /** 파트너 홈 「검토 반려」 — {@code countActionRequired}의 나머지 절반. */
    public long countReviewRejected(Long marketId) {
        long count = 0;
        for (Object[] row : contractRepository.countByStatus(marketId)) {
            if (row[0] == ContractStatus.REVIEW_REJECTED) {
                count += (Long) row[1];
            }
        }
        return count;
    }

    /** 상세(B2a~B8) — 조건·서명·상태·이력을 한 번에 내린다. */
    public ContractDetailResponse getContract(String sellerEmail, Long contractId) {
        return getContract(sellerEmail, contractId, null, null, null, null, null);
    }

    /**
     * 상세 + 목록 기준 이전 · 다음(통합 요청 D3) — 목록 조건(tab · keyword · 기간 · sort)이 하나라도 오면 같은 조건 · 정렬로 앞뒤 1건씩
     * 이웃을 고른다(공구 상세와 같은 방식). 조건이 없으면 navigation 은 비어 있다.
     */
    public ContractDetailResponse getContract(String sellerEmail, Long contractId, ContractTab tab, String keyword,
                                              LocalDate startDate, LocalDate endDate, ContractSortType sort) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        return detailAssembler.assemble(contract,
                navigation(market.getId(), contractId, tab, keyword, startDate, endDate, sort));
    }

    private ContractDetailResponse.Navigation navigation(Long marketId, Long contractId, ContractTab tab, String keyword,
                                                         LocalDate startDate, LocalDate endDate, ContractSortType sort) {
        boolean hasListContext = tab != null || sort != null || startDate != null || endDate != null
                || (keyword != null && !keyword.isBlank());
        if (!hasListContext) {
            return ContractDetailResponse.Navigation.NONE;
        }
        List<Long> ids = orderedIds(marketId, tab, keyword, startDate, endDate, sort, LocalDateTime.now());
        int index = ids.indexOf(contractId);
        if (index < 0) {
            // 현재 계약이 목록 조건에 맞지 않는다(그 사이 탭이 바뀌는 전이) — 근거 없는 이웃을 지어내지 않는다.
            return ContractDetailResponse.Navigation.NONE;
        }
        return new ContractDetailResponse.Navigation(index > 0 ? ids.get(index - 1) : null,
                index < ids.size() - 1 ? ids.get(index + 1) : null);
    }

    /**
     * 계약 문서 다운로드(§25-3 #3). 체결 전에는 운영자가 받는 계약서 생성본, 체결 후에는 체결 문서 2종이다
     * ({@link PartyContractDocuments}). 지금 받을 수 없는 종류이거나 아직 없으면 404다.
     */
    public ContractDocumentDownloadResponse getDocument(String sellerEmail, Long contractId,
                                                        ContractDocumentType documentType) {
        Market market = accessGuard.resolveMarket(sellerEmail);
        Contract contract = accessGuard.loadOwned(contractId, market);
        ContractDocument document = partyContractDocuments.find(contract, documentType)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_DOCUMENT_NOT_FOUND));

        return new ContractDocumentDownloadResponse(
                document.getDocumentType(),
                document.getDocumentType().getLabel(),
                contractDocumentStorage.download(document).downloadUrl(),
                document.getOriginalName(),
                document.getSizeBytes(),
                document.getContentType(),
                document.getUploadedAt());
    }

    /**
     * 표준 조항(모달 C1·C5) — 작성 화면은 항상 <b>현행</b> 버전을 읽는다.
     * 계약이 고정한 버전은 검토 요청 이후의 계약서 기준이지 작성 폼의 기준이 아니다(설계서 1-6).
     */
    public ContractClausesResponse getClauses(String sellerEmail) {
        accessGuard.resolveMarket(sellerEmail);

        ContractClauseVersion version = clauseVersionRepository
                .findFirstByStatusOrderByEffectiveDateDescIdDesc(ContractClauseVersionStatus.EFFECTIVE)
                .orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_CLAUSE_VERSION_NOT_FOUND));

        List<ContractClausesResponse.Clause> clauses = version.getClauses().stream()
                .map(clause -> new ContractClausesResponse.Clause(
                        clause.getCode(),
                        clause.getSummaryTitle(),
                        clause.getSummaryDescription(),
                        clause.getFullTitle(),
                        clause.getFullBody()))
                .toList();

        return new ContractClausesResponse(
                version.getId(), version.getVersionNumber(), version.getEffectiveDate(), clauses);
    }

    /** 작성 폼 선택지 — 연결됨 상대 전량 + 진열 상품 전량(설계서 4-1). */
    public ContractFormSourcesResponse getFormSources(String sellerEmail) {
        Market market = accessGuard.resolveMarket(sellerEmail);

        List<ContractFormSourcesResponse.Counterparty> counterparties =
                connectionRepository.findConnectedPairsByMarketId(market.getId()).stream()
                        .map(connection -> new ContractFormSourcesResponse.Counterparty(
                                connection.getCreator().getId(),
                                connection.getCreator().getShowroomName(),
                                connection.getId(),
                                connection.getCreator().getProfileImageUrl()))
                        .toList();

        List<Product> displayed = productRepository.findDisplayedByMarketId(market.getId());
        Map<Long, List<ContractFormSourcesResponse.Variant>> variantsByProduct = loadVariants(displayed);

        List<ContractFormSourcesResponse.ProductOption> products = displayed.stream()
                .map(product -> new ContractFormSourcesResponse.ProductOption(
                        product.getProductId(),
                        product.getName(),
                        product.getRegularPrice(),
                        product.getThumbnailUrl(),
                        variantsByProduct.getOrDefault(product.getProductId(), List.of())))
                .toList();

        return new ContractFormSourcesResponse(counterparties, products, proposalImporter.acceptedProposals(market, counterparties));
    }

    /** 옵션 행을 그리려면 상품 선택 즉시 옵션 목록이 필요하다 — 진열 상품 N건의 옵션을 한 번에 읽는다(옵션 계획서 3-1). */
    private Map<Long, List<ContractFormSourcesResponse.Variant>> loadVariants(List<Product> products) {
        if (products.isEmpty()) {
            return Map.of();
        }
        List<Long> productIds = products.stream().map(Product::getProductId).toList();
        return productVariantRepository.findByProductIdsOrderByVariantId(productIds).stream()
                .collect(Collectors.groupingBy(
                        variant -> variant.getProduct().getProductId(),
                        LinkedHashMap::new,
                        Collectors.mapping(this::toVariant, Collectors.toList())));
    }

    private ContractFormSourcesResponse.Variant toVariant(ProductVariant variant) {
        return new ContractFormSourcesResponse.Variant(
                variant.getVariantId(),
                variant.getName(),
                variant.getRegularPrice(),
                variant.getStock(),
                Boolean.TRUE.equals(variant.getIsRepresentative()));
    }
}
