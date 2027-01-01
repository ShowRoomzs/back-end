package showroomz.api.common.proposal.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalLinkResolver;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.type.ProposalSaleMethod;

import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Predicate;

@Schema(description = "제안 링크 공개 조회(69 계획 3-10) — CLOSED 면 브랜드 · 제안서 이름 · 회신 기한 · 내 답만, NOT_FOUND 면 state 말고는 모두 null")
public record ProposalInviteViewResponse(
        @Schema(description = "OPEN(답할 수 있음) · CLOSED(링크 닫힘 · 회신 기한 지남) · NOT_FOUND(없는 코드 · 지운 제안서 · 이용할 수 없는 브랜드)")
        ProposalLinkResolver.State state,
        @Schema(description = "이 제안에 내가 한 답 — NONE · DECLINED(거절함) · CONTACT_LEFT(연락처로 수락함) · APPLICATION_PENDING(가입 심사 중) · "
                + "ACCEPTED(수락함). 링크가 닫혀도 이 값으로 결과 화면을 보여 준다") ProposalInviteService.ViewerState viewerState,
        @Schema(description = "답한 때 — 거절한 날 · 수락한 날", nullable = true) LocalDateTime answeredAt,
        @Schema(description = "[ACCEPTED] 스레드", nullable = true) Long threadId,
        @Schema(description = "[CONTACT_LEFT] 이 브라우저에서 남긴 휴대폰 번호 — 가린 값. 링크가 닫혀도 준다. 연락처를 지웠거나 잇기 전에 남긴 것이면 null",
                example = "010-****-5678", nullable = true) String contactPhoneMasked,
        Brand brand,
        @Schema(description = "제안서 이름", example = "수분 크림 60ml 외 2종 공구 제안") String proposalName,
        @Schema(description = "회신 기한 — 「링크를 닫을 때까지」면 null(「마감 전까지」)", nullable = true) LocalDateTime replyDeadlineAt,
        @Schema(description = "회신 기한이 날짜 없이 링크를 닫을 때까지인가") Boolean replyUntilClosed,
        @Schema(description = "[CLOSED] 링크는 열려 있지만 회신 기한이 지난 것인가 — 브랜드가 다시 복사하면 답할 수 있게 된다. 브랜드가 닫은 링크는 false",
                nullable = true) Boolean deadlinePassed,
        @Schema(description = "[OPEN] 지금 내용의 사본 번호 — 수락 · 연락처 남기기에 그대로 보낸다", example = "512", nullable = true) Long snapshotId,
        @Schema(description = "[OPEN] 판매 방식 — SHOWROOM 이면 [수락] → 로그인, EXTERNAL_LINK 면 [수락] → 연락처", nullable = true)
        ProposalSaleMethod saleMethod,
        @Schema(description = "[OPEN] 연락처를 받는 중인가 — false 면 연락처 화면을 열지 않는다", nullable = true) Boolean contactAcceptEnabled,
        @Schema(description = "[OPEN] 제안서 내용 — 담당자 이름 · 이메일 · (보여 주기 켰을 때) 전화 포함", nullable = true)
        ProposalSnapshotContent proposal,
        @Schema(description = "[OPEN] 상품마다 상세를 열 수 있는가 — 미진열 · 삭제된 상품은 false", nullable = true) List<ProductState> products) {

    @Schema(name = "ProposalInviteBrand")
    public record Brand(Long marketId, String name, String logoUrl) {
    }

    @Schema(name = "ProposalInviteProductState")
    public record ProductState(Long productId, boolean detailAvailable) {
    }

    public static ProposalInviteViewResponse of(ProposalInviteService.InviteView v, Predicate<Long> detailAvailable,
                                                boolean contactAcceptEnabled) {
        ProposalLinkResolver.Resolved r = v.resolved();
        ProposalSnapshotContent c = v.content();
        if (r.link() == null || c == null) {
            return new ProposalInviteViewResponse(ProposalLinkResolver.State.NOT_FOUND, ProposalInviteService.ViewerState.NONE, null,
                    null, null, null, null, null, null, null, null, null, null, null, null);
        }
        Brand brand = new Brand(r.market().getId(), r.market().getMarketName(), r.market().getMarketImageUrl());
        LocalDateTime deadline = r.link().getReplyDeadlineAt();
        boolean deadlinePassed = r.link().isOpen() && !r.isOpen();
        if (!r.isOpen()) {
            return new ProposalInviteViewResponse(r.state(), v.viewerState(), v.answeredAt(), v.threadId(), v.contactPhoneMasked(), brand, c.name(), deadline,
                    deadline == null, deadlinePassed, null, null, null, null, null);
        }
        return new ProposalInviteViewResponse(r.state(), v.viewerState(), v.answeredAt(), v.threadId(), v.contactPhoneMasked(), brand, c.name(), deadline,
                deadline == null, deadlinePassed, r.link().getSnapshotId(), c.saleMethod(), contactAcceptEnabled, c.withoutTitle(), c.items() == null ? List.of()
                : c.items().stream().map(i -> new ProductState(i.productId(), detailAvailable.test(i.productId()))).toList());
    }
}
