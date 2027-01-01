package showroomz.api.seller.proposal.service;

import java.util.stream.Stream;
import java.util.Comparator;
import showroomz.domain.proposal.type.ProposalSendChannel;
import showroomz.domain.proposal.service.ProposalContactService;
import showroomz.domain.proposal.repository.ProposalLinkVisitorRepository;
import showroomz.domain.proposal.repository.ProposalContactRepository;
import showroomz.domain.proposal.entity.ProposalContact;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.seller.proposal.dto.ProposalRecipientItem;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.repository.CreatorRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.domain.proposal.entity.ProposalSend;
import showroomz.domain.proposal.repository.ProposalSendRepository;
import showroomz.domain.proposal.type.ProposalRecipientTab;
import showroomz.domain.proposal.type.ProposalSendStatus;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 「한 사람 = 한 줄」(61 설계서 0-3 · 2-4) — {@code recipient_key} 별 최신 건만. 쿼리 2번(최신 id 묶음 → 행)이고 창 함수는 쓰지 않는다.
 * 숫자(수락 · 거절)도 이 줄에서 센다 — 같은 사람에게 거절 뒤 다시 보내 수락받으면 수락 1로 센다(Q1).
 */
@Component
@RequiredArgsConstructor
public class ProposalRecipientReader {

    private final ProposalSendRepository sendRepository;
    private final CreatorRepository creatorRepository;
    private final UserRepository userRepository;
    private final ProposalContactRepository contactRepository;
    private final ProposalLinkVisitorRepository visitorRepository;
    private final ProposalContactService contactService;

