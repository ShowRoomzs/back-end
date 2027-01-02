# SHOWROOMZ 백엔드 요청사항 (2027-01-01)

- **받는 사람**: 김화창 님
- **보내는 사람**: 김태호 (프론트엔드)
- **기준**: back-end `main` 37aaeeed (2027-01-01 11:38, 운영 배포됨). 이 코드와 대조해 남아 있는 것만 적었습니다.
- **함께 볼 것**: 12-26 · 12-30에 보낸 요청사항과 1230 개발전달 문서. **거기에 있는 요청은 여기에 다시 적지 않았습니다.**
- 「AK-116」 같은 번호는 1231 개발전달의 `SHOWROOMZ_개편정리_업데이트1231_백엔드용.md`에 있는 번호입니다. 자세한 규칙은 그 문서가 원본입니다.
- 파일 경로는 `src/main/java/showroomz/` 아래 기준입니다.

**1장 제안 파트를 가장 먼저 부탁드립니다.** 2장의 보안 확인은 금방 끝나는 일이라 함께 봐 주세요. 나머지는 그다음입니다.

---

## 1. [가장 먼저] 제안

대표님이 지금 제안서를 만들어 보고 계신데, 아직 리워드를 %로 입력하게 되어 있습니다. 금액으로 입력하는 화면은 만들어 두었고, 서버가 금액을 저장할 수 있게 되면 값 이름을 맞춰 함께 배포합니다.

### 1-1. 리워드를 금액으로 저장 (AK-116)

- **지금**: `ProposalForm.Item`은 `rewardRate`만 받고, `ProposalValidator`도 비율만 검사합니다. 응답에 있는 `unitReward`는 비율로 계산한 값입니다. 계약 저장도 비율 기준입니다.
- **필요한 것**: 제안과 계약 모두 옵션마다 1개당 리워드(원)를 저장하고 그대로 내려 주기
- **화면에서 쓰는 이름**: `items[].options[] { variantId, unitReward }`. 옵션이 없는 상품도 한 줄로 보냅니다. 다른 이름이 편하시면 알려 주세요.
- **배포 순서**: 서버가 먼저 바뀌면 지금 화면의 제안서와 계약 저장이 막힙니다. 둘 중 하나로 부탁드립니다.
  1. 새 화면이 나갈 때까지 `rewardRate`만 온 요청도 함께 받기 (이 방법이면 날짜를 맞추지 않아도 됩니다)
  2. 운영 배포 전에 날짜를 알려 주기. 같은 때 화면을 배포하겠습니다.

### 1-2. 제안서 수정과 공용 링크 (AK-120 · 122 · 123 · 124)

1-1과 함께 나가면 좋습니다. 화면에서 쓰는 이름은 아래와 같습니다. 이미 정하신 이름이 있으면 그쪽에 맞추겠습니다.

| 자리 | 이름 | 뜻 | 번호 |
|---|---|---|---|
| 보낸 제안 응답 | `snapshotId`, `contentModifiedAt` | 지금 사본 번호, 마지막 수정 시각 | AK-120 |
| 제안 수락 · 연결 요청 수락 · 링크 수락 요청 | `snapshotId` | 보고 있던 사본 번호 | AK-120 |
| 위 요청의 오류 | 409 `PROPOSAL_CONTENT_CHANGED` | 보는 사이 제안 내용이 바뀜 | AK-120 |
| 스레드 카드 | `PROPOSAL_MODIFIED` | 「제안서를 수정했어요」 한 줄 | AK-120 |
| 제안서 상세 | `waitingCount` | 답을 기다리는 사람 수 | AK-120 |
| 제안서 상세의 `publicLink` | 지금 있는 `replyDeadlineAt`에 더해 `expired` | 공용 링크가 마감됐는지 | AK-124 |
| 링크 복사 · 안내문 복사 응답 | `replyDeadlineAt` | 복사하면서 새로 정해진 마감 날짜 | AK-124 |
| 보낸 사람 목록 | `contact { name, phone, instagramHandle }` | 연락처를 남긴 사람 | AK-122 |

