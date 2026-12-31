package showroomz.api.seller.inquiry.service;

import showroomz.api.seller.inquiry.dto.AnswerTemplateListResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import java.util.Objects;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.inquiry.dto.AnswerTemplateDeleteRequest;
import showroomz.api.seller.inquiry.dto.AnswerTemplateDto;
import showroomz.api.seller.inquiry.dto.AnswerTemplateRegisterRequest;
import showroomz.api.seller.inquiry.dto.AnswerTemplateRegisterResponse;
import showroomz.api.seller.inquiry.dto.AnswerTemplateUpdateRequest;
import showroomz.domain.inquiry.type.ProductInquiryType;
import showroomz.domain.inquiry.entity.AnswerTemplate;
import showroomz.domain.inquiry.repository.AnswerTemplateRepository;
import showroomz.domain.member.seller.entity.Seller;

import java.util.List;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

@Service
@RequiredArgsConstructor
@Transactional
public class AnswerTemplateService {

    /** 브랜드마다 저장할 수 있는 수(1226 U-5). */
    public static final int MAX_TEMPLATES = 50;

    private final AnswerTemplateRepository answerTemplateRepository;
    private final SellerRepository sellerRepository;

    public AnswerTemplateRegisterResponse registerTemplate(String sellerEmail,
                                                           AnswerTemplateRegisterRequest request) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_AUTH_INFO));

        if (answerTemplateRepository.countBySellerId(seller.getId()) >= MAX_TEMPLATES) {
            throw new BusinessException(ErrorCode.ANSWER_TEMPLATE_LIMIT_EXCEEDED);
        }
        String title = request.getTitle().trim();
        if (answerTemplateRepository.existsBySellerIdAndTitle(seller.getId(), title)) {
            throw new BusinessException(ErrorCode.ANSWER_TEMPLATE_TITLE_DUPLICATED);
        }

        AnswerTemplate template = AnswerTemplate.builder()
                .seller(seller)
                .title(title)
                .category(request.getCategory())
                .content(request.getContent())
                .build();

        AnswerTemplate saved = Objects.requireNonNull(answerTemplateRepository.save(template));
        return new AnswerTemplateRegisterResponse(saved.getId());
    }

    @Transactional(readOnly = true)
    public AnswerTemplateListResponse getTemplates(String sellerEmail,
                                                   ProductInquiryType category,
                                                   String keyword,
                                                   PagingRequest pagingRequest) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_AUTH_INFO));

        String trimmedKeyword = (keyword != null && !keyword.trim().isEmpty()) ? keyword.trim() : null;

        Page<AnswerTemplate> page = answerTemplateRepository.findTemplates(
                seller.getId(),
                category,
                trimmedKeyword,
                pagingRequest.toPageable(Sort.by(Sort.Direction.DESC, "modifiedAt"))
        );

        return new AnswerTemplateListResponse(page.map(AnswerTemplateDto::from),
                answerTemplateRepository.countBySellerId(seller.getId()), MAX_TEMPLATES);
    }

    @Transactional(readOnly = true)
    public AnswerTemplateDto getTemplate(String sellerEmail, Long templateId) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_AUTH_INFO));

        AnswerTemplate template = answerTemplateRepository
                .findByIdAndSellerId(templateId, seller.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA));

        return AnswerTemplateDto.from(template);
    }

    public void updateTemplate(String sellerEmail, Long templateId, AnswerTemplateUpdateRequest request) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_AUTH_INFO));

        AnswerTemplate template = answerTemplateRepository
                .findByIdAndSellerId(templateId, seller.getId())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND_DATA));

        String title = request.getTitle().trim();
        if (answerTemplateRepository.existsBySellerIdAndTitleAndIdNot(seller.getId(), title, templateId)) {
            throw new BusinessException(ErrorCode.ANSWER_TEMPLATE_TITLE_DUPLICATED);
        }
        template.update(title, request.getCategory(), request.getContent());
    }

    public void deleteTemplates(String sellerEmail, AnswerTemplateDeleteRequest request) {
        Seller seller = sellerRepository.findByEmail(sellerEmail)
                .orElseThrow(() -> new BusinessException(ErrorCode.INVALID_AUTH_INFO));

        List<AnswerTemplate> templates = answerTemplateRepository
                .findAllByIdInAndSellerId(request.getTemplateIds(), seller.getId());

        answerTemplateRepository.deleteAll(templates);
    }
}
