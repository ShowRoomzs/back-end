package showroomz.global.privacy;

import org.springframework.data.repository.Repository;

/** 저장만 있다 — 수정 · 삭제 메서드를 두지 않는다(AF-42 「운영자가 지우거나 고칠 수 없게」). */
public interface AdminPrivacyAccessLogRepository extends Repository<AdminPrivacyAccessLog, Long> {

    AdminPrivacyAccessLog save(AdminPrivacyAccessLog log);
}
