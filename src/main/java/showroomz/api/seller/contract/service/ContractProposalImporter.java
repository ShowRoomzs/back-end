package showroomz.api.seller.contract.service;

import showroomz.domain.proposal.entity.ProposalSnapshot;
import showroomz.domain.proposal.service.ProposalNames;
import showroomz.domain.proposal.service.ProposalCards;
import showroomz.domain.common.type.SampleFeeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.seller.contract.dto.ContractFormSourcesResponse;
import showroomz.api.seller.contract.dto.ContractUpdateRequest;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.connection.repository.ConnectionRepository;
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

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 계약 「제안서에서 가져오기」(61 설계서 9절) — 수락한 건의 사본을 계약 칸으로 옮긴다.
 * 희망 공구 기간은 글이라 날짜로 옮기지 않고 함께 보여 준다. 콘텐츠 의무 · 검수 · 2차 활용은 제안서에 없어 비우고 게시 유지만 30일로 둔다
 * (69 계획 3-3). 공구 전용 링크로 판매하는 제안은 계약하지 않는다.
 */
@Component
@RequiredArgsConstructor
public class ContractProposalImporter {

    /** 게시 유지 처음 값(생성규격 ⓖ). */
    static final int DEFAULT_POST_RETENTION_DAYS = 30;
    /** 제안서 샘플 「없음」 — {@code proposal.sample_type} NONE. */
    static final String NO_SAMPLE = "NONE";

    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ConnectionRepository connectionRepository;
    private final ProductVariantRepository variantRepository;

    public record Importable(ProposalSend send, Connection connection, ProposalSnapshotContent content) {
    }

    public record Imported(ContractUpdateRequest values, String proposalPeriodText) {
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
        if (content.soldByExternalLink()) {
            throw new BusinessException(ErrorCode.PROPOSAL_CONTRACT_NOT_ALLOWED);
        }
        return new Importable(send, connection, content);
    }

    /**
     * 칸 매핑(9-2). 옵션 행은 상품의 지금 옵션 전량 · 최소 물량은 비움. 계약은 아직 리워드율을 받으므로 1개당 금액으로 보낸 제안(사본 3판)의
     * 리워드는 비워 가져온다 — 계약이 금액을 받으면 옵션 번호로 옮긴다(71 계획 3-4).
     */
    public Imported toValues(Importable in) {
        ProposalSnapshotContent c = in.content();
        ProposalSnapshotContent.Conditions cond = c.conditions();
        List<ProposalSnapshotContent.Item> items = c.items() == null ? List.of() : c.items();
        Map<Long, List<ProductVariant>> variants = items.isEmpty() ? Map.of()
                : variantRepository.findByProductIdsOrderByVariantId(items.stream().map(ProposalSnapshotContent.Item::productId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.groupingBy(v -> v.getProduct().getProductId()));
        List<ContractUpdateRequest.Item> contractItems = items.stream().map(i -> new ContractUpdateRequest.Item(null, i.productId(),
                i.groupBuyPrice(), i.rewardRate(), variants.getOrDefault(i.productId(), List.of()).stream()
                .sorted(Comparator.comparing(ProductVariant::getVariantId))
                .map(v -> new ContractUpdateRequest.Option(v.getVariantId(), null)).toList())).toList();

        ProposalSnapshotContent.Sample sample = cond == null ? null : cond.sample();
        boolean sampleProvided = sample != null && sample.type() != null && !NO_SAMPLE.equals(sample.type());
        ContractUpdateRequest values = new ContractUpdateRequest(null, in.send().getCreatorId(),
                ProposalNames.groupBuyTitle(items.stream().map(ProposalSnapshotContent.Item::name).toList()), null, null,
                cond == null || cond.fixedFeeAmount() == null ? 0 : cond.fixedFeeAmount(), null, null,
                null, null, null, null, null, null, null, null, null,
                DEFAULT_POST_RETENTION_DAYS, sampleProvided, sampleProvided ? sample.composition() : null,
                sampleProvided ? SampleFeeType.of(sample.fee()) : null, sampleProvided ? sample.fee() : null, null,
                contractItems, in.send().getId());
        return new Imported(values, ProposalCards.periodText(c));
    }

    /** form-sources 의 acceptedProposals(9-1) — 내 마켓 · 수락 · 지금 연결된 인플루언서 · 쇼룸에서 판매 · 수락한 날이 가까운 순. */
    public List<ContractFormSourcesResponse.AcceptedProposal> acceptedProposals(Market market,
                                                                               List<ContractFormSourcesResponse.Counterparty> connected) {
        Map<Long, String> names = connected.stream().collect(Collectors.toMap(ContractFormSourcesResponse.Counterparty::creatorId,
                ContractFormSourcesResponse.Counterparty::showroomName, (a, b) -> a));
        List<ProposalSend> accepted = sendRepository.findByMarketIdAndStatusIn(market.getId(), List.of(ProposalSendStatus.ACCEPTED))
                .stream().filter(s -> s.getCreatorId() != null && names.containsKey(s.getCreatorId()))
                .sorted(Comparator.comparing(ProposalSend::getRespondedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
        Map<Long, ProposalSnapshotContent> contents = snapshotRepository
                .findAllById(accepted.stream().map(ProposalSend::getSnapshotId).distinct().toList()).stream()
                .collect(Collectors.toMap(ProposalSnapshot::getId, ProposalSnapshotFactory::read));
        return accepted.stream().filter(s -> contents.get(s.getSnapshotId()) != null && !contents.get(s.getSnapshotId()).soldByExternalLink())
                .map(s -> new ContractFormSourcesResponse.AcceptedProposal(s.getId(), contents.get(s.getSnapshotId()).title(),
                        s.getCreatorId(), names.get(s.getCreatorId()), s.getRespondedAt())).toList();
    }
}
