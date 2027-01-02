# SHOWROOMZ 백엔드 요청사항 (2026-12-26)

- **받는 사람**: 김화창 님
- **보내는 사람**: 김태호 (프론트엔드)
- **기준**: back-end `main` 5fe54620 (12-23 배포분). 아래 항목은 모두 이 코드와 대조해 아직 남아 있는 것만 적었습니다.
- 이 문서가 12-19 ~ 12-22에 메신저로 보낸 요청을 **모두 대신합니다.** 이전 메시지에만 있고 여기 없는 항목은 이미 해결됐거나 필요 없어진 것입니다.
- 파일 경로는 `src/main/java/showroomz/` 아래 기준입니다.

프론트는 1220 · 1222 반영분을 다섯 앱 모두 연결해 배포했습니다.

---

## 1. 먼저 봐 주세요

### 1-1. 정산 1번 상세가 열리지 않습니다 (암호화 키 의심)

- **현상**: `GET /v1/creator/settlements/1`과 어드민 정산 1번 상세가 둘 다 열리지 않습니다. 목록은 열립니다. 12-26 운영에서 확인했습니다.
- **의심 원인**: 지급 행에 저장된 계좌번호 복호화 실패. 로그로 확인된 것은 아니고 코드에서 좁힌 결과입니다.
  - `api/common/settlement/service/SettlementPartyViews.java:237`
  - `api/admin/settlement/service/AdminSettlementDetailAssembler.java:242`
- **추정 이유**: `PersonalDataCipher.resolveKey`는 `PERSONAL_DATA_KEY`가 없으면 `jwt.secret`에서 만든 키를 씁니다. 그 상태로 저장한 뒤 전용 키를 넣었거나 `jwt.secret`이 바뀌었다면 예전 값을 풀 수 없습니다.

확인 부탁드립니다.

1. Sentry나 운영 로그에 「고유식별정보 복호화 실패」가 있는지
2. `PERSONAL_DATA_KEY`를 넣은 시점, `jwt.secret`이 바뀐 적이 있는지
3. 맞다면 같은 키를 쓰는 주민등록번호 · 대표자 생년월일 · DI 해시에도 예전 키로 저장된 값이 있는지

예전 키로 풀어 새 키로 다시 암호화해야 하니 **예전 `jwt.secret` 값을 지우지 말고 보관해 주세요.** 실제 정산금을 지급하기 전에는 꼭 해결돼야 합니다.

### 1-2. 운영에서 테스트용 API가 로그인 없이 열려 있습니다

- `global/config/SecurityConfig.java:43`이 `/test/**`를 모두 허용하고, `api/test/controller/`의 컨트롤러에 프로필 제한이 없습니다. 운영도 같은 코드로 뜹니다.
- 주문번호만 알면 배송완료 · 구매확정 처리를, 신청 번호만 알면 인플루언서 입점 신청서 삭제를 누구나 할 수 있습니다.
- `POST /v1/user/auth/local/signup` · `/local/login`(테스트)도 운영 API 문서에 보입니다. 운영에서 필요한지 확인해 주세요.
- **요청**: 정식 오픈 전에 막아 주세요. 지금 반품 · 교환 확인에 배송완료 처리가 필요해서, 당장은 관리자 로그인을 요구하는 방식이면 좋겠습니다.

### 1-3. 파트너센터 주소를 partner.showroomz.co.kr로 바꿉니다

지금 seller.showroomz.co.kr 자리를 partner.showroomz.co.kr로 바꾸기로 했습니다. 12-26 확인 기준으로 아직 DNS에 없고, API도 이 주소의 요청을 막습니다(CORS 403).

1. CloudFront `E2U8I8LP33ZLGG`(seller 배포)의 대체 도메인에 `partner.showroomz.co.kr`을 추가해 주세요. 인증서는 지금 쓰는 `*.showroomz.co.kr`이 그대로 맞습니다.
2. Route 53에 `partner.showroomz.co.kr` → 같은 CloudFront로 A(별칭) 레코드를 추가해 주세요.
3. `application.yml:89`의 `cors.allowed-origins`에 `https://partner.showroomz.co.kr`을 추가해 주세요. 빠지면 화면은 떠도 로그인이 되지 않습니다.

seller 주소는 당분간 함께 열어 두세요. partner가 열리면 프론트에서 홈페이지 버튼 주소를 바꾸고 알려 드리겠습니다. 그 뒤에 seller를 partner로 넘기면 됩니다.

**studio.showroomz.co.kr은 연결된 것을 확인했습니다.** 제안 초대 링크도 열립니다. 이 주소의 카카오 로그인은 스튜디오(Vercel)에서 처리하므로, 서버의 카카오 redirect 목록에는 추가하지 않으셔도 됩니다.

### 1-4. 개인정보처리방침 버전 「v14」

- 대표님이 v1.4 오타라고 확인하셨습니다. 수정 API가 없어 운영 DB에서 고쳐야 합니다. `TermsVersion.versionNumber`와, 같은 값을 복사해 둔 `TermsConsent.versionNumber` 두 곳입니다.
- 이대로 두면 다음 개정본(v1.5 등)이 더 낮은 번호로 판정돼 등록이 막힙니다.