### 1-3. 화면을 맞추다가 새로 찾은 것

| # | 위치 | 내용 |
|---|---|---|
| 1 | `ProposalSendDetailResponse` (스튜디오) | `content.contact`가 `null`이라 제안서에 브랜드 담당자를 보여 줄 수 없습니다. 시안에는 담당자 줄이 있습니다. 브랜드가 보여 주기로 한 값(이름 · 이메일, 켠 경우 전화번호)을 내려 주세요. |
| 2 | `ProposalInviteViewResponse` | 연락처를 남긴 사람이 링크를 다시 열 때(`CONTACT_LEFT`) 남긴 번호를 가린 값으로 보여 주려고 합니다. 예: `010-****-5678`. 같은 브라우저로 확인된 사람에게만 내려 주세요. |
| 3 | `ThreadHeaderResponse.activeContractIds` (스튜디오) | 서명 대기 중인 계약만 옵니다. 계약이 성립된 뒤에도 스레드에서 [계약 보기]를 쓸 수 있게 성립된 계약도 넣어 주세요. |

### 1-4. 연락처 받기 기본값이 켜진 것

a2e25f43에서 `proposal.contact-accept-enabled`의 기본값이 켜짐으로 바뀐 것을 봤습니다. 연락처 항목이 든 개인정보 처리방침이 아직 없어서 **화면은 잠가 두었습니다.** 대표님께 언제 열지 여쭙고 있습니다. 답이 오기 전까지 서버도 `PROPOSAL_CONTACT_ACCEPT_ENABLED=false`로 꺼 두시는 것을 권합니다.

---

## 2. [함께 확인] 운영 API 명세에 샘플 토큰이 있습니다

- 로그인 없이 열리는 운영 명세(`/v3/api-docs`) 설명에 USER · SELLER · ADMIN · CREATOR 샘플 토큰 4개가 적혀 있습니다. 토큰에 적힌 만료일은 **2027년 8월 7일 ~ 8일**입니다.
- 실제로 통하는지는 시험해 보지 않았습니다.

1. 운영에서 통하는 토큰인지 확인해 주세요. 통하면 바로 못 쓰게 막아 주세요.
2. 명세와 코드에서 토큰을 지워 주세요.
3. 운영 명세는 밖에서 열리지 않게 막아 주세요.

---

## 3. 1231 문서의 나머지에서 쓰는 이름

제안 말고 1231 문서에 있는 것 가운데 화면이 기다리는 값입니다. 이름이 다르면 알려 주세요.

| 자리 | 이름 | 뜻 | 번호 |
|---|---|---|---|
| 계약 · 공구 · 성과 응답 | `rewardRate` = null (스튜디오 계약은 `myRewardRate`) | 금액으로 적은 계약. %로 서명한 계약은 지금처럼 값을 줌 | AK-117 |
| 정산 상세 `breakdown` | `rewardRateLabel` = null, `unitRewards[] { productName, unitReward, quantity }` | 1개당 리워드와 확정 수량 | AK-117 |
| 계약 저장 | `fixedFeeAmount: 0`, `fixedFeeTrigger: null` | 원고료 「없음」 | AK-113 |
| 계약 목록 | `terminationRequested`, `fixedFeePaymentDueDate` | 해지 요청 처리 대기, 원고료 지급 기한 | AK-129 · 133 |
| 계약 상세 `fixedFee` | `paymentDueDate`, `paymentBaseDate` | 지급 기한, 지급 시점이 지난 날 | AK-130 |
| 계약 상세 `groupBuy` | `status`, `statusLabel`, `statusTone` | 공구 상태 배지 | AK-128 |
| 계약 상세 `settlement` (브랜드 · 어드민) | `creatorTaxType` = `GENERAL` · `SIMPLIFIED_INVOICE` · `SIMPLIFIED_RECEIPT`, 비사업자는 null | 인플루언서 과세유형 | AK-109 · AJ-72 |
| 어드민 계약 문서 | `documents[].templateVersion` = `"v1.9"` | 새 계약서 글을 보여 줄지 정함 | AJ-69 |

