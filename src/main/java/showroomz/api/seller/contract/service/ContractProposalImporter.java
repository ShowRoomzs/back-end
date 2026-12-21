package showroomz.api.seller.contract.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.api.seller.contract.dto.ContractUpdateRequest;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
import showroomz.domain.contract.type.SecondaryUsePeriodType;
import showroomz.domain.market.entity.Market;
import showroomz.domain.product.entity.ProductVariant;
import showroomz.domain.product.repository.ProductVariantRepository;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.domain.proposal.type.ProposalSendStatus;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 계약 「제안서에서 가져오기」(61 설계서 9절) — 수락한 건의 사본을 계약 칸으로 옮긴다.
 * 게시 유지는 「정하지 않음」이면 30일, 샘플은 「없음」이면 제공 안 함 · 나머지는 제공 + 구성(9-2 표 · 생성규격 v1.4 ⓖ ⓗ).
 */
@Component
@RequiredArgsConstructor
public class ContractProposalImporter {

    /** 계약 시작은 오늘 + 7일부터(ContractValidator H 리드타임) — 그보다 앞이면 기간을 비운다. */
    static final int LEAD_TIME_DAYS = 7;
    static final LocalTime START_TIME = LocalTime.of(10, 0);
    static final LocalTime END_TIME = LocalTime.of(23, 59, 59);
    public static final String DAYS_ONLY = "DAYS_ONLY";
    public static final String LEAD_TIME = "LEAD_TIME";
    /** 제안서 게시 유지 「정하지 않음」(null) → 계약 30일(생성규격 ⓖ 「제안서 값이 정하지 않음이면 30일」). */
    static final int DEFAULT_POST_RETENTION_DAYS = 30;
    /** 제안서 샘플 「없음」 — {@code proposal.sample_type} NONE. */
    static final String NO_SAMPLE = "NONE";

    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ConnectionRepository connectionRepository;
    private final ProductVariantRepository variantRepository;

    public record Importable(ProposalSend send, Connection connection, ProposalSnapshotContent content) {
    }

    public record Imported(ContractUpdateRequest values, String periodClearedReason) {
    }

    /** 공통 판정(9-1) — 내 건 · 수락 · 그 인플루언서와 지금 연결됨. 원본 제안서가 지워졌어도 된다(값은 사본). */
    public Importable require(Market market, Long sendId) {
        ProposalSend send = sendId == null ? null : sendRepository.findById(sendId)
                .filter(s -> Objects.equals(s.getMarketId(), market.getId())).orElse(null);
        if (send == null || send.getStatus() != ProposalSendStatus.ACCEPTED || send.getCreatorId() == null) {
            throw new BusinessException(ErrorCode.PROPOSAL_IMPORT_NOT_ALLOWED);
        }
        Connection connection = connectionRepository.findConnectedPair(market.getId(), send.getCreatorId())
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_IMPORT_NOT_ALLOWED));
        ProposalSnapshotContent content = snapshotRepository.findById(send.getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_IMPORT_NOT_ALLOWED));
        return new Importable(send, connection, content);
    }

    /** 칸 매핑(9-2). 옵션 행은 상품의 지금 옵션 전량 · 최소 물량은 비움. */
    public Imported toValues(Importable in, LocalDateTime now) {
        ProposalSnapshotContent c = in.content();
        ProposalSnapshotContent.Conditions cond = c.conditions();
        ProposalSnapshotContent.Period p = cond == null ? null : cond.period();
        LocalDateTime start = null;
        LocalDateTime end = null;
        LocalDate dueDate = null;
        String cleared = null;
        if (p == null || !"DATES".equals(p.type()) || p.start() == null || p.end() == null) {
            cleared = DAYS_ONLY;
        } else if (p.start().isBefore(KstDates.today(now).plusDays(LEAD_TIME_DAYS))) {
            cleared = LEAD_TIME;
        } else {
            start = KstDates.at(p.start(), START_TIME);
            end = KstDates.at(p.end(), END_TIME);
            dueDate = p.end();
        }

        List<ProposalSnapshotContent.Item> items = c.items() == null ? List.of() : c.items();
        Map<Long, List<ProductVariant>> variants = items.isEmpty() ? Map.of()
                : variantRepository.findByProductIdsOrderByVariantId(items.stream().map(ProposalSnapshotContent.Item::productId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.groupingBy(v -> v.getProduct().getProductId()));
        List<ContractUpdateRequest.Item> contractItems = items.stream().map(i -> new ContractUpdateRequest.Item(null, i.productId(),
                i.groupBuyPrice(), i.rewardRate(), variants.getOrDefault(i.productId(), List.of()).stream()
                .sorted(Comparator.comparing(ProductVariant::getVariantId))
                .map(v -> new ContractUpdateRequest.Option(v.getVariantId(), null)).toList())).toList();

        ProposalSnapshotContent.Content ct = c.content();
        boolean secondary = ct != null && Boolean.TRUE.equals(ct.secondaryUse());
        Integer retention = ct == null || ct.postRetentionDays() == null ? DEFAULT_POST_RETENTION_DAYS : ct.postRetentionDays();
        ProposalSnapshotContent.Sample sample = cond == null ? null : cond.sample();
        boolean sampleProvided = sample != null && sample.type() != null && !NO_SAMPLE.equals(sample.type());
        ContractUpdateRequest values = new ContractUpdateRequest(null, in.send().getCreatorId(), c.title(), start, end,
                cond == null || cond.fixedFeeAmount() == null ? 0 : cond.fixedFeeAmount(), null, null,
                ct == null ? null : ct.feed(), ct == null ? null : ct.reels(), ct == null ? null : ct.story(), dueDate,
                secondary, secondary ? SecondaryUsePeriodType.FIXED : null, secondary ? ct.secondaryUseMonths() : null,
                ct == null ? null : ct.preReview(), null,
                retention, sampleProvided, sampleProvided ? sample.composition() : null, null,
                contractItems, in.send().getId());
        return new Imported(values, cleared);
    }

    /** form-sources 의 acceptedProposals(9-1) — 내 마켓 · 수락 · 지금 연결된 인플루언서 · 수락한 날이 가까운 순. */
    public List<ContractFormSourcesResponse.AcceptedProposal> acceptedProposals(Market market,
                                                                               List<ContractFormSourcesResponse.Counterparty> connected) {
        Map<Long, String> names = connected.stream().collect(Collectors.toMap(ContractFormSourcesResponse.Counterparty::creatorId,
                ContractFormSourcesResponse.Counterparty::showroomName, (a, b) -> a));
        List<ProposalSend> accepted = sendRepository.findByMarketIdAndStatusIn(market.getId(), List.of(ProposalSendStatus.ACCEPTED))
                .stream().filter(s -> s.getCreatorId() != null && names.containsKey(s.getCreatorId()))
                .sorted(Comparator.comparing(ProposalSend::getRespondedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        Map<Long, String> titles = snapshotRepository.findAllById(accepted.stream().map(ProposalSend::getSnapshotId).distinct().toList())
                .stream().collect(Collectors.toMap(s -> s.getId(), s -> ProposalSnapshotFactory.read(s).title()));
        return accepted.stream().map(s -> new ContractFormSourcesResponse.AcceptedProposal(s.getId(), titles.get(s.getSnapshotId()),
                s.getCreatorId(), names.get(s.getCreatorId()), s.getRespondedAt())).toList();
    }
}