### 1-5. 운영 설정값

| 설정 | 지금 | 요청 |
|---|---|---|
| `contract.fixed-fee-payment-business-days` | 정책값 API에서 `null` | 값을 넣어 주세요. 화면은 임시로 7영업일로 표시합니다. |
| 택배 추적 `DELIVERY_TRACKER_ENABLED` · `DELIVERY_TRACKER_API_KEY` | 확인 못 함(기본은 꺼짐) | 켜져 있는지 알려 주세요. 앱에서 배송 조회가 안 된다는 말이 있었습니다. 켤 때 `ORDER_CLAIM_RECEIVE_BEFORE_ARRIVAL=false`도 필요합니다. |

---

## 2. 소비자 앱

| # | 위치 | 내용 |
|---|---|---|
| 2-1 | `api/app/claim/service/UserClaimQueryService.java:550-583` | 반려 이의가 인용된 상품이 계속 `rejectedAmount`로 잡힙니다. 전체 반려 뒤 인용되면 환불액이 0원으로 보입니다. 인용으로 돌려주는 금액을 내려 주세요. |
| 2-2 | 같은 파일 `:420` | 교환 사유 번복 결제의 `overdue`가 이의 중 기한 멈춤을 반영하지 않습니다. |
| 2-3 | `domain/order/service/UserClaimPresenter.java:86-88` | 고정 배송비 주문에도 「재발송 배송비 · 착불 운임 결제 필요」로 나옵니다. 「교환 배송비」여야 합니다. |
| 2-4 | `api/app/claim/dto/UserClaimDto.java:566` | 상세 응답에 `receivedCarrier`가 없어, 송장을 나중에 입력할 때 받았던 택배사를 미리 채울 수 없습니다. |

---

## 3. 파트너센터

| # | 위치 | 내용 |
|---|---|---|
| 3-1 | `ProductNoticeViews.forms()` | KC 인증이 필요한 소분류에서 의류 · 신발이 아닌 양식을 고르면 서버는 KC 칸을 필수로 검사하지만, `notice-forms` 응답에는 그 조합의 `ruleFields`가 없습니다. 화면에 칸을 그릴 수 없어 등록이 400으로 막힐 수 있습니다. |
| 3-2 | `ProductDto.java:317` (`ProductListItem`) | 항목에 `categoryId`가 없어 카테고리를 표시할 수 없습니다. |
| 3-3 | 상품 목록 · 상세 | 검토 · 서명 대기 계약에 담긴 상품은 삭제가 막히는데, 이를 미리 알 수 있는 값이 없습니다. 삭제 가능 여부를 내려 주세요. |
| 3-4 | `domain/message/type/MessageCardType.java` | 콘텐츠 초안 카드 유형이 없습니다. 초안 제출 id · 계약 · 상태를 내려 주셔야 대화방에서 승인 · 수정 요청을 할 수 있습니다(Y-22). |
| 3-5 | `ConnectionCreatorSearchItem` | 이미 요청 중인 건의 `requestId`와 `lastRejectedAt`이 필요합니다. |
| 3-6 | `SentConnectionRequestItem` · `SentConnectionRequestDetail` | 보낸 요청에 팔로워 수와 제안서 `periodText`가 필요합니다. |
| 3-7 | `ActivityHistoryResponse` | 상대 인스타그램 주소와 연결일이 없습니다(`joinedAt`은 스튜디오에만 내려옵니다). |
| 3-8 | `SellerSettlementBlocks.java:96-104` | 원천징수영수증 행에 소득세와 지방소득세를 나눠 내려 주세요. |
| 3-9 | `PerformanceDailyDto.java:47` | 게시물 주소가 없어 「게시물 보기」를 뺐습니다. |
| 3-10 | `SellerPendingTaskReader.java:52-68` | `/seller/badges`에 반품 · 교환 칸을 따로 두고 `sales`에서 빼 주세요. 반품 · 교환은 입고 · 검수 + 재발송만 셉니다(회수 대기는 브랜드가 할 일이 아님, 12-11 대표 결정). `settlements`에는 현금영수증 확인 건수를 더해 주세요. |
| 3-11 | `SellerCompleteRegistrationRequest` | 온보딩에 브랜드 프로필 칸(이미지 · 소개 · 사이트 링크)이 필요합니다. |
| 3-12 | `SellerPerformanceQueryService` | 성과 보고서 「원가 · 수익 쪽」은 원가를 모두 입력해야 켜집니다. 대표 결정(AA-2)은 「원가를 입력한 상품이 있을 때」입니다. |
| 3-13 | `AnswerTemplateController.java:37` | 답변 템플릿은 요청서 U절에서 대표님이 12-12에 진행을 확정했습니다. 기획 제외를 풀고 U-5(최대 50개) · U-6(제목 중복 금지)를 반영해 주세요. |

---

## 4. 쇼룸 스튜디오