    /** 제안서마다 사람별 최신 건(최근 보낸 순). */
    public Map<Long, List<ProposalSend>> latestPerRecipient(Collection<Long> proposalIds) {
        if (proposalIds.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = sendRepository.findLatestIdsPerRecipientIn(proposalIds);
        if (ids.isEmpty()) {
            return Map.of();
        }
        // 아이디로 보낸 건 · 가입 신청자 건(1230 이전)은 목록에 올리지 않는다 — 가입한 인플루언서만(AK-86).
        return sendRepository.findByIdInOrderByIdDesc(ids).stream().filter(s -> s.getCreatorId() != null)
                .collect(Collectors.groupingBy(ProposalSend::getProposalId));
    }

    public List<ProposalSend> latestPerRecipient(Long proposalId) {
        return latestPerRecipient(List.of(proposalId)).getOrDefault(proposalId, List.of());
    }

    public static long count(List<ProposalSend> latest, ProposalSendStatus status, LocalDateTime now) {
        return latest.stream().filter(s -> s.displayStatus(now) == status).count();
    }

    public static Map<ProposalRecipientTab, Long> tabs(List<ProposalSend> latest, LocalDateTime now) {
        Map<ProposalRecipientTab, Long> tabs = new EnumMap<>(ProposalRecipientTab.class);
        for (ProposalRecipientTab tab : ProposalRecipientTab.values()) {
            tabs.put(tab, latest.stream().filter(s -> tab.getStatuses().contains(s.displayStatus(now))).count());
        }
        return tabs;
    }

    /** 줄 조립 — 받는 사람(입점 · 미가입 · 신청자)을 한 번에 읽는다. keyword 는 이름 · @handle 부분 일치. */
    public List<ProposalRecipientItem> toItems(List<ProposalSend> sends, String keyword, LocalDateTime now) {
        Map<Long, Creator> creators = creatorRepository.findAllById(sends.stream().map(ProposalSend::getCreatorId)
                        .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(Creator::getId, Function.identity()));
        Map<Long, Users> users = userRepository.findAllById(sends.stream()
                        .filter(s -> s.getCreatorId() == null && s.getApplicantUserId() != null)
                        .map(ProposalSend::getApplicantUserId).distinct().toList()).stream()
                .collect(Collectors.toMap(Users::getId, Function.identity()));
        String q = normalizeKeyword(keyword);
        return sends.stream()
                .map(s -> new ProposalRecipientItem(s.getId(), null, recipientOf(s, creators, users), s.getChannel(), s.getSentAt(),
                        s.displayStatus(now), s.getStatusAt(), s.getReplyDeadlineAt(), s.isReplyUntilClosed(),
                        s.getStatus() == ProposalSendStatus.ACCEPTED ? s.getThreadId() : null, null))
                .filter(i -> q == null || matches(i.recipient(), q))
                .toList();
    }

    /**
     * 보낸 사람 = 보낸 건 + 링크에서 연락처를 남긴 사람, 최근 순(P4a · P4h · P4j). 연락처는 이름 · 번호로 찾는다 — 번호는 암호문이라 제안서 하나의
     * 연락처를 모두 풀어 견준다.
     */
    public List<ProposalRecipientItem> merged(List<ProposalSend> sends, List<ProposalContact> contacts, String keyword, LocalDateTime now) {
        String q = normalizeKeyword(keyword);
        List<ProposalRecipientItem> contactItems = contacts.stream().map(contactService::open).map(c -> new ProposalRecipientItem(null, c.contactId(),
                        new ProposalRecipientItem.Recipient("CONTACT", null, null, c.name(), null, true, false),
                        ProposalSendChannel.PUBLIC_LINK, c.acceptedAt(), ProposalSendStatus.ACCEPTED, c.acceptedAt(), null, false, null,
                        new ProposalRecipientItem.ContactInfo(c.phone(), c.instagramId(), c.purgeAt())))
                .filter(i -> q == null || matches(i.recipient(), q) || phoneMatches(i.contact().phone(), q)).toList();
        return Stream.concat(toItems(sends, keyword, now).stream(), contactItems.stream())
                .sorted(Comparator.comparing(ProposalRecipientItem::sentAt, Comparator.reverseOrder())).toList();
    }

    /** 제안서마다 링크에서 답한 수 — 연 브라우저 · 거절 · 남아 있는 연락처. */
    public Map<Long, LinkCounts> linkCounts(Collection<Long> proposalIds) {
        if (proposalIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Long> contacts = contactRepository.countByProposalIds(proposalIds).stream()
                .collect(Collectors.toMap(ProposalContactRepository.Count::getProposalId, ProposalContactRepository.Count::getTotal));
        Map<Long, ProposalLinkVisitorRepository.Counts> visitors = visitorRepository.countByProposalIds(proposalIds).stream()
                .collect(Collectors.toMap(ProposalLinkVisitorRepository.Counts::getProposalId, Function.identity()));
        return proposalIds.stream().distinct().collect(Collectors.toMap(Function.identity(), id -> {
            ProposalLinkVisitorRepository.Counts v = visitors.get(id);
            return new LinkCounts(v == null ? 0 : v.getOpened(), v == null ? 0 : v.getDeclined(), contacts.getOrDefault(id, 0L));
        }));
    }

    public record LinkCounts(long opened, long declined, long contacts) {
    }

    private static String normalizeKeyword(String keyword) {
        return keyword == null || keyword.isBlank() ? null : keyword.strip().toLowerCase(Locale.ROOT).replaceFirst("^@", "");
    }

    private static boolean matches(ProposalRecipientItem.Recipient r, String q) {
        return (r.name() != null && r.name().toLowerCase(Locale.ROOT).contains(q))
                || (r.handle() != null && r.handle().toLowerCase(Locale.ROOT).contains(q));
    }

    /** 「010-1234」처럼 적어도 찾는다 — 하이픈 · 빈칸은 빼고 숫자만 남을 때만 번호로 본다. */
    private static boolean phoneMatches(String phone, String q) {
        String digits = q.replaceAll("[\\s-]", "");
        return !digits.isEmpty() && digits.chars().allMatch(Character::isDigit) && phone.contains(digits);
    }

    private static ProposalRecipientItem.Recipient recipientOf(ProposalSend s, Map<Long, Creator> creators, Map<Long, Users> users) {
        if (s.getCreatorId() != null) {
            Creator c = creators.get(s.getCreatorId());
            if (c == null) {
                return new ProposalRecipientItem.Recipient("CREATOR", s.getCreatorId(), null, "탈퇴한 쇼룸", null, false, true);
            }
            String image = c.getProfileImageUrl() != null ? c.getProfileImageUrl()
                    : c.getUser() == null ? null : c.getUser().getProfileImageUrl();
            return new ProposalRecipientItem.Recipient("CREATOR", c.getId(), c.getShowroomAddress(),
                    c.isWithdrawn() ? "탈퇴한 쇼룸" : c.getShowroomName(), c.isWithdrawn() ? null : image, false, c.isWithdrawn());
        }
        if (s.getRecipientHandle() != null) {
            return new ProposalRecipientItem.Recipient("HANDLE", null, s.getRecipientHandle(), "@" + s.getRecipientHandle(),
                    null, true, false);
        }
        Users u = s.getApplicantUserId() == null ? null : users.get(s.getApplicantUserId());
        return new ProposalRecipientItem.Recipient("APPLICANT", null, null,
                u == null || u.getNickname() == null ? "가입 신청자" : u.getNickname(), u == null ? null : u.getProfileImageUrl(),
                true, false);
    }
}
