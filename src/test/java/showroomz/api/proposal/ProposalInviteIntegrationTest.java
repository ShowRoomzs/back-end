package showroomz.api.proposal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import showroomz.api.admin.creator.dto.CreatorApplicationRejectRequest;
import showroomz.api.admin.creator.type.CreatorRejectionReasonType;
import showroomz.domain.connection.type.ConnectionStatus;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.user.entity.Users;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 제안 링크 — 복사 · 공개 조회 · 가입 신청 · 승인 · 반려 · PDF(61 설계서 P3 · 69 계획 3 · 4단계). */
class ProposalInviteIntegrationTest extends ProposalLinkTestSupport {

    @org.springframework.beans.factory.annotation.Autowired
    private showroomz.api.creator.auth.service.PendingApplicantInviteBinder inviteBinder;

    @Test
    @DisplayName("[링크 복사] — 안내문 · 회신 기한 · 다시 복사해도 같은 코드 · 공개 조회는 로그인 없이 · 닫으면 CLOSED · 새 링크 만들기로만 다시")
    void copyViewCloseRenew() throws Exception {
        long proposalId = createProposal("봄 공구");
        String code = json(copy(proposalId).andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value(containsString("/invite/")))
                .andExpect(jsonPath("$.replyDeadlineAt").exists())
                .andExpect(jsonPath("$.guideText.text").value(startsWith("안녕하세요.\n퓨어랩 MD 김민지입니다.")))
                .andExpect(jsonPath("$.guideText.overLimit").value(false))).get("code").asText();
        assertThat(copyCode(proposalId)).isEqualTo(code);

