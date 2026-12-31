package showroomz.domain.member.seller.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.member.seller.entity.SellerPasswordConfirmation;

public interface SellerPasswordConfirmationRepository extends JpaRepository<SellerPasswordConfirmation, Long> {
}