---

## 4. 새로 요청하는 것

시안과 실제 화면을 하나씩 대조하면서 찾았습니다.

### 4-1. 파트너센터

| # | 위치 | 내용 |
|---|---|---|
| 1 | 주문 목록 | 배송 이상 주문만 보는 조건이 없습니다. 건수(`deliveryIssue`)만 옵니다. |
| 2 | `SellerOrderListItem` | 상품별 송장이 없습니다. 일부만 보낸 주문을 목록에서 나눠 보여 주려면 상세의 `shipments`와 같은 값이 필요합니다. |
| 3 | `SellerOrderDetailResponse` | 이 주문의 반품 · 교환 정보(접수번호, 상태)가 없습니다. |
| 4 | `SellerOrderDetailResponse.Actions.canUpdateInvoice` | 일부만 보낸 「상품준비중」 주문은 서버가 송장 수정을 받지만 값은 `false`로 옵니다. |
| 5 | `BatchActionResponse.Skipped` | 송장 등록에서 빠진 줄에 상품 번호(`itemNos`)가 필요합니다. |
| 6 | `PurchaseOrderColumn.java:33-34` | 「주문일시」 → 「주문 일시」, 「결제금액」 → 「결제 금액」 |
| 7 | `SellerOrderCommandService.java:718`, `OrderClaimService.java:1314 · 1326` | 중복 송장 글을 「이미 등록된 송장번호예요. ORD-24081에 같은 번호가 등록돼 있어요. 번호를 다시 확인해 주세요.」로 |
| 8 | `SellerOrderCommandService.java:303`, `ErrorCode.java:482` | 「송장번호 형식이 올바르지 않아요. 다시 확인해 주세요.」로 |
| 9 | `ClaimStatus.java:19` | 「검수 대기」 → 「입고 확인 완료」 |
| 10 | `SellerClaimReshipDto.ParsedRow` | 같은 상자로 보내는 건은 대표 접수번호가 필요합니다. 지금은 「함께 발송」이라고만 나옵니다. |
| 11 | 정산 상세 `breakdown.reshipFee` | 교환과 반려 건수를 나눠 주세요. 시안은 「교환 8건 · 반려 1건」입니다. |
| 12 | `SellerSettlementDto.Clawback` | 지급 뒤 환불한 날이 없습니다. |
| 13 | 정산 상세 | 금액이 확정되기 전에도 지급 경로와 입금 계좌가 필요합니다. |
| 14 | 정산 상세 | 원천세 신고 · 납부 기한이 없습니다. 신고 자료 API에만 있습니다. |
| 15 | `SellerSettlementQueryService` 지급 행의 `note` | 사업자 인플루언서의 설명을 「리워드 전액 · 사업자라 원천징수 없음」으로 통일해 주세요. 지금은 현금영수증 대상만 이 글입니다. |
| 16 | `SellerPerformanceAssembler.java:148` | 평균 재구매율 아래 글을 「구매 소비자 449명 중」처럼 바꿔 주세요. |
| 17 | `SellerPerformanceReportBuilder.java:336` | 보고서의 「배송비 · 재발송비」 → 「배송비 합계」 |

### 4-2. 쇼룸 스튜디오

