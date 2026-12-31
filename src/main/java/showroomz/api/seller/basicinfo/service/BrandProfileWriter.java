package showroomz.api.seller.basicinfo.service;

import showroomz.global.utils.BrandNamePolicy;
import showroomz.domain.market.entity.Market;
import showroomz.domain.market.repository.MarketRepository;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

/**
 * 브랜드 프로필 저장 규칙(Y-15) — 기본정보의 프로필 카드와 온보딩(1226 AK-20)이 같은 검증을 쓴다.
 * 카드 전체를 받아 덮어쓴다(빈 값 = 지움). 브랜드명만 필수다.
 */
public final class BrandProfileWriter {

    private BrandProfileWriter() {
    }

    public static void apply(Market market, MarketRepository marketRepository, String marketName, String marketImageUrl,
                             String marketDescription, String brandSiteUrl) {
        String name = marketName == null ? null : marketName.strip();
        if (!BrandNamePolicy.isValidFormat(name)) {
            throw new BusinessException(ErrorCode.INVALID_BRAND_NAME_FORMAT);
        }
        if (!name.equals(market.getMarketName())) {
            if (marketRepository.existsByMarketNameAndIdNot(name, market.getId())) {
                throw new BusinessException(ErrorCode.DUPLICATE_MARKET_NAME, BrandNamePolicy.DUPLICATE_MESSAGE);
            }
            market.setMarketName(name);
        }
        market.setMarketImageUrl(blankToNull(marketImageUrl));
        market.setMarketDescription(blankToNull(marketDescription));
        market.setBrandSiteUrl(blankToNull(brandSiteUrl));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