| # | 위치 | 내용 |
|---|---|---|
| 4-1 | `api/app/image/service/ImageService.java:39` | 가입 · 사업자 정보 · 계좌 변경 증빙 한도를 10MB에서 20MB로 올려 주세요(Y-13). 화면은 20MB까지 받습니다. 세금계산서 · 현금영수증은 10MB 그대로입니다. |
| 4-2 | `CreatorBasicInfoDto.java:348-377` | 과세유형 변경 완료 안내에 이전 과세유형이 필요합니다. |
| 4-3 | 같은 파일 `:243-251` | 계좌 변경 반려 안내에 반려된 은행 · 계좌번호(가림 처리)가 필요합니다. |
| 4-4 | `domain/member/creator/type/CreatorBlockedAction.java:24` | [서명 안내 다시 받기]는 이용 정지 중에도 허용입니다. 차단 목록에서 빼 주세요. |
| 4-5 | `CreatorContractDetailResponse.java:99` | 정지로 멈춘 서명 기한의 남은 일수가 필요합니다. 지금은 멈췄는지만 옵니다. |
| 4-6 | `CreatorPerformanceDto.java:339-346` | 구매자 연령대별 여 · 남 인원이 필요합니다. 지금은 비율만 옵니다. |
| 4-7 | 같은 파일 `:115-118`, `:388-390` | 리워드 지급 시각이 없습니다. |
| 4-8 | `ProposalSendDetailResponse.java:17-31` | 제안서 상세에 인사말 `message`가 없습니다. PDF에는 들어갑니다. |
| 4-9 | `ProposalSnapshotContent.java:50` | 제안 상품에 한 줄 소개가 없습니다. |
| 4-10 | `MessageCardResponse.java:113-120` | 자동 안내의 대상 이름(공구명 · 계약명)을 별도 필드로 내려 주세요. 지금은 문장 앞부분을 잘라 씁니다. 이슈 스레드로 가는 링크 유형도 없습니다. |
| 4-11 | `ProposalInviteService.claim` | 심사 중, 승인 뒤 온보딩 전, 반려 뒤 재신청 대기 중인 사람은 로그인 토큰이 없어 초대를 신청에 연결할 수 없습니다. |
| 4-12 | `domain/settlement/type/SettlementStatus.java:19` | 「지급 예정」 색이 회색(`NEUTRAL`)입니다. 1220 기준은 파랑입니다. 화면에서 덮어 쓰고 있어 급하지 않습니다. |

---

## 5. 어드민

| # | 위치 | 내용 |
|---|---|---|
| 5-1 | `AdminSettlementDto.java:341` | 현금영수증에 `confirmedBy`(BRAND / AUTO)와 `autoConfirmAt`을 내려 주세요. 값은 이미 저장돼 있습니다(`SettlementTaxDocument.java:99`, `:103`). |
| 5-2 | 같은 응답 | 세금계산서 공급자(인플루언서) 사업자등록번호가 필요합니다. 홈택스 조회에 씁니다. 저장된 값은 `SettlementTaxDocument.java:59`에 있습니다. |
| 5-3 | `CategoryDto.java:131` | 소분류의 고시 양식(`notice`)이 파트너센터 목록에만 내려옵니다. 어드민 목록에도 내려 주세요. 지금은 어드민에서 양식을 확인 · 지정할 수 없어, 새로 만든 소분류는 화장품 양식이 됩니다. |

---

## 6. 대표님 결정이 나면 필요한 작업

대표님께 따로 여쭤 둔 것입니다. 답이 오면 전달드리겠습니다.

- **반려 이의 기각(D16)**: 소비자 앱이 이의를 실제로 접수하기 시작해 급해졌습니다. 기각할 방법이 없으면 그 건의 결제 기한이 계속 멈춥니다.
- **옛 카테고리 상품 옮기기(D10)**: 새 「뷰티」에는 상품이 0건, 옛 「뷰티」에는 11건 있습니다.
- **공용 제안 링크**: 닫은 링크가 [PDF] · [링크 복사] · [안내문 복사]를 누르면 다시 열립니다.
- **가입 화면 브랜드명**: 가입은 공백을 막고(`SellerSignUpRequest`), 브랜드 프로필은 공백을 허용합니다.

---

## 7. 데이터 확인 (12-19에 본 것이라 지금은 다를 수 있습니다)

- 김태호네이버쇼룸 계정의 휴대폰 번호가 비어 있습니다.
- 공구 #2: 주문이 0건인데 10-06부터 「주문 종결 대기」에 멈춰 있고, 「계약 이행 확인」이 두 번 기록돼 있습니다.
- 공구 #4: 숫자가 서로 다릅니다(주문 3 · 종결 5/5 · 구매확정 4).

---

## 8. 받아야 할 것

- 앱 심사용 계정 아이디 · 비밀번호 (비밀번호는 이 문서나 단체방 말고 따로 전달해 주세요)
- 지금 운영 결제창이 테스트용인지 실제 결제인지
- 위 항목들의 대략적인 일정
