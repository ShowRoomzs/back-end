package showroomz.api.admin.broadcast.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.QuickReply;
import showroomz.api.admin.broadcast.dto.AdminBroadcastDto.QuickReplyRequest;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.domain.message.entity.OperatorQuickReply;
import showroomz.domain.message.repository.OperatorQuickReplyRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 자주 쓰는 답변(68 계획 · AJ-53) — 누르면 글 쓰는 칸에 들어가는 글의 목록. 보내는 것은 화면이 평소처럼 한다. */
@Service
@RequiredArgsConstructor
@Transactional
public class AdminQuickReplyService {

    private final OperatorQuickReplyRepository replies;
    private final AdminOperatorResolver operators;

    @Transactional(readOnly = true)
    public List<QuickReply> list() {
        List<OperatorQuickReply> all = replies.findAllByOrderByNameAscIdAsc();
        Map<Long, String> names = operators.namesOf(all.stream().map(OperatorQuickReply::getUpdatedBy).distinct().toList());
        return all.stream().map(r -> toDto(r, names.get(r.getUpdatedBy()))).toList();
    }

    public QuickReply create(QuickReplyRequest request, Long operatorId) {
        String operatorName = operators.operatorName(operatorId);
        return toDto(replies.save(OperatorQuickReply.of(request.name().trim(), request.content().trim(), operatorId,
                LocalDateTime.now())), operatorName);
    }

    public QuickReply update(Long quickReplyId, QuickReplyRequest request, Long operatorId) {
        String operatorName = operators.operatorName(operatorId);
        OperatorQuickReply reply = load(quickReplyId);
        reply.change(request.name().trim(), request.content().trim(), operatorId, LocalDateTime.now());
        return toDto(reply, operatorName);
    }

    public void delete(Long quickReplyId, Long operatorId) {
        operators.operatorName(operatorId);
        replies.delete(load(quickReplyId));
    }

    private OperatorQuickReply load(Long id) {
        return replies.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.QUICK_REPLY_NOT_FOUND));
    }

    private static QuickReply toDto(OperatorQuickReply r, String operatorName) {
        return new QuickReply(r.getId(), r.getName(), r.getContent(), operatorName, r.getUpdatedAt());
    }
}