| # | 위치 | 내용 |
|---|---|---|
| 1 | `CreatorHomeTodoBuilder.java:277`, `CreatorHomeCalendarService.java:138` | 「게시물 재등록」 → 「공구 게시물 재등록」 |
| 2 | `PostDto.PostListItem` | 노출이 중지된 시각이 없습니다. 상세에는 `suspendedAt`이 있습니다. |
| 3 | 게시물 저장 | 사진 비율 「원본」을 저장할 값이 없습니다. 다시 열면 비율 숫자만 남아 「4:5」로 바뀝니다. |
| 4 | 계약 이력 | 「서명 기한 임박 알림」 기록이 없습니다. |
| 5 | `CreatorPerformanceDetailAssembler.java:95 · 97` | 「구매확정 291건 기준」 → 「구매확정 291건」, 「쇼룸 방문 5,010명 대비 구매확정」 → 「쇼룸 방문 5,010명 대비」 |
| 6 | 성과 상세 이력 | 조정 합의가 끝나면 조정을 요청한 시각이 내려오지 않습니다. |
| 7 | `SettlementPartyViews.payoutForecast` | 지급 예정일 아래 설명이 실제 근거와 다릅니다. 세금계산서 확인 뒤 지급하는 건도 「자동 확정일 + 3영업일」로 나옵니다. 「발행 확인일 + 3영업일」이어야 합니다. |
| 8 | 정산 번호 1 | 2026-11-25에 지급된 건인데 원천징수영수증이 아직 「만드는 중」입니다. `WithholdingReceiptGenerator`를 보면 주민등록번호가 없을 때 보류하게 되어 있습니다. 그 경우인지, 생성이 실패한 것인지 확인해 주세요. |

### 4-3. 어드민

| # | 위치 | 내용 |
|---|---|---|
| 1 | 환불 목록 | 기한이 가까운 순 정렬이 없습니다(`RefundSort`는 2가지뿐). `view`로 부르면 `userId` 조건도 적용되지 않습니다. |
| 2 | 환불 목록 · 상세 | 다음 자동 알림 날짜, 지연배상금만 보는 조건이 필요합니다. |
| 3 | 반품 · 교환 상세의 이의 · 신청 내용 | 1:1 문의는 id만 옵니다. 문의번호(`INQ-…`)를 함께 내려 주세요. |
| 4 | `AdminSettlementDto.ClawbackItem` | 청구한 날, 청구한 방법, 다음 자동 알림 날짜가 없습니다. |
| 5 | `AdminInquiryDto.LinkedOrderLine` | 송장, 배송 완료일, 구매 확정일이 없습니다. |
| 6 | `AdminPostMonitoringDto.GroupBuyDetail` | 공구 판매 기간이 없습니다. |
| 7 | 인플루언서 입점 신청 상세 | 제안 링크로 온 신청이면 초대한 브랜드가 필요합니다. |
| 8 | `application.yml:394` | `ADMIN_METRICS_SERVICE_OPEN_DATE`가 비어 있습니다. 서비스를 연 날짜를 넣어 주세요. 날짜는 대표님께 확인해야 합니다. |

### 4-4. 여러 화면에 나오는 글

| # | 위치 | 내용 |
|---|---|---|
| 1 | `ThreadEventCode.java:19` | 「계약이 체결되었어요」 → 「계약이 성립되었어요」 |
| 2 | `ThreadEventCode.java:58-60`, `ChangeRequestType.java:74`, `CreatorSettlementInfoService.java:43` | 「사업자 여부 변경」 → 「개인사업자 변경」 |
| 3 | `ContractNotifier.java:168` 등, `GroupBuyNotifier.java:188-192` | 브랜드 이름 뒤가 늘 「가」입니다. `KoreanJosa`를 써서 「이 · 가」를 맞춰 주세요. |
| 4 | `ContractCloseReasonCode`, `ContractTerminationReasonCode`, `GroupBuyPostHideReason`, `GroupBuyPostRejectReason`, `SuspensionWithdrawReason`, `PostPolicyClause` | 화면에 보이는 사유 이름의 긴 줄표(—)를 「 · 」로 바꿔 주세요. 예: 「당사자 요청 · 조건 다시 협의」 |
