package showroomz.api.creator.basicinfo.service;

import org.springframework.stereotype.Component;
import showroomz.api.creator.basicinfo.dto.CreatorBasicInfoDto;
import showroomz.domain.changerequest.entity.ChangeRequest;
import showroomz.domain.changerequest.entity.ChangeRequestItem;
import showroomz.domain.changerequest.type.ChangeRequestField;
import showroomz.domain.changerequest.type.ChangeRequestRejectReason;
import showroomz.domain.changerequest.type.ChangeRequestStatus;
import showroomz.domain.changerequest.type.ChangeRequestType;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.creator.type.CreatorBusinessType;
import showroomz.domain.member.creator.type.CreatorTaxType;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 정산 정보 탭이 사업자 구분 변경 요청에서 읽는 값(50 설계서 5-1 · 5-2) — 배너(대기 중이거나 아직 닫지 않은 결과) · 최근 승인 시각 ·
 * 승인된 등록증 메타 · 열린 요청 여부. 요청 값 중 주민등록번호는 마스킹 값뿐이다.
 */
@Component
public class CreatorBusinessTypeChangeReader {

    public record View(CreatorBasicInfoDto.BusinessTypeChangeBanner banner, LocalDateTime confirmedAt,
                       CreatorBasicInfoDto.DocumentFile license, boolean pending) {
    }

    /**
     * @param openRequest 인플루언서의 열린 사업자 정보 변경 요청(사업자 여부 · 과세유형 · 없으면 null).
     * @param processedAll 처리가 끝난 요청 전부(계좌 포함) — 정산 정보 탭이 한 번 읽어 계좌 반려 블록과 같이 쓴다.
     */
    public View read(Creator creator, ChangeRequest openRequest, List<ChangeRequest> processedAll) {
        // 정산 계좌 변경 요청(1021 기-22)은 같은 표에 있지만 이 배너 · 확정일의 대상이 아니다. 과세유형 변경(12-10)은 배너를 같이 쓴다.
        Optional<ChangeRequest> open = Optional.ofNullable(openRequest)
                .filter(r -> r.getType().isProfileChange());
        List<ChangeRequest> processed = processedAll.stream()
                .filter(r -> r.getType().isProfileChange()).toList();
        // 배너 = 대기 중이거나, 처리됐는데 아직 닫지 않은 최신 1건(브랜드 배너와 같은 식).
        ChangeRequest bannerRequest = Stream.concat(open.stream(),
                        processed.stream().filter(r -> r.getResultAcknowledgedAt() == null))
                .max(Comparator.comparing(ChangeRequest::getRequestedAt).thenComparing(ChangeRequest::getId))
                .orElse(null);
        boolean pending = open.isPresent();
        LocalDateTime confirmedAt = processed.stream()
                .filter(r -> r.getStatus() == ChangeRequestStatus.APPROVED && r.getType().isBusinessTypeChange())
                .findFirst().map(ChangeRequest::getProcessedAt).orElse(null);
        CreatorBasicInfoDto.DocumentFile license = creator.getBusinessType() != CreatorBusinessType.BUSINESS ? null
                : processed.stream()
                        .filter(r -> r.getStatus() == ChangeRequestStatus.APPROVED && r.getType() == ChangeRequestType.TO_BUSINESS)
                        .findFirst()
                        .map(CreatorBusinessTypeChangeReader::evidence)
                        .orElse(null);
        return new View(bannerRequest == null ? null : banner(bannerRequest), confirmedAt, license, pending);
    }

    private static CreatorBasicInfoDto.BusinessTypeChangeBanner banner(ChangeRequest request) {
        boolean rejected = request.getStatus() == ChangeRequestStatus.REJECTED;
        CreatorTaxType requestedTaxType = taxTypeOf(requested(request, ChangeRequestField.CREATOR_TAX_TYPE));
        CreatorTaxType previousTaxType = taxTypeOf(request.getItems().stream()
                .filter(i -> i.getFieldKey() == ChangeRequestField.CREATOR_TAX_TYPE)
                .map(ChangeRequestItem::getCurrentValue).filter(java.util.Objects::nonNull).findFirst().orElse(null));
        return CreatorBasicInfoDto.BusinessTypeChangeBanner.builder()
                .requestId(request.getId())
                .requestCode(request.getRequestCode())
                .type(request.getType().name())
                .status(request.getStatus().name())
                .requestedAt(request.getRequestedAt())
                .processedAt(request.getProcessedAt())
                .businessRegistrationNumber(requested(request, ChangeRequestField.CREATOR_BUSINESS_REG_NUMBER))
                .maskedResidentNumber(requested(request, ChangeRequestField.CREATOR_RESIDENT_NUMBER))
                .requestedTaxType(requestedTaxType == null ? null : requestedTaxType.name())
                .requestedTaxTypeLabel(requestedTaxType == null ? null : requestedTaxType.getDescription())
                .previousTaxType(previousTaxType == null ? null : previousTaxType.name())
                .previousTaxTypeLabel(previousTaxType == null ? null : previousTaxType.getDescription())
                .evidence(evidence(request))
                .rejectReason(rejected && request.getRejectReason() != null ? rejectReason(request.getRejectReason()) : null)
                .rejectReasonDetail(rejected ? request.getRejectReasonDetail() : null)
                .accountChangeRequiredOnApproval(false)
                .build();
    }

    private static CreatorBasicInfoDto.DocumentFile evidence(ChangeRequest request) {
        return CreatorBasicInfoDto.DocumentFile.builder()
                .url(request.getEvidenceFileUrl())
                .fileName(request.getEvidenceFileName())
                .fileSize(request.getEvidenceFileSize())
                .submittedAt(request.getRequestedAt())
                .build();
    }

    private static CreatorTaxType taxTypeOf(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return CreatorTaxType.valueOf(code);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 정형 사유 문장 그대로(§16-5 「가공 없이」). */
    static CreatorBasicInfoDto.RejectReason rejectReason(String code) {
        String label;
        try {
            label = ChangeRequestRejectReason.valueOf(code).getDescription();
        } catch (IllegalArgumentException e) {
            label = code;
        }
        return CreatorBasicInfoDto.RejectReason.builder().code(code).label(label).build();
    }

    static String requested(ChangeRequest request, ChangeRequestField field) {
        return request.getItems().stream()
                .filter(i -> i.getFieldKey() == field)
                .map(ChangeRequestItem::getRequestedValue)
                .filter(java.util.Objects::nonNull)
                .findFirst().orElse(null);
    }
}
