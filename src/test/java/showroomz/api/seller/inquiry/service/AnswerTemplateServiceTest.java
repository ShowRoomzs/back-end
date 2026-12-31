package showroomz.api.seller.inquiry.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import showroomz.api.seller.auth.repository.SellerRepository;
import showroomz.api.seller.inquiry.dto.AnswerTemplateDeleteRequest;
import showroomz.api.seller.inquiry.dto.AnswerTemplateRegisterRequest;
import showroomz.api.seller.inquiry.dto.AnswerTemplateUpdateRequest;
import showroomz.domain.inquiry.entity.AnswerTemplate;
import showroomz.domain.inquiry.repository.AnswerTemplateRepository;
import showroomz.domain.inquiry.type.ProductInquiryType;
import showroomz.domain.member.seller.entity.Seller;
import showroomz.global.dto.PagingRequest;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * 답변 템플릿 — 브랜드가 자주 쓰는 답변을 저장해 두는 개인 자산이다.
 *
 * <p>두 축을 지킨다. <b>소유권</b>: 조회·수정·삭제가 모두 (id, sellerId)로 좁혀지므로 다른 브랜드의
 * 템플릿은 애초에 잡히지 않아야 한다 — 템플릿에는 응대 문구와 정책이 담겨 새면 영업 정보가 샌다.
 *
 * <p><b>저장 규칙</b>(1226 U-5 · U-6): 브랜드마다 50개까지, 같은 제목은 하나만. 「사용 여부」는 없앴다.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AnswerTemplateServiceTest {

    private static final String SELLER_EMAIL = "brand@showroomz.test";
    private static final long SELLER_ID = 3L;
    private static final long TEMPLATE_ID = 9L;

    @Mock
    private AnswerTemplateRepository answerTemplateRepository;
    @Mock
    private SellerRepository sellerRepository;

    @InjectMocks
    private AnswerTemplateService answerTemplateService;

    private Seller seller;

    private Seller givenSeller() {
        seller = new Seller(SELLER_EMAIL, "encoded", "김담당", "010-1111-2222", LocalDateTime.now());
        ReflectionTestUtils.setField(seller, "id", SELLER_ID);
        given(sellerRepository.findByEmail(SELLER_EMAIL)).willReturn(Optional.of(seller));
        return seller;
    }

    private AnswerTemplate template() {
        AnswerTemplate template = AnswerTemplate.builder()
                .seller(seller)
                .title("재입고 안내")
                .category(ProductInquiryType.RESTOCK)
                .content("이번 주 내로 재입고 예정입니다.")
                .build();
        ReflectionTestUtils.setField(template, "id", TEMPLATE_ID);
        return template;
    }

    private AnswerTemplateRegisterRequest registerRequest() {
        AnswerTemplateRegisterRequest request = new AnswerTemplateRegisterRequest();
        ReflectionTestUtils.setField(request, "title", "재입고 안내");
        ReflectionTestUtils.setField(request, "category", ProductInquiryType.RESTOCK);
        ReflectionTestUtils.setField(request, "content", "이번 주 내로 재입고 예정입니다.");
        return request;
    }

    private AnswerTemplateUpdateRequest updateRequest() {
        AnswerTemplateUpdateRequest request = new AnswerTemplateUpdateRequest();
        ReflectionTestUtils.setField(request, "title", "재입고 안내 - 수정본");
        ReflectionTestUtils.setField(request, "category", ProductInquiryType.DELIVERY);
        ReflectionTestUtils.setField(request, "content", "고친 문구");
        return request;
    }

    private PagingRequest paging() {
        return new PagingRequest();
    }

    private void givenEmptyPage() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "modifiedAt"));
        Page<AnswerTemplate> page = new PageImpl<>(List.of(), pageable, 0);
        given(answerTemplateRepository.findTemplates(anyLong(), any(), any(), any())).willReturn(page);
    }

    @Nested
    @DisplayName("등록")
    class Register {

        @Test
        @DisplayName("등록하면 내 템플릿으로 저장되고 생성된 식별자를 돌려준다")
        void templateIsSavedForMe() {
            givenSeller();
            given(answerTemplateRepository.save(any(AnswerTemplate.class))).willAnswer(invocation -> {
                AnswerTemplate saved = invocation.getArgument(0);
                ReflectionTestUtils.setField(saved, "id", TEMPLATE_ID);
                return saved;
            });

            assertThat(answerTemplateService.registerTemplate(SELLER_EMAIL, registerRequest())
                    .getTemplateId()).isEqualTo(TEMPLATE_ID);

            ArgumentCaptor<AnswerTemplate> captor = ArgumentCaptor.forClass(AnswerTemplate.class);
            verify(answerTemplateRepository).save(captor.capture());
            assertThat(captor.getValue().getSeller()).isSameAs(seller);
            assertThat(captor.getValue().getCategory()).isEqualTo(ProductInquiryType.RESTOCK);
        }

        @Test
        @DisplayName("51번째는 거부한다 · 저장하지 않는다(1226 U-5)")
        void limitPerBrand() {
            givenSeller();
            given(answerTemplateRepository.countBySellerId(SELLER_ID)).willReturn(50L);

            assertThatThrownBy(() -> answerTemplateService.registerTemplate(SELLER_EMAIL, registerRequest()))
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ANSWER_TEMPLATE_LIMIT_EXCEEDED);
            verify(answerTemplateRepository, never()).save(any());
        }

        @Test
        @DisplayName("같은 브랜드 안에서 제목이 겹치면 등록 · 수정 모두 거부한다(1226 U-6)")
        void duplicatedTitle() {
            givenSeller();
            given(answerTemplateRepository.existsBySellerIdAndTitle(SELLER_ID, "재입고 안내")).willReturn(true);
            assertThatThrownBy(() -> answerTemplateService.registerTemplate(SELLER_EMAIL, registerRequest()))
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ANSWER_TEMPLATE_TITLE_DUPLICATED);

            AnswerTemplate template = template();
            given(answerTemplateRepository.findByIdAndSellerId(TEMPLATE_ID, SELLER_ID)).willReturn(Optional.of(template));
            given(answerTemplateRepository.existsBySellerIdAndTitleAndIdNot(SELLER_ID, "재입고 안내 - 수정본", TEMPLATE_ID))
                    .willReturn(true);
            assertThatThrownBy(() -> answerTemplateService.updateTemplate(SELLER_EMAIL, TEMPLATE_ID, updateRequest()))
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.ANSWER_TEMPLATE_TITLE_DUPLICATED);
            assertThat(template.getTitle()).isEqualTo("재입고 안내");
        }

        @Test
        @DisplayName("토큰의 판매자를 못 찾으면 저장하지 않는다")
        void unknownSellerIsRejected() {
            given(sellerRepository.findByEmail(SELLER_EMAIL)).willReturn(Optional.empty());

            assertThatThrownBy(() -> answerTemplateService.registerTemplate(SELLER_EMAIL, registerRequest()))
                    .isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.INVALID_AUTH_INFO);

            verify(answerTemplateRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("목록 조회")
    class ListTemplates {

        @Test
        @DisplayName("저장한 수와 최대 수를 함께 내려 준다")
        void countIsReturned() {
            givenSeller();
            givenEmptyPage();
            given(answerTemplateRepository.countBySellerId(SELLER_ID)).willReturn(12L);

            var response = answerTemplateService.getTemplates(SELLER_EMAIL, null, null, paging());

            assertThat(response.getTemplateCount()).isEqualTo(12);
            assertThat(response.getMaxTemplateCount()).isEqualTo(50);
        }

        /** 공백만 담긴 검색어를 그대로 넘기면 아무것도 안 걸리는 LIKE가 나간다. */
        @Test
        @DisplayName("공백만 있는 검색어는 검색 조건에서 빼고 나머지는 다듬어 넘긴다")
        void blankKeywordIsDropped() {
            givenSeller();
            givenEmptyPage();

            answerTemplateService.getTemplates(SELLER_EMAIL, null, "   ", paging());
            verify(answerTemplateRepository).findTemplates(anyLong(), any(), eq(null), any());

            answerTemplateService.getTemplates(SELLER_EMAIL, null, "  재입고  ", paging());
            verify(answerTemplateRepository).findTemplates(anyLong(), any(), eq("재입고"), any());
        }

        @Test
        @DisplayName("카테고리 필터는 그대로 전달된다")
        void categoryFilterIsPassedThrough() {
            givenSeller();
            givenEmptyPage();

            answerTemplateService.getTemplates(SELLER_EMAIL, ProductInquiryType.RESTOCK, null, paging());

            verify(answerTemplateRepository).findTemplates(
                    anyLong(), eq(ProductInquiryType.RESTOCK), any(), any());
        }

        /** 최근에 손댄 템플릿이 위로 와야 방금 고친 문구를 바로 쓸 수 있다. */
        @Test
        @DisplayName("최근 수정순으로 정렬해 조회한다")
        void sortedByRecentlyModified() {
            givenSeller();
            givenEmptyPage();

            answerTemplateService.getTemplates(SELLER_EMAIL, null, null, paging());

            ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
            verify(answerTemplateRepository).findTemplates(anyLong(), any(), any(), captor.capture());
            assertThat(captor.getValue().getSort().getOrderFor("modifiedAt")).isNotNull();
            assertThat(captor.getValue().getSort().getOrderFor("modifiedAt").isDescending()).isTrue();
        }

        @Test
        @DisplayName("조회는 내 판매자 식별자로 좁혀진다")
        void listIsScopedToMe() {
            givenSeller();
            givenEmptyPage();

            answerTemplateService.getTemplates(SELLER_EMAIL, null, null, paging());

            verify(answerTemplateRepository).findTemplates(eq(SELLER_ID), any(), any(), any());
        }
    }

    @Nested
    @DisplayName("단건 조회 · 수정 · 삭제")
    class Mutation {

        @Test
        @DisplayName("내 템플릿은 열린다")
        void ownTemplateIsReadable() {
            givenSeller();
            given(answerTemplateRepository.findByIdAndSellerId(TEMPLATE_ID, SELLER_ID))
                    .willReturn(Optional.of(template()));

            assertThat(answerTemplateService.getTemplate(SELLER_EMAIL, TEMPLATE_ID).getTitle())
                    .isEqualTo("재입고 안내");
        }

        /** 조회 자체를 (id, sellerId)로 좁혀 다른 브랜드의 템플릿은 애초에 잡히지 않는다. */
        @Test
        @DisplayName("다른 브랜드의 템플릿은 잡히지 않아 열 수 없다")
        void otherSellersTemplateIsNotReadable() {
            givenSeller();
            given(answerTemplateRepository.findByIdAndSellerId(TEMPLATE_ID, SELLER_ID))
                    .willReturn(Optional.empty());

            assertThatThrownBy(() -> answerTemplateService.getTemplate(SELLER_EMAIL, TEMPLATE_ID))
                    .isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND_DATA);
        }

        @Test
        @DisplayName("수정하면 제목·카테고리·내용이 함께 바뀐다")
        void updateAppliesEveryField() {
            givenSeller();
            AnswerTemplate template = template();
            given(answerTemplateRepository.findByIdAndSellerId(TEMPLATE_ID, SELLER_ID))
                    .willReturn(Optional.of(template));

            answerTemplateService.updateTemplate(SELLER_EMAIL, TEMPLATE_ID, updateRequest());

            assertThat(template.getTitle()).isEqualTo("재입고 안내 - 수정본");
            assertThat(template.getCategory()).isEqualTo(ProductInquiryType.DELIVERY);
            assertThat(template.getContent()).isEqualTo("고친 문구");
            assertThat(template.isActive()).isTrue();
        }

        @Test
        @DisplayName("다른 브랜드의 템플릿은 수정할 수 없다")
        void otherSellersTemplateIsNotUpdatable() {
            givenSeller();
            given(answerTemplateRepository.findByIdAndSellerId(TEMPLATE_ID, SELLER_ID))
                    .willReturn(Optional.empty());

            assertThatThrownBy(() ->
                    answerTemplateService.updateTemplate(SELLER_EMAIL, TEMPLATE_ID, updateRequest()))
                    .isInstanceOf(BusinessException.class)
                    .hasFieldOrPropertyWithValue("errorCode", ErrorCode.NOT_FOUND_DATA);
        }

        /**
         * 일괄 삭제도 (ids, sellerId)로 조회한 결과만 지운다 — 남의 식별자를 섞어 보내도
         * 조회에서 걸러지므로 내 것만 사라진다.
         */
        @Test
        @DisplayName("일괄 삭제는 내 소유로 확인된 것만 지운다")
        void bulkDeleteOnlyRemovesMine() {
            givenSeller();
            AnswerTemplate mine = template();
            given(answerTemplateRepository.findAllByIdInAndSellerId(List.of(TEMPLATE_ID, 999L), SELLER_ID))
                    .willReturn(List.of(mine));

            AnswerTemplateDeleteRequest request = new AnswerTemplateDeleteRequest();
            ReflectionTestUtils.setField(request, "templateIds", List.of(TEMPLATE_ID, 999L));

            answerTemplateService.deleteTemplates(SELLER_EMAIL, request);

            verify(answerTemplateRepository).deleteAll(List.of(mine));
        }

        @Test
        @DisplayName("내 것이 하나도 없으면 아무것도 지우지 않는다")
        void bulkDeleteWithNoMatchesDeletesNothing() {
            givenSeller();
            given(answerTemplateRepository.findAllByIdInAndSellerId(any(), eq(SELLER_ID)))
                    .willReturn(List.of());

            AnswerTemplateDeleteRequest request = new AnswerTemplateDeleteRequest();
            ReflectionTestUtils.setField(request, "templateIds", List.of(999L));

            answerTemplateService.deleteTemplates(SELLER_EMAIL, request);

            verify(answerTemplateRepository).deleteAll(List.of());
        }
    }
}
