package showroomz.domain.common;

import jakarta.persistence.Column;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDateTime;

@Getter
@MappedSuperclass
@EntityListeners(AuditingEntityListener.class)
public abstract class BaseTimeEntity {

    @CreatedDate
    @Column(updatable = false)
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime modifiedAt;

    /** 하위 행만 바뀐 저장도 이 행의 수정으로 남긴다 — 수정 시각과 {@code @Version} 이 함께 오른다(값은 감사 리스너가 다시 적는다). */
    protected void markModified(LocalDateTime now) {
        this.modifiedAt = now;
    }
}
