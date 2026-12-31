package showroomz.domain.member.common.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import showroomz.domain.member.common.entity.WithdrawnMemberArchive;
import showroomz.domain.member.common.repository.WithdrawnMemberArchiveRepository;
import showroomz.domain.member.common.type.MemberType;
import showroomz.domain.member.creator.entity.Creator;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.global.config.properties.MemberProperties;
import showroomz.global.utils.KstDates;
import showroomz.global.utils.PersonalDataCipher;

/**
 * 탈퇴 승인 때 사업자 · 정산 정보를 분리 보관소로 옮긴다(AF-1). 회원 행을 파기하기 <b>직전에</b> 같은 트랜잭션에서 부른다 — 보관에 실패하면 승인도
 * 되돌아간다(보관 없이 지우는 일이 없게). 담당자 · 본인확인 · 프로필 · 업무 이메일은 보관하지 않는다.
 */
@Component
@RequiredArgsConstructor
public class WithdrawnMemberArchiver {

    private final WithdrawnMemberArchiveRepository repository;
    private final PersonalDataCipher cipher;
    private final ObjectMapper objectMapper;
    private final MemberProperties properties;

    @Transactional(propagation = Propagation.MANDATORY)
    public void archiveBrand(Long marketId, Seller seller, LocalDateTime now) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("companyName", seller.getCompanyName());
        values.put("businessType", seller.getBusinessType());
        values.put("businessCondition", seller.getBusinessCondition());
        values.put("representativeName", seller.getRepresentativeName());
        values.put("businessRegistrationNumber", seller.getBusinessRegistrationNumber());
        values.put("businessAddress", seller.getBusinessAddress());
        values.put("detailAddress", seller.getDetailAddress());
        values.put("mailOrderRegNumber", seller.getMailOrderRegNumber());
        values.put("taxEmail", seller.getTaxEmail());
        values.put("bankName", seller.getBankName());
        values.put("accountHolder", seller.getAccountHolder());
        values.put("accountNumber", seller.getAccountNumber());
        save(MemberType.BRAND, marketId, values, files(seller.getBusinessLicenseImageUrl(), seller.getMailOrderRegImageUrl(),
                seller.getBankbookImageUrl()), now);
    }

    /** 주민등록번호는 옮기지 않는다 — 원천세 기록이 회원 행의 암호문을 읽는다. 5년 파기 때 함께 지운다. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void archiveCreator(Creator creator, LocalDateTime now) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("accountHolder", creator.getRealName());
        values.put("bankName", creator.getBankName());
        values.put("accountNumber", creator.getAccountNumber());
        values.put("businessType", creator.getBusinessType());
        values.put("taxType", creator.getTaxType());
        values.put("businessRegistrationNumber", creator.getBusinessRegistrationNumber());
        save(MemberType.CREATOR, creator.getId(), values, files(creator.getBusinessLicenseImageUrl(),
                creator.getBankbookImageUrl()), now);
    }

    /** 보관분 파기 — 지울 원본 파일 주소를 돌려준다(원본은 커밋 뒤에 지운다). */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<String> purge(MemberType memberType, Long memberId, LocalDateTime now) {
        List<String> urls = new ArrayList<>();
        for (WithdrawnMemberArchive archive : repository.findByMemberTypeAndMemberIdAndPurgedAtIsNull(memberType, memberId)) {
            urls.addAll(archive.fileUrlList());
            archive.purge(now);
        }
        return urls;
    }

    private void save(MemberType type, Long memberId, Map<String, Object> values, List<String> files, LocalDateTime now) {
        try {
            repository.save(WithdrawnMemberArchive.keep(type, memberId, cipher.encrypt(objectMapper.writeValueAsString(values)),
                    files, now, KstDates.toKstDate(now).plusYears(properties.getCreatorSettlementPurge().getRetentionYears())));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("탈퇴 회원 분리 보관 값을 만들지 못했다", e);
        }
    }

    private static List<String> files(String... urls) {
        return Stream.of(urls).filter(Objects::nonNull).filter(url -> !url.isBlank()).toList();
    }
}
