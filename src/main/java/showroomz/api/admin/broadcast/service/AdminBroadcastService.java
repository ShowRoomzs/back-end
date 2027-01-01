package showroomz.api.admin.broadcast.service;

import org.springframework.data.domain.Sort;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.Candidate;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.Candidates;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.Detail;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.Item;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.Recipient;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.SendRequest;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.api.admin.thread.service.AdminThreadAccess;
import showroomz.api.admin.thread.type.AdminChannelTab;
import showroomz.domain.groupbuy.repository.GroupBuyRepository;
import showroomz.domain.groupbuy.type.GroupBuyStatus;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.entity.OperatorBroadcast;
import showroomz.domain.message.entity.OperatorBroadcastAttachment;
import showroomz.domain.message.entity.OperatorBroadcastRecipient;
import showroomz.domain.message.repository.MessageThreadRepository;
import showroomz.domain.message.repository.OperatorBroadcastAttachmentRepository;
import showroomz.domain.message.repository.OperatorBroadcastRecipientRepository;
import showroomz.domain.message.repository.OperatorBroadcastRecipientRepository.Count;
import showroomz.domain.message.repository.OperatorBroadcastRecipientRepository.Row;
import showroomz.domain.message.repository.OperatorBroadcastRepository;
import showroomz.domain.message.type.ParticipantType;
import showroomz.global.dto.PageResponse;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** 운영팀 전체 메시지(68 계획 · AJ-52) — 여러 운영팀 채널에 같은 글을 「공지」 카드로 남긴다. 고치기 · 지우기 · 예약은 없다. */
@Service
@RequiredArgsConstructor
public class AdminBroadcastService {

    private static final Comparator<Recipient> ORDER = Comparator.comparing(Recipient::tab)
            .thenComparing(Recipient::name, Comparator.nullsLast(Comparator.naturalOrder())).thenComparing(Recipient::threadId);

    private final OperatorBroadcastRepository broadcasts;
    private final OperatorBroadcastRecipientRepository recipients;
    private final OperatorBroadcastAttachmentRepository attachments;
    private final AdminBroadcastAttachmentService attachmentService;
    private final AdminBroadcastSender sender;
    private final MessageThreadRepository threads;
    private final GroupBuyRepository groupBuys;
    private final AdminOperatorResolver operators;
    private final PlatformTransactionManager transactionManager;

    @Transactional(readOnly = true)
    public Candidates candidates() {
        Set<Long> sellingMarkets = new HashSet<>(groupBuys.findMarketIdsByStatuses(GroupBuyStatus.SELLING));
        Set<Long> sellingCreators = new HashSet<>(groupBuys.findCreatorIdsByStatuses(GroupBuyStatus.SELLING));
        Map<Boolean, List<Candidate>> byBrand = threads.findAllOperatorChannels().stream()
                .filter(t -> AdminThreadAccess.memberStatusOf(t).isWritable())
                .collect(Collectors.partitioningBy(AdminBroadcastService::isBrand, Collectors.mapping(
                        t -> new Candidate(t.getId(), AdminThreadAccess.memberNameOf(t),
                                (isBrand(t) ? sellingMarkets : sellingCreators).contains(AdminThreadAccess.memberIdOf(t))),
                        Collectors.collectingAndThen(Collectors.toList(), rows -> rows.stream().sorted(Comparator
                                .comparing(Candidate::name, Comparator.nullsLast(Comparator.naturalOrder()))
                                .thenComparing(Candidate::threadId)).toList()))));
        return new Candidates(byBrand.get(true), byBrand.get(false));
    }

    public record SendOutcome(Item item, boolean created) {
    }

    /** 저장까지만 기다리고 나누어 보내는 일은 뒤에서 이어진다. 같은 멱등키면 처음 것을 돌려준다. */
    public SendOutcome send(SendRequest request, Long operatorId) {
        operators.operatorName(operatorId);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        OperatorBroadcast existing = broadcasts.findByClientKey(request.clientKey()).orElse(null);
        if (existing != null) {
            return new SendOutcome(items(List.of(existing)).get(0), false);
        }
        OperatorBroadcast saved;
        try {
            saved = transaction.execute(status -> create(request, operatorId));
        } catch (DataIntegrityViolationException e) {
            // 같은 요청이 동시에 두 번 왔다 — 먼저 저장된 것이 답이다.
            OperatorBroadcast first = broadcasts.findByClientKey(request.clientKey()).orElseThrow(() -> e);
            return new SendOutcome(items(List.of(first)).get(0), false);
        }
        Item item = items(List.of(saved)).get(0);
        sender.sendAsync(saved.getId());
        return new SendOutcome(item, true);
    }

