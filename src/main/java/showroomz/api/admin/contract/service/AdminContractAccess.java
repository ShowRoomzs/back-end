package showroomz.api.admin.contract.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import showroomz.api.admin.common.AdminOperatorResolver;
import showroomz.domain.contract.entity.Contract;
import showroomz.domain.contract.repository.ContractRepository;
import showroomz.domain.contract.type.ContractStatus;
import showroomz.global.error.exception.*;

@Component
@RequiredArgsConstructor
public class AdminContractAccess {
    private final ContractRepository contracts;
    private final AdminOperatorResolver operators;

    public Contract read(Long id) {
        return visible(contracts.findDetailById(id).orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_NOT_FOUND)));
    }

    public Contract lock(Long id) {
        return visible(contracts.findForAdminUpdate(id).orElseThrow(() -> new BusinessException(ErrorCode.CONTRACT_NOT_FOUND)));
    }

    private Contract visible(Contract contract) {
        if (contract.getStatus() == ContractStatus.DRAFT) throw new BusinessException(ErrorCode.CONTRACT_NOT_FOUND);
        return contract;
    }

    public String operatorName(Long operatorId) {
        return operators.operatorName(operatorId);
    }

    public void requireConclusionPermission(Long operatorId) {
        // 최고관리자 = ADMIN(67 계획 D1)이라 추가 역할 검사는 없다.
        operatorName(operatorId);
    }

    public void requireExpiryPermission(Long operatorId) {
        operatorName(operatorId);
    }
}
