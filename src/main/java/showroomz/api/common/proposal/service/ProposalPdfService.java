package showroomz.api.common.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.contract.service.ContractPdfRenderer;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalInviteLinkRepository;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.domain.proposal.service.ProposalInviteService;
import showroomz.domain.proposal.service.ProposalInviteUrls;
import showroomz.domain.proposal.service.ProposalSnapshotContent;
import showroomz.domain.proposal.service.ProposalSnapshotFactory;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * 제안서 PDF(61 설계서 8-2) — 초대판(링크 · QR) · 브랜드가 보낸 건 · 스튜디오판(담당자 칸 · 회신 방법 없음). 로그인한 사람만 받는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProposalPdfService {

    static final int FILENAME_MAX = 80;

    private final ProposalPdfTemplate template;
    private final ContractPdfRenderer renderer;
    private final ProposalImageInliner imageInliner;
    private final ProposalInviteService inviteService;
    private final ProposalInviteUrls inviteUrls;
    private final ProposalInviteLinkRepository linkRepository;
    private final ProposalSendRepository sendRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final MarketRepository marketRepository;
    private final CreatorRepository creatorRepository;

    public record PdfFile(String filename, byte[] content) {

        public ResponseEntity<byte[]> toResponse() {
            String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + encoded)
                    .cacheControl(CacheControl.noStore())
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(content);
        }
    }

    /** 초대판 — 내 마켓의 코드만(닫힌 링크도 받을 수 있다 — 이미 건넨 문서를 다시 받는 일). */
    public PdfFile invitePdf(Market market, String code) {
        ProposalInviteLink link = inviteService.getMyLink(market, code);
        ProposalSnapshotContent content = content(link.getSnapshotId());
        ProposalSend send = link.getSendId() == null ? null : sendRepository.findById(link.getSendId()).orElse(null);
        String recipient = link.getRecipientHandle() == null ? null : "@" + link.getRecipientHandle();
        ProposalPdfTemplate.Edition edition = new ProposalPdfTemplate.Edition(recipient,
                send == null ? null : send.getLastSentAt(), send == null ? null : send.getReplyDeadlineAt(), link.getMessage(),
                inviteUrls.of(link.getCode()), imageInliner::toDataUri);
        return render(content, edition);
    }

    /** 브랜드가 보낸 건 — 링크로 보낸 건이면 그 링크의 QR 을 싣는다. */
    public PdfFile sellerSendPdf(Market market, Long sendId) {
        ProposalSend send = sendRepository.findById(sendId).filter(s -> Objects.equals(s.getMarketId(), market.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND));
        ProposalSnapshotContent content = content(send.getSnapshotId());
        String url = send.getInviteLinkId() == null ? null
                : linkRepository.findById(send.getInviteLinkId()).map(l -> inviteUrls.of(l.getCode())).orElse(null);
        return render(content, new ProposalPdfTemplate.Edition(recipientOf(send), send.getSentAt(), send.getReplyDeadlineAt(),
                send.getMessage(), url, imageInliner::toDataUri));
    }

    /** 스튜디오판 — 내 건만 · 취소된 건도 받은 때 사본이라 받을 수 있다(S18a). 담당자 칸 · 회신 방법은 뺀다. */
    public PdfFile creatorSendPdf(Creator creator, Long sendId) {
        ProposalSend send = sendRepository.findById(sendId).filter(s -> Objects.equals(s.getCreatorId(), creator.getId()))
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_SEND_NOT_FOUND));
        ProposalSnapshotContent content = ProposalSendViews.withoutContact(content(send.getSnapshotId()));
        return render(content, new ProposalPdfTemplate.Edition(creator.getShowroomName(), send.getSentAt(), send.getReplyDeadlineAt(),
                send.getMessage(), null, imageInliner::toDataUri));
    }

    private PdfFile render(ProposalSnapshotContent content, ProposalPdfTemplate.Edition edition) {
        String brand = content.brand() == null || content.brand().name() == null ? "브랜드" : content.brand().name();
        byte[] bytes;
        try {
            bytes = renderer.renderDocument(template.render(content, edition), brand + " · " + content.title());
        } catch (BusinessException e) {
            throw new BusinessException(ErrorCode.PROPOSAL_PDF_GENERATION_FAILED);
        }
        if (bytes == null) {
            throw new BusinessException(ErrorCode.PROPOSAL_PDF_GENERATION_FAILED);
        }
        return new PdfFile(filename(brand, content.title()), bytes);
    }

    private String recipientOf(ProposalSend send) {
        if (send.getCreatorId() != null) {
            return creatorRepository.findById(send.getCreatorId()).map(Creator::getShowroomName).orElse(null);
        }
        return send.getRecipientHandle() == null ? null : "@" + send.getRecipientHandle();
    }

    private ProposalSnapshotContent content(Long snapshotId) {
        return snapshotRepository.findById(snapshotId).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_NOT_FOUND));
    }

    /** {@code {브랜드}_{제목}_제안서.pdf} — 파일 이름에 못 쓰는 글자 · 줄바꿈은 _ · 80자에서 자름. */
    static String filename(String brand, String title) {
        String base = (brand + "_" + (title == null ? "" : title)).replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]", "_").strip();
        String suffix = "_제안서.pdf";
        int max = FILENAME_MAX - suffix.length();
        if (base.codePointCount(0, base.length()) > max) {
            base = base.substring(0, base.offsetByCodePoints(0, max));
        }
        return base + suffix;
    }
}
