package showroomz.domain.product.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.product.entity.ProductHiddenSnapshot;

public interface ProductHiddenSnapshotRepository extends JpaRepository<ProductHiddenSnapshot, Long> {
}
