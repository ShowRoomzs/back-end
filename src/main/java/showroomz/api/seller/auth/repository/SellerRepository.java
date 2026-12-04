package showroomz.api.seller.auth.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import showroomz.api.seller.auth.type.SellerStatus;
import showroomz.domain.member.seller.entity.Seller;

import java.util.Optional;

@Repository
public interface SellerRepository extends JpaRepository<Seller, Long> {

    /**
     * 반려 해시 삭제(12-03 수정요청 A-3) — 반려된 브랜드 계정에 남은 사업자등록번호 해시({@link Seller#purgePersonalDataOnRejection})를
     * 반려 + 1년에 지운다. 같은 계정으로 다시 신청하면 상태가 반려가 아니라 걸리지 않는다. 탈퇴 해시({@code BrandWithdrawalPurger})는 승인 상태 계정이라 대상이 아니다.
     */
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true)
    @Query("UPDATE Seller s SET s.businessRegistrationNumber = NULL WHERE s.status = showroomz.api.seller.auth.type.SellerStatus.REJECTED "
            + "AND s.businessRegistrationNumber IS NOT NULL AND s.processedAt < :cutoff")
    int clearRejectionHashesBefore(@Param("cutoff") java.time.LocalDateTime cutoff);
    Optional<Seller> findByEmail(String email);

    boolean existsByEmail(String email);
    
    /**
     * REJECTED 상태가 아닌 이메일 존재 여부 확인
     * 반려된 계정의 이메일은 재사용 가능하도록 제외
     */
    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Seller s " +
           "WHERE s.email = :email AND s.status != :rejectedStatus")
    boolean existsByEmailAndStatusNotRejected(@Param("email") String email, 
                                               @Param("rejectedStatus") SellerStatus rejectedStatus);

    /**
     * REJECTED 상태가 아닌 사업자등록번호 존재 여부 확인
     * 반려·탈퇴 계정의 사업자등록번호는 재사용 가능하도록 제외
     */
    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Seller s " +
           "WHERE s.businessRegistrationNumber = :businessRegistrationNumber " +
           "AND s.status != :rejectedStatus")
    boolean existsByBusinessRegistrationNumberAndStatusNotRejected(
            @Param("businessRegistrationNumber") String businessRegistrationNumber,
            @Param("rejectedStatus") SellerStatus rejectedStatus);
}