        open(code.toLowerCase(), null).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(jsonPath("$.state").value("OPEN")).andExpect(jsonPath("$.viewerState").value("NONE"))
                .andExpect(jsonPath("$.brand.name").value("퓨어랩"))
                .andExpect(jsonPath("$.proposalName").value(NAME))
                .andExpect(jsonPath("$.saleMethod").value("SHOWROOM"))
                .andExpect(jsonPath("$.proposal.contact.name").value("김민지"))
                .andExpect(jsonPath("$.products[0].detailAvailable").value(true));
        open("ZZZZZZZZ", null).andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("NOT_FOUND")).andExpect(jsonPath("$.brand").doesNotExist());

        closeLink(proposalId).andExpect(status().isNoContent());
        open(code, null).andExpect(jsonPath("$.state").value("CLOSED"))
                .andExpect(jsonPath("$.brand.name").value("퓨어랩")).andExpect(jsonPath("$.proposalName").value(NAME))
                .andExpect(jsonPath("$.proposal").doesNotExist());
        copy(proposalId).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROPOSAL_PUBLIC_LINK_CLOSED"));
        String renewed = json(postJson(PROPOSALS + "/" + proposalId + "/public-link/renew", brandToken, Map.of())
                .andExpect(status().isOk())).get("code").asText();
        assertThat(renewed).isNotEqualTo(code);
        open(code, null).andExpect(jsonPath("$.state").value("CLOSED"));
        open(renewed, null).andExpect(jsonPath("$.state").value("OPEN"));
        // 열린 링크가 있으면 새로 만들지 않는다
        postJson(PROPOSALS + "/" + proposalId + "/public-link/renew", brandToken, Map.of())
                .andExpect(jsonPath("$.code").value(renewed));

        getAs(PROPOSALS + "/" + proposalId + "/guide-text", brandToken).andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value(containsString("(제안 링크)"))).andExpect(jsonPath("$.limit").value(1000));
    }

    @Test
    @DisplayName("처음인 사람 — NEED_APPLICATION · 코드 실은 신청 → 심사 중 · 보낸 사람에는 없고 신청 인원만 1 · 승인되면 연결 + 수락 + 메일 · 알림은 수락 하나")
    void applyAndApprove() throws Exception {
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        String code = copyCode(proposalId);
        Users applicant = consumer("mint");

        claim(code, applicant).andExpect(status().isOk()).andExpect(jsonPath("$.outcome").value("NEED_APPLICATION"));
        applicationService.apply(applicant.getId(), application("mint.haru", code));
        claim(code, applicant).andExpect(jsonPath("$.outcome").value("APPLICATION_PENDING"));
        assertThat(applicationService.getApplicationDetail(pendingApplicationId(applicant)).getInvitingBrands()).singleElement()
                .satisfies(b -> {
                    assertThat(b.brandName()).isEqualTo("퓨어랩");
                    assertThat(b.proposalId()).isEqualTo(proposalId);
                });
        assertThat(sendRepository.findAll()).isEmpty();
        assertThat(detail(proposalId).at("/publicLink/appliedCount").asLong()).isEqualTo(1);
        assertThat(detail(proposalId).get("recipientCount").asLong()).isZero();

        // 심사 중에 링크를 닫아도 승인되면 수락된다
        closeLink(proposalId).andExpect(status().isNoContent());
        approve(applicant);

        Creator created = creatorRepository.findByUser_Id(applicant.getId()).orElseThrow();
        ProposalSend accepted = sendRepository.findAll().get(0);
        assertThat(accepted.getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED);
        assertThat(accepted.getChannel()).isEqualTo(ProposalSendChannel.PUBLIC_LINK);
        assertThat(accepted.getCreatorId()).isEqualTo(created.getId());
        assertThat(accepted.getThreadId()).isNotNull();
        assertThat(connectionRepository.findAll().get(0).getStatus()).isEqualTo(ConnectionStatus.CONNECTED);
        assertThat(notifications(NotificationType.PROPOSAL_ACCEPTED)).hasSize(1);
        assertThat(notifications(NotificationType.CONNECTION_ACCEPTED)).isEmpty();
        assertThat(notifications(NotificationType.CONNECTION_REQUESTED)).isEmpty();
        verify(mailService).sendOnboardingResult(anyString(), org.mockito.ArgumentMatchers.argThat(
                mail -> mail.plainBody().contains("퓨어랩 브랜드 제안을 수락했어요")));
        // 닫힌 링크를 다시 열어도 자기 결과가 보인다
        Users creatorUser = userRepository.findById(applicant.getId()).orElseThrow();
        claim(code, creatorUser).andExpect(jsonPath("$.outcome").value("ACCEPTED"))
                .andExpect(jsonPath("$.threadId").value(accepted.getThreadId()));
    }

    @Test
    @DisplayName("심사 중 스튜디오 로그인에 실은 초대 코드 — 403 은 그대로 · 신청에 묶여 승인되면 수락 · 코드가 없거나 틀려도 로그인 응답은 같다(12-26 요청 4-11)")
    void pendingApplicantBindsInviteOnLogin() throws Exception {
        long proposalId = createProposal("겨울 보습 라인 공구 제안");
        String code = copyCode(proposalId);
        Users applicant = consumer("mint");
        applicationService.apply(applicant.getId(), application("mint.haru", null));
        var login = new showroomz.api.creator.auth.service.PendingApplicantLoginException(applicant.getId());

        assertThat(inviteBinder.bind(login, null, null)).isSameAs(login);
        var unknown = inviteBinder.bind(login, "nope-nope", null);
        assertThat(unknown.getErrorCode()).isEqualTo(login.getErrorCode());
        assertThat(detail(proposalId).at("/publicLink/appliedCount").asLong()).isZero();

        for (int i = 0; i < 2; i++) { // 여러 번 로그인해도 한 번만 묶인다
            var bound = inviteBinder.bind(login, " " + code + " ", null);
            assertThat(bound.getErrorCode()).isEqualTo(login.getErrorCode());
            assertThat(((showroomz.global.error.exception.DetailedBusinessException) bound).getDetails())
                    .containsEntry("inviteOutcome", "APPLICATION_PENDING");
        }
        assertThat(detail(proposalId).at("/publicLink/appliedCount").asLong()).isEqualTo(1);

        approve(applicant);
        assertThat(sendRepository.findAll()).singleElement()
                .satisfies(s -> assertThat(s.getStatus()).isEqualTo(ProposalSendStatus.ACCEPTED));
    }

    @Test
    @DisplayName("반려 → 수락하지 않음 · 링크는 열린 채 · 신청 인원은 그대로 · 다시 신청해도 1명")
    void rejected() throws Exception {
        long proposalId = createProposal("봄 공구");
        String code = copyCode(proposalId);
        Users applicant = consumer("rose");
        applicationService.apply(applicant.getId(), application("rose.day", code));

        CreatorApplicationRejectRequest reject = new CreatorApplicationRejectRequest();
        reject.setRejectReasonType(CreatorRejectionReasonType.OTHER);
        reject.setApplicantNotice("모집 분야와 맞지 않습니다.");
        applicationService.reject(pendingApplicationId(applicant), reject, brand.seller().getId());

        assertThat(sendRepository.findAll()).isEmpty();
        assertThat(notificationRepository.findAll().stream().filter(n -> n.getType().name().startsWith("PROPOSAL"))).isEmpty();
        open(code, null).andExpect(jsonPath("$.state").value("OPEN"));
        // 반려된 사람도 살아 있는 링크로는 바로 다시 신청할 수 있다(AF-25)
        claim(code, applicant).andExpect(jsonPath("$.outcome").value("NEED_APPLICATION"));
        applicationService.apply(applicant.getId(), application("rose.day", code));
        assertThat(detail(proposalId).at("/publicLink/appliedCount").asLong()).isEqualTo(1);
    }

    @Test
    @DisplayName("PDF — 브랜드(링크 QR) · 스튜디오판 · 이름은 상품으로 · no-store · 남의 건 404 · 초대 PDF 는 없앴다")
    void pdfEndpoints() throws Exception {
        org.mockito.Mockito.doReturn("%PDF-1.4".getBytes()).when(renderer).renderDocument(anyString(), anyString());
        long proposalId = createProposal("브랜드만 보는 메모");
        String code = copyCode(proposalId);
        getAs(PROPOSALS + "/invites/" + code + "/pdf", brandToken).andExpect(status().isNotFound());

        long sendId = longAt(claim(code, creator.getUser()).andExpect(status().isOk()), "sendId");
        getAs("/v1/seller/proposal-sends/" + sendId + "/pdf", brandToken).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CONTENT_TYPE, "application/pdf"))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION, containsString("filename*=UTF-8''")));
        verify(renderer).renderDocument(org.mockito.ArgumentMatchers.argThat(html -> html.contains("studio.test/invite/" + code)
                && !html.contains("브랜드만 보는 메모")), eq("퓨어랩 · " + NAME));

        getAs("/v1/creator/proposal-sends/" + sendId + "/pdf", creatorToken).andExpect(status().isOk());
        Creator other = creator("다른 인플루언서", "other_inf");
        getAs("/v1/creator/proposal-sends/" + sendId + "/pdf", creatorTokenOf(other)).andExpect(status().isNotFound());

        org.mockito.Mockito.doThrow(new showroomz.global.error.exception.BusinessException(
                showroomz.global.error.exception.ErrorCode.CONTRACT_PDF_GENERATION_FAILED)).when(renderer).renderDocument(anyString(), anyString());
        getAs("/v1/seller/proposal-sends/" + sendId + "/pdf", brandToken).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("PROPOSAL_PDF_GENERATION_FAILED"));
    }
}
