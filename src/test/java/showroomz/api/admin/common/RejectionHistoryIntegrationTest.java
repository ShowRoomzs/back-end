package showroomz.api.admin.common;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import showroomz.api.admin.market.service.AdminSellerService;
import showroomz.api.app.auth.entity.ProviderType;
import showroomz.api.app.auth.entity.RoleType;
import showroomz.api.app.user.repository.UserRepository;
import showroomz.api.creator.auth.service.CreatorApplicationService;
import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.member.common.service.RejectionHashPurgeService;
import showroomz.domain.member.creator.entity.CreatorApplication;
import showroomz.domain.member.creator.repository.CreatorApplicationRepository;
import showroomz.domain.member.creator.service.CreatorRejectionPurgeService;
import showroomz.domain.market.type.SnsType;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.domain.member.seller.entity.SellerApplication;
import showroomz.domain.member.seller.repository.SellerApplicationRepository;
import showroomz.domain.member.user.entity.Users;
import showroomz.global.utils.BusinessRegistrationNumberHasher;
import showroomz.support.IntegrationTest;
import showroomz.support.IntegrationTestSupport;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 입점 반려 이력 참고 · 해시 1년 삭제(12-03 수정요청 A-1 ~ A-3) — 같은 연락처(인플루언서) · 사업자등록번호(브랜드)로 반려된 이전 신청을
 * 어드민 상세에 보이고(막지 않는다), 반려 + 1년이 지나면 해시를 지워 더는 이어지지 않는다.
 */
@IntegrationTest
class RejectionHistoryIntegrationTest extends IntegrationTestSupport {

    private static final String PHONE = "01077778888";

    @Autowired private UserRepository userRepository;
    @Autowired private CreatorApplicationRepository creatorApplications;
    @Autowired private CreatorApplicationService creatorApplicationService;
    @Autowired private CreatorRejectionPurgeService creatorRejectionPurgeService;
    @Autowired private SellerApplicationRepository sellerApplications;
    @Autowired private AdminSellerService adminSellerService;
    @Autowired private RejectionHashPurgeService rejectionHashPurgeService;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("인플루언서 — 파기 전(원문) · 파기 뒤(해시) 반려 모두 이어지고, 반려 + 1년이 지나 해시를 지우면 끊긴다")
    void creatorPreviousRejection() {
        CreatorApplication rejected = inTransaction(() -> {
            CreatorApplication application = creatorApplications.save(apply(consumer("rejected-before")));
            application.reject("SUSPECTED_FAKE_FOLLOWERS", null, "팔로워 급증", "허위 팔로워 의심", "admin@showroomz.test");
            return application;
        });
        Long current = creatorApplications.save(apply(consumer("applies-again"))).getId();
        Long unrelated = inTransaction(() -> {
            Users other = consumer("other-phone");
            other.setPhoneNumber("01000001111");
            return creatorApplications.save(CreatorApplication.createApplication(other, SnsType.INSTAGRAM,
                    "https://instagram.com/other", "other", 1_000, null, "남남", "1990-01-01", "01000001111"));
        }).getId();

        // 반려 정보 파기(14일) 전 — 이전 반려 행은 연락처 원문을 들고 있다
        List<PreviousRejection> before = inTransaction(() -> creatorApplicationService.getApplicationDetail(current).getPreviousRejections());
        assertThat(before).singleElement().satisfies(previous -> {
            assertThat(previous.applicationId()).isEqualTo(rejected.getId());
            assertThat(previous.reasonType()).isEqualTo("SUSPECTED_FAKE_FOLLOWERS");
            assertThat(previous.reasonLabel()).isEqualTo("허위 팔로워 의심");
            assertThat(previous.reasonDetail()).isEqualTo("팔로워 급증");
            assertThat(previous.rejectedAt()).isNotNull();
        });
        assertThat(inTransaction(() -> creatorApplicationService.getApplicationDetail(unrelated).getPreviousRejections())).isEmpty();
        // 이전 반려 신청 자신의 상세에는 자기 자신이 나오지 않는다
        assertThat(inTransaction(() -> creatorApplicationService.getApplicationDetail(rejected.getId()).getPreviousRejections()))
                .isEmpty();

        // 파기 뒤 — 연락처가 해시로 바뀌어도 이어진다
        LocalDateTime due = creatorApplications.findById(rejected.getId()).orElseThrow().getPersonalDataPurgeDueAt();
        assertThat(creatorRejectionPurgeService.purge(rejected.getId(), due.plusMinutes(1))).isTrue();
        assertThat(creatorApplications.findById(rejected.getId()).orElseThrow().getPhoneNumber())
                .isEqualTo(BusinessRegistrationNumberHasher.hash(PHONE));
        assertThat(inTransaction(() -> creatorApplicationService.getApplicationDetail(current).getPreviousRejections()))
                .extracting(PreviousRejection::applicationId).containsExactly(rejected.getId());

        // 1년이 안 됐으면 지우지 않는다
        assertThat(rejectionHashPurgeService.purge(LocalDateTime.now()).creatorApplications()).isZero();

        // 반려 + 1년 경과 — 해시를 지우고 사유는 남긴다. 신청을 막지 않으므로 현재 신청 상태는 그대로다
        backdateProcessedAt("CREATOR_APPLICATION", "CREATOR_APPLICATION_ID", rejected.getId(), LocalDateTime.now().minusYears(1).minusDays(1));
        assertThat(rejectionHashPurgeService.purge(LocalDateTime.now()).creatorApplications()).isEqualTo(1);
        CreatorApplication cleared = creatorApplications.findById(rejected.getId()).orElseThrow();
        assertThat(cleared.getPhoneNumber()).isNull();
        assertThat(cleared.getRejectReasonType()).isEqualTo("SUSPECTED_FAKE_FOLLOWERS");
        assertThat(inTransaction(() -> creatorApplicationService.getApplicationDetail(current).getPreviousRejections())).isEmpty();
    }

