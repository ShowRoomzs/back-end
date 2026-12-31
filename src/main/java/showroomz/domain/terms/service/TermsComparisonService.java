package showroomz.domain.terms.service;

import org.springframework.stereotype.Component;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.type.TermsContentFormat;
import showroomz.domain.terms.vo.TermsChanges;

import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 약관 버전 비교(68 계획 · AJ-42) — 어드민 버전 상세 · 등록 전 미리보기 · 공개 시행 예정 API 가 함께 쓴다. 등록한 본문은 바뀌지 않으므로 버전 쌍마다
 * 한 번만 계산한다(문서 8개의 버전 수만큼이라 비우지 않는다).
 */
@Component
public class TermsComparisonService {

    private final Map<String, TermsChanges> cache = new ConcurrentHashMap<>();

    /** @return 앞 버전이 없으면(첫 버전) null */
    public TermsChanges compare(TermsVersion previous, TermsVersion version) {
        if (previous == null || version == null) {
            return null;
        }
        return cache.computeIfAbsent(previous.getId() + ":" + version.getId() + ":" + previous.getContent().hashCode()
                + ":" + version.getContent().hashCode(), key -> TermsDiff.compare(previous.getContent(),
                previous.getContentFormat(), version.getContent(), version.getContentFormat(), version.getDocument().getType()));
    }

    /** 저장하지 않은 본문(정리된 HTML)을 마지막 버전과 견준다. */
    public TermsChanges preview(TermsVersion previous, String content) {
        return previous == null ? null : TermsDiff.compare(previous.getContent(), previous.getContentFormat(), content,
                TermsContentFormat.HTML, previous.getDocument().getType());
    }

    /** 이 버전의 바로 앞 버전 — 등록 취소한 버전은 건너뛴다. {@code version} 이 null 이면 마지막 버전. */
    public static Optional<TermsVersion> previousOf(Collection<TermsVersion> versions, TermsVersion version) {
        return versions.stream().filter(v -> !v.isCanceled())
                .filter(v -> version == null || (!v.getId().equals(version.getId()) && v.getId() < version.getId()))
                .max(Comparator.comparing(TermsVersion::getEffectiveDate).thenComparing(TermsVersion::getId));
    }
}
