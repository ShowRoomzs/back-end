package showroomz.domain.terms.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import showroomz.domain.terms.entity.TermsDocument;
import showroomz.domain.terms.type.TermsDocumentKey;

import java.util.Optional;

public interface TermsDocumentRepository extends JpaRepository<TermsDocument, Long>, TermsDocumentRepositoryCustom {

    Optional<TermsDocument> findByDocumentKey(TermsDocumentKey documentKey);
}