    @Test
    @DisplayName("브랜드 — 하이픈이 달라도 같은 사업자등록번호면 이어지고, 반려 + 1년이 지나면 신청 · 계정의 해시를 지운다")
    void brandPreviousRejection() {
        Long rejectedApplicationId = inTransaction(() -> {
            Seller seller = seller("rejected@brand.test", "123-45-67890");
            SellerApplication application = sellerApplications.save(SellerApplication.createFrom(seller, "옛 브랜드", "02-000-0000"));
            application.reject("DUPLICATE_APPLICATION", "같은 사업자 중복");
            seller.purgePersonalDataOnRejection(application.getBusinessRegistrationNumber());
            seller.setStatus(SellerStatus.REJECTED);
            seller.setProcessedAt(application.getProcessedAt());
            return application.getId();
        });
        Long currentId = inTransaction(() -> sellerApplications.save(
                SellerApplication.createFrom(seller("again@brand.test", "1234567890"), "새 브랜드", "02-111-1111")).getId());

        assertThat(inTransaction(() -> adminSellerService.getApplicationDetail(currentId).getPreviousRejections()))
                .singleElement().satisfies(previous -> {
                    assertThat(previous.applicationId()).isEqualTo(rejectedApplicationId);
                    assertThat(previous.reasonType()).isEqualTo("DUPLICATE_APPLICATION");
                    assertThat(previous.reasonLabel()).isEqualTo("중복 신청");
                    assertThat(previous.reasonDetail()).isEqualTo("같은 사업자 중복");
                });
        assertThat(inTransaction(() -> adminSellerService.getApplicationDetail(rejectedApplicationId).getPreviousRejections()))
                .isEmpty();

        LocalDateTime old = LocalDateTime.now().minusYears(1).minusDays(1);
        backdateProcessedAt("seller_application", "seller_application_id", rejectedApplicationId, old);
        Long rejectedSellerId = sellerApplications.findById(rejectedApplicationId).orElseThrow().getSeller().getId();
        backdateProcessedAt("SELLER", "SELLER_ID", rejectedSellerId, old);

        RejectionHashPurgeService.Result result = rejectionHashPurgeService.purge(LocalDateTime.now());
        assertThat(result.sellerApplications()).isEqualTo(1);
        assertThat(result.sellers()).isEqualTo(1);
        assertThat(sellerApplications.findById(rejectedApplicationId).orElseThrow().getBusinessRegistrationNumber()).isNull();
        assertThat(sellerRepository.findById(rejectedSellerId).orElseThrow().getBusinessRegistrationNumber()).isNull();
        // 반려되지 않은 신청 · 계정의 원문은 건드리지 않는다
        assertThat(sellerApplications.findById(currentId).orElseThrow().getBusinessRegistrationNumber()).isEqualTo("1234567890");
        assertThat(inTransaction(() -> adminSellerService.getApplicationDetail(currentId).getPreviousRejections())).isEmpty();
    }

    private Users consumer(String username) {
        LocalDateTime now = LocalDateTime.now();
        Users user = new Users(username, username, username + "@showroomz.test", "Y", null,
                ProviderType.KAKAO, RoleType.USER, now, now);
        user.setName("김신청");
        user.setPhoneNumber(PHONE);
        return userRepository.save(user);
    }

    private CreatorApplication apply(Users user) {
        return CreatorApplication.createApplication(user, SnsType.INSTAGRAM, "https://instagram.com/" + user.getUsername(),
                user.getUsername(), 3_000, null, user.getName(), "1995-01-01", user.getPhoneNumber());
    }

    private Seller seller(String email, String businessRegistrationNumber) {
        Seller seller = new Seller(email, passwordEncoder.encode(RAW_PASSWORD), "김담당", "010-2222-3333", LocalDateTime.now());
        seller.setBusinessRegistrationNumber(businessRegistrationNumber);
        return sellerRepository.save(seller);
    }

    private void backdateProcessedAt(String table, String idColumn, Long id, LocalDateTime at) {
        jdbcTemplate.update("UPDATE " + table + " SET PROCESSED_AT = ? WHERE " + idColumn + " = ?", at, id);
    }
}
