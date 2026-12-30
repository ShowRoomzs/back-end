package showroomz.domain.product.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.domain.member.brand.service.BrandSanctionGuard;
import showroomz.domain.member.brand.type.BrandBlockedAction;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.type.ProductDisplayStatus;
import showroomz.domain.product.type.ProductHideReasonType;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

/**
 * 진열 상태를 누가 어떻게 바꿀 수 있는지(AG-1 · AG-3 · 파트너센터 약관 제11조②) — 브랜드의 일괄 변경 · 상품 수정과 운영자의 처리가 함께 쓴다.
 *
 * <pre>
 * 지금 상태                        브랜드 → 진열    운영자 → 진열
 * HIDE_REQUEST  미진열(요청)       가능             가능
 * HIDDEN        운영자가 미진열     409              가능
 * PENDING_REVIEW 재검토 대기        409              가능
 * 정지 중인 브랜드의 상품            409              409
 * </pre>
 *
 * <p>브랜드가 내린 상품은 HIDE_REQUEST, 운영자가 내린 상품은 HIDDEN 이다. 운영자가 「브랜드 요청」으로 내려도 HIDE_REQUEST 다.
 */
@Component
@RequiredArgsConstructor
public class ProductDisplayPolicy {

    private final BrandSanctionGuard brandSanctionGuard;

    /**
     * 브랜드 요청이 실제로 바꿀 상태. 지금 상태를 그대로 보내면(수정 화면이 현재 값을 함께 실어 보내는 경우) 바꾸지 않는다.
     *
     * @throws BusinessException 운영자가 내렸거나 재검토 중인 상품 · 정지 중 다시 진열(409), 브랜드가 보낼 수 없는 값(400)
     */
    public ProductDisplayStatus resolveBrandChange(Product product, ProductDisplayStatus requested) {
        ProductDisplayStatus current = product.getDisplayStatus();
        if (requested == null || requested == current) {
            return current;
        }
        if (requested == ProductDisplayStatus.PENDING_REVIEW) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "진열 상태는 진열 또는 미진열만 고를 수 있습니다.");
        }
        // 미진열 쪽으로도 막는다 — HIDDEN 을 HIDE_REQUEST 로 바꾼 뒤 다시 진열하는 길이 생기지 않게.
        if (current == ProductDisplayStatus.HIDDEN) {
            throw new BusinessException(ErrorCode.PRODUCT_DISPLAY_LOCKED);
        }
        if (current == ProductDisplayStatus.PENDING_REVIEW) {
            throw new BusinessException(ErrorCode.PRODUCT_DISPLAY_LOCKED, "운영팀이 다시 검토하고 있는 상품이라 진열 상태를 바꿀 수 없습니다.");
        }
        if (requested == ProductDisplayStatus.DISPLAY) {
            brandSanctionGuard.requireNotSuspended(product.getMarket(), BrandBlockedAction.PRODUCT_REDISPLAY);
            return ProductDisplayStatus.DISPLAY;
        }
        return ProductDisplayStatus.HIDE_REQUEST;
    }

    /** 운영자 [다시 진열] — 정지 중인 브랜드의 상품은 운영자도 올리지 못한다. */
    public void requireAdminRedisplayable(Product product) {
        if (brandSanctionGuard.isSuspended(product.getMarket())) {
            throw new BusinessException(ErrorCode.BRAND_SUSPENDED, "이용 정지 중인 브랜드의 상품은 다시 진열할 수 없습니다. 정지를 먼저 해제해 주세요.");
        }
    }

    /** 운영자 미진열이 저장될 상태 — 사유가 「브랜드 요청」이면 브랜드가 직접 내린 것과 같은 값으로 모은다(AG-3). */
    public ProductDisplayStatus hiddenStatusFor(ProductHideReasonType reason) {
        return reason == ProductHideReasonType.BRAND_REQUEST ? ProductDisplayStatus.HIDE_REQUEST : ProductDisplayStatus.HIDDEN;
    }
}
