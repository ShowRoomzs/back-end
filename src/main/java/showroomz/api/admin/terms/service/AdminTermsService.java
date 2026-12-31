package showroomz.api.admin.terms.service;

import showroomz.domain.terms.type.TermsTarget;
import showroomz.domain.settlement.service.AfterCommit;
import showroomz.domain.notification.service.NotificationBroadcastService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.terms.dto.AdminTermsContentPreviewRequest;
import showroomz.api.admin.terms.dto.AdminTermsContentPreviewResponse;
import showroomz.api.admin.terms.dto.AdminTermsDocumentDetailResponse;
import showroomz.api.admin.terms.dto.AdminTermsListRequest;
import showroomz.api.admin.terms.dto.AdminTermsListResponse;
import showroomz.api.admin.terms.dto.AdminTermsPageResponse;
import showroomz.api.admin.terms.dto.AdminTermsTypeCount;
import showroomz.api.admin.terms.dto.AdminTermsVersionDetailResponse;
import showroomz.api.admin.terms.dto.AdminTermsVersionHistoryResponse;
import showroomz.api.admin.terms.dto.AdminTermsVersionRegisterRequest;
import showroomz.api.admin.terms.type.AdminTermsTypeFilter;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.terms.entity.TermsDocument;
import showroomz.domain.terms.entity.TermsVersion;
import showroomz.domain.terms.repository.TermsDocumentRepository;
import showroomz.domain.terms.repository.TermsVersionRepository;
import showroomz.domain.terms.service.TermsComparisonService;
import showroomz.domain.terms.service.TermsContentSanitizer;
import showroomz.domain.terms.type.TermsContentFormat;
import showroomz.domain.terms.type.TermsDocumentStatus;
import showroomz.domain.terms.type.TermsType;
import showroomz.domain.terms.type.TermsVersionNumber;
import showroomz.domain.terms.type.TermsVersionStatus;
import showroomz.global.dto.PaginationInfo;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 어드민 약관·정책 관리 (기획 §21).
 *
 * <p>문서 8개는 정해져 있고({@code TermsDocumentKey} · 68 계획 AJ-41) 수정·삭제 API를 두지 않는다. 원문을 고칠 수 없는 이유는 동의 기록이 "동의한 버전"을 참조하기
 * 때문이며, 개정은 오직 새 버전 등록으로만 이뤄진다. 과거 버전은 조회 전용으로 영구 보관한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminTermsService {

    /** 시행일은 한국 날짜 기준이다 — 시행일 00:00 전환도 KST다 (기획 §21-6) */
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");

    private static final String UNKNOWN_OPERATOR = "운영자";

    /** 시행일 오름차순 — 표시 버전 선택·이전/다음 이동이 모두 이 순서를 쓴다 */
    private static final Comparator<TermsVersion> ASCENDING = Comparator
            .comparing(TermsVersion::getEffectiveDate)
            .thenComparing(TermsVersion::getId);

    private final TermsDocumentRepository termsDocumentRepository;
    private final TermsVersionRepository termsVersionRepository;
    private final SellerRepository sellerRepository;
    private final NotificationBroadcastService notificationBroadcast;
    private final TermsComparisonService termsComparison;

    /**
     * 버전 등록 — 등록 후 상태는 시행 예정이다 (기획 §21-5). 살아 있는 버전(등록 취소를 뺀 것)이 없으면 <b>첫 버전</b>이라 고지 기간 · 개정 사유 ·
     * 알림이 없고 내일부터 시행할 수 있다. 버전이 한 번도 없던 문서의 번호는 언제나 v1.0이다(68 계획 · AJ-41).
     */
    @Transactional
    public Long registerVersion(Long documentId, AdminTermsVersionRegisterRequest request, Long operatorId) {
        TermsDocument document = findDocument(documentId);

        // 구버전 문서는 새 버전을 붙일 대상이 아니다 — 목록에서도 관리 열을 비운다 (기획 §21-3)
        if (document.isSuperseded()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "구버전 문서에는 새 버전을 등록할 수 없습니다.");
        }

        List<TermsVersion> versions = termsVersionRepository.findAllByDocumentId(documentId);
        boolean first = versions.stream().allMatch(TermsVersion::isCanceled);
        if (!first && request.getUnfavorableChange() == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "불리한 변경 여부는 필수 입력값입니다.");
        }
        String requestedNumber = request.getVersionNumber();
        String versionNumber = versions.isEmpty() && (requestedNumber == null || requestedNumber.isBlank())
                ? TermsVersionNumber.FIRST_VERSION : normalizeVersionNumber(requestedNumber);
        if (versions.isEmpty() && !TermsVersionNumber.FIRST_VERSION.equals(versionNumber)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "문서의 첫 버전 번호는 1.0입니다.");
        }
        validateEffectiveDate(request.getEffectiveDate());

        validateVersionNumber(documentId, versionNumber, versions);
        validateEffectiveDateOrder(request.getEffectiveDate(), versions);
        boolean unfavorable = !first && Boolean.TRUE.equals(request.getUnfavorableChange());
        LocalDate noticedOn = LocalDate.now(KST);
        if (!first) {
            validateNoticePeriod(request.getEffectiveDate(), noticedOn, unfavorable);
        }
        String content = sanitizeContent(request.getContent());
        String revisionReason = revisionReasonOf(document, first, request.getRevisionReason());

        TermsVersion version = termsVersionRepository.save(TermsVersion.builder()
                .revisionReason(revisionReason)
                .document(document)
                .versionNumber(versionNumber)
                .effectiveDate(request.getEffectiveDate())
                .content(content)
                .contentFormat(TermsContentFormat.HTML)
                .registeredBy(operatorId)
                .unfavorableChange(unfavorable)
                .noticedOn(noticedOn)
                .build());

        // 문서의 대상 모두에게 화면 알림(C11 · 68 계획 AJ-7 · AK-9) — 첫 버전은 개정이 아니다. 이메일은 보내지 않는다.
        if (!first) {
            Long docId = document.getId();
            String name = document.getName();
            TermsTarget target = document.getTarget();
            LocalDate effective = request.getEffectiveDate();
            AfterCommit.run(() -> notificationBroadcast.termsChanged(docId, name, target, effective));
        }
        return version.getId();
    }

    /**
     * 시행 예정 버전의 등록 취소(68 계획 · AJ-9) — 시행일 00:00 전까지 · 사유는 받지 않는다. 등록할 때 알림을 보낸 버전이면(앞 버전이
     * 있었으면) 같은 곳에 취소 알림을 보낸다. 첫 버전도 취소할 수 있고 알림은 없다. 취소한 번호는 다시 쓰지 않는다.
     */
    @Transactional
    public void cancelVersion(Long documentId, Long versionId, Long operatorId) {
        TermsDocument document = findDocument(documentId);
        List<TermsVersion> versions = termsVersionRepository.findAllByDocumentId(documentId);
        TermsVersion target = versions.stream().filter(v -> v.getId().equals(versionId)).findFirst()
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA, "존재하지 않는 버전입니다."));
        boolean notified = TermsComparisonService.previousOf(versions, target).isPresent();
        LocalDate today = LocalDate.now(KST);
        if (termsVersionRepository.cancelScheduled(target.getId(), operatorId,
                java.time.LocalDateTime.now(KST), today) == 0) {
            throw new BusinessException(ErrorCode.TERMS_VERSION_CANCEL_NOT_ALLOWED);
        }
        if (notified) {
            Long docId = document.getId();
            String name = document.getName();
            TermsTarget audience = document.getTarget();
            AfterCommit.run(() -> notificationBroadcast.termsChangeCanceled(docId, name, audience));
        }
    }

    /**
     * 본문 미리보기(12-03 수정요청 D-3) — 등록할 때와 같은 정리를 거친 HTML 을 돌려준다. 등록 후에는 고칠 수 없으므로 화면은 이 결과를
     * 그대로 그려 확인받는다. 저장하지 않는다. 문서를 함께 보내면 마지막 버전과 바뀐 곳도 돌려준다(68 계획 · AJ-42).
     */
    public AdminTermsContentPreviewResponse previewContent(AdminTermsContentPreviewRequest request) {
        String content = sanitizeContent(request.content());
        TermsVersion last = request.documentId() == null ? null : TermsComparisonService.previousOf(
                termsVersionRepository.findAllByDocumentId(findDocument(request.documentId()).getId()), null).orElse(null);
        return new AdminTermsContentPreviewResponse(content, TermsContentFormat.HTML,
                last == null ? null : last.getDisplayVersion(), termsComparison.preview(last, content));
    }

    /**
     * 개정 사유(68 계획 · AJ-8) — 소비자 이용약관(이용 약관 · 소비자 대상) · 서비스 운영정책의 새 버전만 필수다. 나머지 문서와 첫 버전은 칸이
     * 없으니 받아도 저장하지 않는다.
     */
    static String revisionReasonOf(TermsDocument document, boolean first, String raw) {
        boolean required = !first && (document.getType() == TermsType.OPERATION_POLICY
                || (document.getType() == TermsType.TERMS_OF_SERVICE && document.getTarget() == TermsTarget.USER));
        if (!required) {
            return null;
        }
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "개정 사유를 입력해 주세요.");
        }
        return raw.trim();
    }

    /** 허용 태그만 남긴다(12-03 수정요청 D-1). 정리 뒤 보이는 글자가 없으면 등록하지 않는다. */
    private String sanitizeContent(String raw) {
        String sanitized = TermsContentSanitizer.sanitize(raw);
        if (TermsContentSanitizer.isBlank(sanitized)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "본문에 표시할 내용이 없습니다. 허용 태그(h1~h4 · p · ul · li · table · tr · th · td · br · strong) 밖의 내용은 지워집니다.");
        }
        return sanitized;
    }

    /** 목록 — 문서 1건 = 1행 (기획 §21-3) */
    public AdminTermsPageResponse getDocuments(AdminTermsListRequest request, PagingRequest pagingRequest) {
        // 정렬은 유형 순 → 등록 순 고정이라 페이징 요청의 정렬은 쓰지 않는다 (기획 §21-3)
        Pageable pageable = pagingRequest.toPageable(Sort.unsorted());
        TermsType type = request.getType().getType();
        String keyword = request.getKeyword();

        Page<TermsDocument> documentPage = termsDocumentRepository.findAdminDocumentList(type, keyword, pageable);
        Map<Long, List<TermsVersion>> versionsByDocument = findVersionsOf(documentPage.getContent());

        List<AdminTermsListResponse> content = documentPage.getContent().stream()
                .map(document -> {
                    List<TermsVersion> versions = versionsByDocument.getOrDefault(document.getId(), List.of());
                    TermsVersion displayVersion = pickDisplayVersion(versions);
                    TermsVersion scheduled = displayVersion != null && displayVersion.isEffective()
                            ? versions.stream().filter(TermsVersion::isScheduled).sorted(ASCENDING).findFirst().orElse(null)
                            : null;
                    return AdminTermsListResponse.of(document, displayVersion,
                            resolveDocumentStatus(document, displayVersion)).withScheduled(scheduled);
                })
                .toList();

        return AdminTermsPageResponse.builder()
                .content(content)
                .pageInfo(new PaginationInfo(documentPage))
                .typeCounts(buildTypeCounts(keyword))
                .scheduledCount(termsDocumentRepository.countScheduledDocuments(type, keyword))
                .supersededCount(termsDocumentRepository.countSupersededDocuments(type, keyword))
                .build();
    }

    /** 문서 상세 — 시행 원문 + 버전 이력 (기획 §21-4) */
    public AdminTermsDocumentDetailResponse getDocument(Long documentId) {
        TermsDocument document = findDocument(documentId);

        List<TermsVersion> versions = termsVersionRepository
                .findAllByDocumentIdOrderByEffectiveDateDescIdDesc(documentId);
        TermsVersion displayVersion = pickDisplayVersion(versions);
        TermsDocumentStatus status = resolveDocumentStatus(document, displayVersion);
        Map<Long, String> registrants = resolveRegistrantNames(
                versions.stream().map(TermsVersion::getRegisteredBy).toList());

        long pastVersionCount = versions.stream()
                .filter(version -> version.getStatus() == TermsVersionStatus.PAST)
                .count();

        return AdminTermsDocumentDetailResponse.builder()
                .documentId(document.getId())
                .documentKey(document.getDocumentKey())
                .name(document.getName())
                .type(document.getType())
                .typeName(document.getType().getDisplayName())
                .target(document.getTarget())
                .targetName(document.getTarget().getDisplayName())
                .status(status)
                .statusName(status.getDisplayName())
                .versionNumber(displayVersion == null ? null : displayVersion.getVersionNumber())
                .version(displayVersion == null ? null : displayVersion.getDisplayVersion())
                .effectiveDate(displayVersion == null ? null : displayVersion.getEffectiveDate())
                .registrantName(displayVersion == null ? null : registrantName(registrants, displayVersion))
                .content(displayVersion == null ? null : displayVersion.getContent())
                .contentFormat(displayVersion == null ? null : displayVersion.getContentFormat())
                .pastVersionCount(pastVersionCount)
                .versions(versions.stream()
                        .map(version -> AdminTermsVersionHistoryResponse.of(version, registrantName(registrants, version)))
                        .toList())
                .canRegisterNewVersion(!document.isSuperseded())
                .build();
    }

    /** 버전 상세 (기획 §21-4) — 조회 전용이라 액션이 없다. */
    public AdminTermsVersionDetailResponse getVersion(Long documentId, Long versionId) {
        TermsDocument document = findDocument(documentId);

        List<TermsVersion> versions = new ArrayList<>(termsVersionRepository.findAllByDocumentId(documentId));
        versions.sort(ASCENDING);

        int index = indexOf(versions, versionId);
        TermsVersion version = versions.get(index);
        TermsVersion previous = index > 0 ? versions.get(index - 1) : null;
        TermsVersion next = index < versions.size() - 1 ? versions.get(index + 1) : null;

        Map<Long, String> registrants = resolveRegistrantNames(version.getCanceledBy() == null
                ? List.of(version.getRegisteredBy()) : List.of(version.getRegisteredBy(), version.getCanceledBy()));

        TermsVersion compared = TermsComparisonService.previousOf(versions, version).orElse(null);
        return AdminTermsVersionDetailResponse.builder()
                .documentId(document.getId())
                .documentKey(document.getDocumentKey())
                .comparedVersion(compared == null ? null : compared.getDisplayVersion())
                .changes(termsComparison.compare(compared, version))
                .documentName(document.getName())
                .type(document.getType())
                .typeName(document.getType().getDisplayName())
                .target(document.getTarget())
                .targetName(document.getTarget().getDisplayName())
                .versionId(version.getId())
                .versionNumber(version.getVersionNumber())
                .version(version.getDisplayVersion())
                .status(version.getStatus())
                .statusName(version.getStatus().getDisplayName())
                .effectiveStartDate(version.getEffectiveDate())
                // 시행 기간의 끝은 실제로 교체된 버전에만 있다 — 시행중 버전의 끝은 아직 열려 있다
                .effectiveEndDate(version.getStatus() == TermsVersionStatus.PAST && next != null
                        ? next.getEffectiveDate().minusDays(1) : null)
                .content(version.getContent())
                .contentFormat(version.getContentFormat())
                .registrantName(registrantName(registrants, version))
                .registeredAt(version.getCreatedAt())
                .nextVersion(next == null ? null : next.getDisplayVersion())
                .replacedAt(next == null ? null : next.getEffectiveDate())
                .previousVersionId(previous == null ? null : previous.getId())
                .nextVersionId(next == null ? null : next.getId())
                .unfavorableChange(version.isUnfavorableChange())
                .noticedOn(version.getNoticedOn())
                .revisionReason(version.getRevisionReason())
                .canceledAt(version.getCanceledAt())
                .canceledByName(version.getCanceledBy() == null ? null : registrants.get(version.getCanceledBy()))
                .build();
    }

    /**
     * 목록·상세의 표시 버전 (기획 §21-3) — 시행중 1개, 없으면 가장 이른 시행 예정,
     * 그마저 없으면(구버전 문서) 마지막 과거 버전을 보여 준다.
     */
    private TermsVersion pickDisplayVersion(List<TermsVersion> versions) {
        if (versions.isEmpty()) {
            return null;
        }

        List<TermsVersion> ascending = versions.stream().filter(v -> !v.isCanceled()).sorted(ASCENDING).toList();
        if (ascending.isEmpty()) {
            return null;    // 등록 취소한 버전만 있다 — 「등록된 버전 없음」
        }

        return ascending.stream().filter(TermsVersion::isEffective).findFirst()
                .or(() -> ascending.stream().filter(TermsVersion::isScheduled).findFirst())
                .orElse(ascending.get(ascending.size() - 1));
    }

    private TermsDocumentStatus resolveDocumentStatus(TermsDocument document, TermsVersion displayVersion) {
        if (document.isSuperseded()) {
            return TermsDocumentStatus.SUPERSEDED;
        }
        if (displayVersion == null) {
            return TermsDocumentStatus.NO_VERSION;
        }
        return switch (displayVersion.getStatus()) {
            case EFFECTIVE -> TermsDocumentStatus.EFFECTIVE;
            case SCHEDULED -> TermsDocumentStatus.SCHEDULED;
            case PAST -> TermsDocumentStatus.SUPERSEDED;
            case CANCELED -> TermsDocumentStatus.NO_VERSION;
        };
    }

    private Map<Long, List<TermsVersion>> findVersionsOf(List<TermsDocument> documents) {
        if (documents.isEmpty()) {
            return Map.of();
        }

        List<Long> documentIds = documents.stream().map(TermsDocument::getId).toList();
        return termsVersionRepository.findAllByDocumentIdInOrderByEffectiveDateAscIdAsc(documentIds).stream()
                .collect(Collectors.groupingBy(version -> version.getDocument().getId()));
    }

    private List<AdminTermsTypeCount> buildTypeCounts(String keyword) {
        Map<TermsType, Long> counts = termsDocumentRepository.countByTypeGroup(keyword);

        List<AdminTermsTypeCount> typeCounts = new ArrayList<>();
        long total = 0L;
        for (AdminTermsTypeFilter filter : AdminTermsTypeFilter.values()) {
            if (filter.getType() == null) {
                continue;
            }
            long count = counts.getOrDefault(filter.getType(), 0L);
            total += count;
            typeCounts.add(AdminTermsTypeCount.of(filter, count));
        }
        typeCounts.add(0, AdminTermsTypeCount.of(AdminTermsTypeFilter.ALL, total));

        return typeCounts;
    }

    /**
     * 버전 번호 정규화 (기획 §21-5) — 접두 v는 필드 밖 표기이고 값에는 숫자와 점만 담긴다.
     * 클라이언트 제한은 우회 가능하므로 서버에서 다시 검증한다.
     */
    private String normalizeVersionNumber(String rawVersionNumber) {
        if (rawVersionNumber == null || rawVersionNumber.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "버전 번호는 필수 입력값입니다.");
        }
        String versionNumber = rawVersionNumber.trim();

        if (versionNumber.startsWith("v") || versionNumber.startsWith("V")) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "버전 번호에 접두 v는 포함하지 않습니다. 숫자와 점만 입력해 주세요. (예: 3.2)");
        }
        if (!TermsVersionNumber.isValidFormat(versionNumber)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "버전 번호는 숫자와 점만 사용할 수 있습니다. (예: 3.2)");
        }
        return versionNumber;
    }

    /** 중복·역행 번호는 서버에서 막는다 (기획 §21-5) */
    private void validateVersionNumber(Long documentId, String versionNumber, List<TermsVersion> versions) {
        if (termsVersionRepository.existsByDocumentIdAndVersionNumber(documentId, versionNumber)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    String.format("이미 등록된 버전 번호입니다. (v%s)", versionNumber));
        }

        TermsVersionNumber candidate = TermsVersionNumber.of(versionNumber);
        for (TermsVersion existing : versions) {
            if (candidate.compareTo(TermsVersionNumber.of(existing.getVersionNumber())) <= 0) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        String.format("새 버전은 기존 버전보다 높은 번호여야 합니다. (기존 v%s)",
                                existing.getVersionNumber()));
            }
        }
    }

    /**
     * 시행일은 오늘 이후만 받는다 (기획 §21-5) — 과거 시행일은 이미 시행됐어야 할 문서를 뒤늦게
     * 등록하는 셈이라 동의 기록과 어긋난다. 오늘도 받지 않는다(시행일 00:00이 이미 지났다).
     */
    private void validateEffectiveDate(LocalDate effectiveDate) {
        if (!effectiveDate.isAfter(LocalDate.now(KST))) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "시행일은 오늘 이후 날짜만 선택할 수 있습니다.");
        }
    }

    /** 개정 고지 기간 — 시행 7일 전, 이용자에게 불리한 변경은 30일 전(확정 정책 · 2026-11-10). 고지일은 등록일(KST)이다. */
    static final int NOTICE_DAYS = 7;
    static final int UNFAVORABLE_NOTICE_DAYS = 30;

    private void validateNoticePeriod(LocalDate effectiveDate, LocalDate noticedOn, boolean unfavorable) {
        int days = unfavorable ? UNFAVORABLE_NOTICE_DAYS : NOTICE_DAYS;
        LocalDate earliest = noticedOn.plusDays(days);
        if (effectiveDate.isBefore(earliest)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, String.format(
                    "%s 시행 %d일 전까지 고지해야 합니다. 시행일은 %s 이후로 선택해 주세요.",
                    unfavorable ? "이용자에게 불리한 변경은" : "약관 개정은", days, earliest));
        }
    }

    /** 같은 날 두 버전이 시행되면 어느 쪽이 시행중인지 정할 수 없다 */
    private void validateEffectiveDateOrder(LocalDate effectiveDate, List<TermsVersion> versions) {
        for (TermsVersion existing : versions) {
            if (existing.isCanceled()) {
                continue;   // 등록 취소한 버전의 시행일은 막지 않는다(68 AJ-9)
            }
            if (!effectiveDate.isAfter(existing.getEffectiveDate())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                        String.format("시행일은 기존 버전의 시행일(%s) 이후여야 합니다.", existing.getEffectiveDate()));
            }
        }
    }

    private int indexOf(List<TermsVersion> versions, Long versionId) {
        for (int i = 0; i < versions.size(); i++) {
            if (versions.get(i).getId().equals(versionId)) {
                return i;
            }
        }
        throw new BusinessException(ErrorCode.NOT_FOUND_DATA, "존재하지 않는 버전입니다.");
    }

    private TermsDocument findDocument(Long documentId) {
        return termsDocumentRepository.findById(documentId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA, "존재하지 않는 문서입니다."));
    }

    private Map<Long, String> resolveRegistrantNames(Collection<Long> registrantIds) {
        Set<Long> ids = registrantIds.stream().filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }

        Map<Long, String> names = new HashMap<>();
        for (Seller operator : sellerRepository.findAllById(ids)) {
            names.put(operator.getId(), operator.getName());
        }
        return names;
    }

    private String registrantName(Map<Long, String> registrants, TermsVersion version) {
        if (version.getRegisteredBy() == null) {
            return UNKNOWN_OPERATOR;
        }
        return registrants.getOrDefault(version.getRegisteredBy(), UNKNOWN_OPERATOR);
    }
}