    private OperatorBroadcast create(SendRequest request, Long operatorId) {
        List<OperatorBroadcastAttachment> files = attachmentService.loadForSend(request.attachmentIds(), operatorId);
        // 고르는 사이에 탈퇴한 회원은 빼고 보낸다 — 응답의 받은 곳 수가 실제로 보내는 수다.
        List<MessageThread> targets = threads.findOperatorChannelsByIdIn(new HashSet<>(request.threadIds())).stream()
                .filter(t -> AdminThreadAccess.memberStatusOf(t).isWritable()).toList();
        if (targets.isEmpty()) {
            throw new BusinessException(ErrorCode.BROADCAST_RECIPIENT_REQUIRED);
        }
        OperatorBroadcast broadcast = broadcasts.saveAndFlush(OperatorBroadcast.of(request.clientKey(), request.title().trim(),
                request.content().trim(), operatorId, LocalDateTime.now()));
        recipients.saveAll(targets.stream().map(t -> OperatorBroadcastRecipient.of(broadcast.getId(), t.getId(),
                isBrand(t) ? ParticipantType.SELLER : ParticipantType.CREATOR)).toList());
        for (int i = 0; i < files.size(); i++) {
            files.get(i).attachTo(broadcast.getId(), i);
        }
        return broadcast;
    }

    @Transactional(readOnly = true)
    public PageResponse<Item> list(PagingRequest paging) {
        Page<OperatorBroadcast> page = broadcasts.findAll(paging.toPageable(Sort.by(Sort.Direction.DESC, "id")));
        return new PageResponse<>(items(page.getContent()), page);
    }

    @Transactional(readOnly = true)
    public Detail detail(Long broadcastId) {
        OperatorBroadcast broadcast = broadcasts.findById(broadcastId)
                .orElseThrow(() -> new BusinessException(ErrorCode.BROADCAST_NOT_FOUND));
        Map<Boolean, List<Recipient>> byRead = recipients.findRows(broadcastId).stream().collect(Collectors.partitioningBy(
                Row::getReadYn, Collectors.mapping(AdminBroadcastService::toRecipient, Collectors.toList())));
        return new Detail(items(List.of(broadcast)).get(0), broadcast.getContent(),
                attachments.findByBroadcastIdOrderBySortOrderAsc(broadcastId).stream().map(AdminBroadcastAttachmentService::toDto).toList(),
                byRead.get(false).stream().sorted(ORDER).toList(), byRead.get(true).stream().sorted(ORDER).toList());
    }

    private List<Item> items(Collection<OperatorBroadcast> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, List<Count>> counts = recipients.countByBroadcastIds(rows.stream().map(OperatorBroadcast::getId).toList())
                .stream().collect(Collectors.groupingBy(Count::getBroadcastId));
        Map<Long, String> names = operators.namesOf(rows.stream().map(OperatorBroadcast::getSentBy).distinct().toList());
        return rows.stream().map(b -> {
            List<Count> mine = counts.getOrDefault(b.getId(), List.of());
            long brands = total(mine, ParticipantType.SELLER);
            long influencers = total(mine, ParticipantType.CREATOR);
            long read = mine.stream().mapToLong(Count::getReadCount).sum();
            return new Item(b.getId(), b.getTitle(), b.getSentAt(), names.get(b.getSentBy()), brands, influencers, read,
                    brands + influencers - read);
        }).toList();
    }

    private static long total(List<Count> counts, ParticipantType party) {
        return counts.stream().filter(c -> c.getParty() == party).mapToLong(Count::getTotal).sum();
    }

    private static Recipient toRecipient(Row r) {
        return new Recipient(r.getThreadId(), r.getParty() == ParticipantType.SELLER ? AdminChannelTab.BRAND : AdminChannelTab.INFLUENCER,
                r.getName(), r.getPersonName(), r.getPhoneNumber());
    }

    private static boolean isBrand(MessageThread thread) {
        return AdminThreadAccess.tabOf(thread) == AdminChannelTab.BRAND;
    }
}
