package showroomz.domain.proposal.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.market.entity.Market;
import showroomz.domain.notification.service.NotificationCommand;
import showroomz.domain.notification.service.NotificationPublisher;
import showroomz.domain.notification.type.NotificationActorType;
import showroomz.domain.notification.type.NotificationTargetType;
import showroomz.domain.notification.type.NotificationType;
import showroomz.domain.proposal.entity.ProposalContact;
import showroomz.domain.proposal.entity.ProposalInviteLink;
import showroomz.domain.proposal.entity.ProposalLinkVisitor;
import showroomz.domain.proposal.repository.ProposalContactRepository;
import showroomz.domain.proposal.repository.ProposalSnapshotRepository;
import showroomz.global.config.properties.ProposalProperties;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.DetailedBusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.MaskingUtils;
import showroomz.global.utils.PersonalDataCipher;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 공구 전용 링크 제안을 연락처로 수락(69 계획 3-9) — 로그인 없이 이름 · 휴대폰 번호 · 인스타그램 아이디를 남긴다. 값은 암호화해 두고,
 * 풀어 보는 곳은 그 브랜드의 연락처 창과 보낸 사람 목록뿐이다(남긴 본인에게는 번호를 가려서만 보여 준다). 이름 · 번호 · 아이디는 로그에 남기지 않는다.
 */
@Service
@RequiredArgsConstructor
public class ProposalContactService {

    private static final Pattern NAME = Pattern.compile("^[가-힣A-Za-z ]{2,30}$");
    private static final Pattern PHONE = Pattern.compile("^010\\d{8}$");
    private static final Pattern INSTAGRAM_ID = Pattern.compile("^(?!\\.)(?!.*\\.\\.)[A-Za-z0-9._]{1,30}(?<!\\.)$");

    private final ProposalContactRepository contactRepository;
    private final ProposalSnapshotRepository snapshotRepository;
    private final ProposalLinkResolver linkResolver;
    private final ProposalLinkVisitors visitors;
    private final PersonalDataCipher cipher;
    private final ProposalProperties properties;
    private final NotificationPublisher notificationPublisher;

    /** {@code toString} 에 값이 드러나지 않게 한다. */
    public record Input(String name, String phone, String instagramId, boolean privacyAgreed, boolean thirdPartyAgreed) {
        @Override
        public String toString() {
            return "Input[masked]";
        }
    }

    public record Contact(Long contactId, String name, String phone, String instagramId, LocalDateTime acceptedAt, LocalDateTime purgeAt) {
        @Override
        public String toString() {
            return "Contact[contactId=" + contactId + "]";
        }
    }

    /**
     * 연락처를 남기고 수락한다. 같은 번호로 같은 제안서에 다시 남기면 새 내용으로 바꾼다 — 그 사실은 응답으로 알려 주지 않는다
     * (남의 번호로 확인할 수 있다).
     *
     * @param seenSnapshotId 화면에서 본 사본 — 그 사이 브랜드가 고쳤으면 409 {@code PROPOSAL_CONTENT_CHANGED}. null 이면 보지 않는다
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void accept(String rawCode, Input raw, Long seenSnapshotId, String visitorToken, LocalDateTime now) {
        if (!properties.isContactAcceptEnabled()) {
            throw new BusinessException(ErrorCode.PROPOSAL_CONTACT_CLOSED);
        }
        ProposalLinkResolver.Resolved found = linkResolver.resolve(rawCode, now);
        if (!found.isOpen()) {
            throw new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED);
        }
        ProposalInviteLink link = linkResolver.lockOpen(found.link().getId(), now).link();
        ProposalSnapshotContent content = snapshotRepository.findById(link.getSnapshotId()).map(ProposalSnapshotFactory::read)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_INVITE_CLOSED));
        if (!content.soldByExternalLink()) {
            throw new BusinessException(ErrorCode.PROPOSAL_CONTACT_CLOSED);
        }
        ProposalSendService.requireSeen(seenSnapshotId, link.getSnapshotId());
        Input input = normalizeAndValidate(raw);

        String phoneHash = cipher.hmac(input.phone());
        ProposalContact contact = contactRepository.findByProposalIdAndPhoneHash(link.getProposalId(), phoneHash).orElse(null);
        boolean first = contact == null;
        if (first) {
            contact = ProposalContact.of(link, phoneHash);
        }
        contact.write(link.getSnapshotId(), cipher.encrypt(input.name()), cipher.encrypt(input.phone()),
                cipher.encrypt(input.instagramId()), properties.getContactConsentVersion(), now);
        contactRepository.save(contact);
        visitors.contactLeft(link.getProposalId(), visitorToken, contact.getId(), now);
        if (first) {
            notifyLeft(contact, input.name(), content.name());
        }
    }

    /** 브랜드의 연락처 창 — 내 마켓 · 그 제안서의 것만. 지운 뒤에는 404. */
    @Transactional(readOnly = true)
    public Contact get(Market market, Long proposalId, Long contactId) {
        return contactRepository.findById(contactId)
                .filter(c -> Objects.equals(c.getMarketId(), market.getId()) && Objects.equals(c.getProposalId(), proposalId))
                .map(this::open)
                .orElseThrow(() -> new BusinessException(ErrorCode.PROPOSAL_CONTACT_NOT_FOUND));
    }

