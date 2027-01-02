package showroomz.api.common.policy.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import showroomz.api.common.policy.dto.PolicyValuesResponse;
import showroomz.global.config.properties.ContractProperties;
import showroomz.global.config.properties.DeliveryTrackerProperties;
import showroomz.global.config.properties.GroupBuyProperties;
import showroomz.global.config.properties.MemberProperties;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.config.properties.SettlementProperties;

@Service
@RequiredArgsConstructor
public class CommonPolicyValuesService {

    private final OrderProperties orderProperties;
    private final DeliveryTrackerProperties trackerProperties;
    private final SettlementProperties settlementProperties;
    private final MemberProperties memberProperties;
    private final GroupBuyProperties groupBuyProperties;
    private final ContractProperties contractProperties;

    public PolicyValuesResponse get() {
        return new PolicyValuesResponse(
                orderProperties.getClaim().getInspectDueBusinessDays(),
                orderProperties.getClaim().getRefundDueBusinessDays(),
                trackerProperties.getStallAlertDays(),
                trackerProperties.getConsumerChoiceDays(),
                settlementProperties.getReviewBusinessDays(),
                settlementProperties.getPayoutBusinessDays(),
                settlementProperties.getAdjustment().getDeadlineBusinessDays(),
                contractProperties.getFixedFeePaymentBusinessDays(),
                memberProperties.getSanction().getAppealBusinessDays(),
                orderProperties.getCancelRequestRespondBusinessDays(),
                null, // 정산 계좌 확인 — 설정 없음(1021 17-2)
                groupBuyProperties.getSuspension().getAppealBusinessDays(),
                memberProperties.getSanction().getUserAppealDays());
    }
}
