package showroomz.domain.message.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.message.entity.OperatorQuickReply;

import java.util.List;

public interface OperatorQuickReplyRepository extends JpaRepository<OperatorQuickReply, Long> {

    List<OperatorQuickReply> findAllByOrderByNameAscIdAsc();
}
