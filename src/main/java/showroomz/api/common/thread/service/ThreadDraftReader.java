package showroomz.api.common.thread.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.common.thread.dto.MessageDraft;
import showroomz.domain.connection.entity.Connection;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.entity.ContractDraftSubmission;
import showroomz.domain.contract.repository.ContractDraftSubmissionRepository;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.contract.type.ContractDraftSubmissionStatus;
import showroomz.domain.message.entity.Message;
import showroomz.domain.message.entity.MessageThread;
import showroomz.domain.message.type.ParticipantType;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/** 대화방 메시지 → 그 메시지로 낸 콘텐츠 초안(Y-22). 파트너센터 · 스튜디오가 같이 쓴다. */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ThreadDraftReader {

    private final ContractDraftSubmissionRepository submissionRepository;
    private final ContractRepository contractRepository;

    /**
     * 메시지 id → 초안. 메시지 번호는 인플루언서가 적어 낸 값이라, 이 대화방의 브랜드 · 인플루언서가 맺은 계약의 초안만 싣는다.
     * 같은 메시지로 여러 번 냈으면 마지막 것이다.
     */
    public Map<Long, MessageDraft> read(MessageThread thread, Collection<Message> messages, ParticipantType viewer) {
        Connection pair = thread.getConnection();
        if (messages.isEmpty() || pair == null || pair.getMarket() == null || pair.getCreator() == null) {
            return Map.of();
        }
        List<ContractDraftSubmission> submissions = submissionRepository.findByThreadMessageIdInOrderByIdAsc(
                messages.stream().map(Message::getId).toList());
        if (submissions.isEmpty()) {
            return Map.of();
        }
        Map<Long, Contract> contracts = contractRepository.findAllById(submissions.stream()
                        .map(ContractDraftSubmission::getContractId).distinct().toList()).stream()
                .filter(c -> c.getCreator() != null && c.getCreator().getId().equals(pair.getCreator().getId())
                        && c.getMarket().getId().equals(pair.getMarket().getId()))
                .collect(Collectors.toMap(Contract::getId, Function.identity()));
        Map<Long, MessageDraft> drafts = new HashMap<>();
        for (ContractDraftSubmission s : submissions) {
            Contract contract = contracts.get(s.getContractId());
            if (contract != null) {
                drafts.put(s.getThreadMessageId(), new MessageDraft(s.getId(), contract.getId(), contract.getContractNumber(),
                        contract.getTitle(), s.getTitle(), s.getNote(), s.getStatus(), s.getStatus().getLabel(),
                        s.getSubmittedAt(), s.getReviewDueAt(), s.getDecidedAt(), s.getDecisionNote(),
                        viewer == ParticipantType.SELLER && s.getStatus() == ContractDraftSubmissionStatus.PENDING));
            }
        }
        return drafts;
    }
}