    /** 연락처를 남긴 브라우저에 보여 줄 가린 번호({@code 010-****-5678}) — 잇지 않았거나 지운 연락처면 null. */
    @Transactional(readOnly = true)
    public String maskedPhoneOf(ProposalLinkVisitor visitor) {
        return visitor.getContactId() == null ? null : contactRepository.findById(visitor.getContactId())
                .filter(c -> Objects.equals(c.getProposalId(), visitor.getProposalId()))
                .map(c -> MaskingUtils.maskPhoneNumber(cipher.decrypt(c.getPhoneEnc()))).orElse(null);
    }

    /** 풀어 읽는다 — 그 브랜드의 연락처 창과 보낸 사람 목록에서만 쓴다(AK-122). */
    public Contact open(ProposalContact c) {
        return new Contact(c.getId(), cipher.decrypt(c.getNameEnc()), cipher.decrypt(c.getPhoneEnc()),
                cipher.decrypt(c.getInstagramIdEnc()), c.getAcceptedAt(), c.getPurgeAt());
    }

    private static Input normalizeAndValidate(Input raw) {
        String name = raw.name() == null ? "" : raw.name().strip().replaceAll("\\s+", " ");
        String phone = raw.phone() == null ? "" : raw.phone().replaceAll("[\\s-]", "");
        String instagramId = raw.instagramId() == null ? "" : raw.instagramId().strip().replaceFirst("^@", "");
        List<ProposalViolation> violations = new ArrayList<>();
        if (!NAME.matcher(name).matches()) {
            violations.add(new ProposalViolation("name", "INVALID", "이름을 한글이나 영문으로 2자 이상 적어 주세요."));
        }
        if (!PHONE.matcher(phone).matches()) {
            violations.add(new ProposalViolation("phone", "INVALID", "010으로 시작하는 휴대폰 번호 11자리를 적어 주세요."));
        }
        if (!INSTAGRAM_ID.matcher(instagramId).matches()) {
            violations.add(new ProposalViolation("instagramId", "INVALID", "인스타그램 아이디를 확인해 주세요."));
        }
        if (!raw.privacyAgreed()) {
            violations.add(new ProposalViolation("privacyAgreed", "REQUIRED", "개인정보 수집 · 이용에 동의해 주세요."));
        }
        if (!raw.thirdPartyAgreed()) {
            violations.add(new ProposalViolation("thirdPartyAgreed", "REQUIRED", "개인정보 제3자 제공에 동의해 주세요."));
        }
        if (!violations.isEmpty()) {
            throw new DetailedBusinessException(ErrorCode.INVALID_INPUT_VALUE, ErrorCode.INVALID_INPUT_VALUE.getMessage(),
                    Map.of("violations", violations));
        }
        return new Input(name, phone, instagramId, true, true);
    }

    /** 이름은 연락처를 지울 때 알림에서도 지운다({@link ProposalContactEraser}). */
    private void notifyLeft(ProposalContact contact, String name, String proposalName) {
        notificationPublisher.publish(NotificationCommand
                .toSeller(contact.getMarketId(), NotificationType.PROPOSAL_CONTACT_LEFT)
                .actorType(NotificationActorType.CREATOR).actorName(name).emphasis(name)
                .title(name + "님이 제안을 수락했어요").body(proposalName + " · 연락처를 확인해 보세요")
                .targetType(NotificationTargetType.PROPOSAL).targetId(contact.getProposalId())
                .targetSub("proposalContact:" + contact.getId())
                .dedupKey(ProposalContactEraser.notificationKey(contact.getId())).build());
    }
}
