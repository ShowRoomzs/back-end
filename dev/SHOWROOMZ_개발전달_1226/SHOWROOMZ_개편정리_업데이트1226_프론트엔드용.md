# 어드민 · 파트너센터 · 쇼룸 스튜디오 개편 정리 업데이트 (12.26) — 프론트엔드용

12.20 전달 묶음 이후 바뀐 것과, 12.20 시안에 있었지만 그때 문서에 적지 않은 것(5-2 · 6-2)을 담았습니다 · **어드민은 홈부터 상품 관리까지 11개 화면**이고, 계약 관리부터 뒤쪽은 다음 묶음입니다 · HTML 시안은 시각 · 동작 스펙이며 프로덕션 코드가 아닙니다 · 자세한 규칙은 각 화면 위쪽 메모와 디자인 시스템에 있습니다

- **대상**: 김태호 (프론트엔드)
- **기간**: 2026.12.20 ~ 12.26 (어드민은 10.21 공유본 이후)
- **기준**: 이 묶음의 `1_디자인_어드민/` · `2_디자인_파트너센터/` · `3_디자인_쇼룸스튜디오/` (파일마다 최신 판 하나)
- **비교한 코드**: front-end-admin 522d852(12.22) · front-end-partners c22ec31(12.22) · front-end-studio 253daff(12.22) · back-end 5fe5462(12.23). 그 뒤에 고친 것이 있으면 지금 코드가 맞습니다
- **작성**: 2026.12.26

> **먼저 볼 것** — ① **1장**: 서버에는 값이 생겼는데 화면이 아직 개발용 값이나 「준비 중」을 쓰는 곳입니다. 화면은 이미 있으니 연결만 하면 됩니다 ② **2 ~ 4장**: 어드민 11개 화면을 새로 그렸습니다. 목록 옆에서 바로 보고 처리하는 화면입니다 ③ **AF-57**: 브랜드가 쓴 상품 설명 HTML이 어드민에서 그대로 실행될 수 있어 먼저 막아야 합니다 ④ 어드민의 계약 · 공구 · 거래 · 정산 · 문의 · 게시물 · 지표 · 약관 화면은 **지금 시작하지 마세요**(9장) ⑤ **5-2 · 6-2**: 파트너센터의 계약 · 공구 · 상품 등록 · 이슈 스레드 화면은 12.20 시안에서 배치가 바뀌었는데 문서에 적지 않아 개발된 화면이 옛 배치입니다. 이번에 모두 적었습니다.

화면 번호는 **파일 이름의 번호**입니다. 어드민 14는 `ui-admin-14-brands.html`, 파트너센터 13은 `ui-partner-13-settlement.html`입니다. AF · AG · AI · AJ · AK로 시작하는 번호는 `4_기획문서/`의 백엔드 수정요청서 번호이고, 「결정 7-01」 같은 번호는 「개편정리 기획용」 1장의 번호입니다.

## 1. 서버에 생긴 값에 연결하기

### 1-1. 파트너센터

| 화면 | 지금 코드 | 연결할 서버 값 |
|---|---|---|
| 05c 제안 | `proposals/services/proposalService.ts` · `useProposalOptions.ts` 13이 개발용 값, `common/router/routes.tsx` 108 · 150은 개발 화면에만 열림 | `/v1/seller/proposals`(목록 · 만들기 · 조회 · 고치기)와 그 아래 `form-sources` · `{id}/duplicate-form` · `delete-preview` · `delete` · `{id}/recipients` · `{id}/thread-sends` · `{id}/invites` · `{id}/public-link/close` · `{id}/guide-text` · `invites/{code}/pdf`. 보낸 제안은 `/v1/seller/proposal-sends/{sendId}`(조회 · `cancel` · `pdf`), 대화방 안의 제안은 `/v1/seller/threads/{threadId}/proposals` |
| 05 연결·소통 · 보낸 요청(B) | `connections/services/requestService.ts` 22의 `IS_REQUEST_MOCK`. 보낸 요청 탭 · [제안서] 버튼 · 인플루언서 정보 창이 모두 이 값에 묶여 있음 | `/v1/seller/connection-requests`(목록 · 보내기 · `{requestId}` · `{requestId}/cancel`). 첨부는 `attachments/presign` → `attachments/{attachmentId}/complete`(PATCH), 내려받기는 `attachments/{attachmentId}/download` |
| 05 연결·소통 · 활동 이력(A1a) | `useConnectionRequests.ts`의 `useActivityHistory` | `GET /v1/seller/connections/threads/{threadId}/activity-history` |
| 05 연결·소통 · 초안 카드(A19 ~ A22) | `useDraftSubmissions`가 개발용 값. 회신(`useReplyDraft.ts`)은 이미 연결돼 있음 | 계약 상세의 `draftSubmissions`. 대화방의 카드는 `threadMessageId`로 찾습니다(쇼룸 스튜디오 `draftService.ts`와 같은 방법) |
| 08 계약 관리 | `contracts/constants/serverGaps.ts` 12 · 22 | `postRetentionDays` · `sampleProvided` · `sampleComposition`(이름 같음), 지급 시점 `CONTRACT_SIGNED`, 제안에서 가져오기 `GET /v1/seller/contracts/proposal-import`. 대화방의 수락한 제안 카드 [이 조건으로 계약 작성] (`ThreadPanel.tsx` 196)도 지금은 빈 초안을 엽니다. 같은 값으로 채워 주세요 |
| 06 기본정보 · 대표자 생년월일(1-A ~ 1-C) | `basicInfoService.ts` 37 ~ 43 · `BusinessInfoTab.tsx` 254 ~ 271이 「등록됨」으로만 보여 주고 직접 고치게 함 | `representativeBirthdate`(「1985.03.14」)를 그대로 보여 주고, 바꿀 때는 다른 사업자 정보처럼 [변경 요청]으로 |
| 04 상품 관리 | `noticeForms.ts` 473의 칸 목록 | `GET /v1/seller/products/notice-forms`와 `noticeType`. 두 양식을 서버에서 고친 뒤(AK-15) |
| 06 기본정보 · 배송·반품 정책(5-A) | `storeManagement/constants/claimDeliveryFees.ts`의 상수 | `GET /v1/seller/basic-info/delivery-policy`의 `returnDeliveryFee` · `exchangeDeliveryFee`. 온보딩(03)도 같은 상수를 쓰는데, 정식 토큰을 받기 전이라 그대로 둡니다 |
| 10a 주문 | `orderService.ts` 94 | `shipDuePaused` · `shipDueRemainingMinutes`(이름 같음) |
| 11 반품·교환 | `claimService.ts` 67 · 88 | `dispute`(`filed` · `filedAt` · `accepted` · `acceptedAt` · `deadlinePaused`), 상세의 `sameBoxClaims` |
| 12 성과 | `usePerformanceQueries.ts` 57 ~ 74 · `performance/constants/params.ts` 91 | 상세의 `daily`, 게시물 `info`, 상품의 `options`, `ordersClosedAt` · `settlementConfirmedAt` · `report`, 보고서 `GET /v1/seller/performance/group-buys/{groupBuyId}/report` |
| 13 정산 | `settlement/constants/serverGaps.ts` 16 · `settlementService.ts` 133 | `cashReceipt`(`status` · `submitDueDate` · `submitOverdue` · `autoConfirmAt`), `payoutFailure`(`failedAt` · `amount` · `reasonLabel`), `payoutForecast`(`sentence`), 원천징수영수증 문서 `WITHHOLDING_RECEIPT` |
| 16 홈 | `home/utils/guide.ts` 47 ~ 51의 `guide.stepState` | 서버 이름은 `guide.current`이고 안에 `connection.pendingRequestCount` · `contract.signatureDeadlineAt` · `open.postStatus`가 있습니다 |
| 22 알림 | `notificationTarget.ts` 110 · 138 | `PROPOSAL_ACCEPTED` · `PROPOSAL_REJECTED` · `CONTRACT_TERMINATION_REJECTED` · `SETTLEMENT_PAYOUT_FAILED`가 생겼습니다 |
| 05b 자동 안내 | `threadService.ts`의 `ThreadEventCode` · `ThreadEventCard.tsx` 88 | 새 코드(`CASH_RECEIPT_REQUESTED` 등)를 더하고, 문장은 서버의 `text`를 그대로 그립니다 |

### 1-2. 쇼룸 스튜디오

| 화면 | 지금 코드 | 연결할 서버 값 |
|---|---|---|
| 04 받은 제안서(S14 ~ S19a) | `connections/services/proposalService.ts` 15 | `/v1/creator/proposal-sends/{sendId}`(조회 · `accept` · `reject` · `pdf`), 대화방 안의 제안 `/v1/creator/threads/{threadId}/proposals` |
| 04 연결 요청 상세(S12 ~ S12d) | 개발용 값 | `/v1/creator/connection-requests`(목록 · `{requestId}` · `accept` · `reject` · `attachments/{attachmentId}/download`) |
| 04 활동 이력(S1a) | `brandInfoService.ts` 21 | `GET /v1/creator/connections/threads/{threadId}/activity-history` |
| 01m 제안 초대 | `invite/constants/invite.ts` 7 | `GET /v1/common/proposal-invites/{code}`, 거절 `POST /v1/common/proposal-invites/{code}/decline`, 이어받기 `POST /v1/user/proposal-invites/{code}/claim` |
| 06 계약 관리 | `contracts/utils/devFill.ts` 18 | 계약 상세의 `postRetentionDays` · `sampleProvided` · `sampleComposition` |
| 10 정산 | `cashReceiptDue.ts` 23 · `settlement/utils/detail.ts` 83 · `settlement/types.ts` 97 · 217 · 229 · 493 · 553 | 목록과 상세의 `cashReceipt` · `submitDueDate` · `submitOverdue` · `payoutFailure` · `payoutForecast`. 요약의 `payoutScheduled`에는 지급이 실패한 건도 들어 있고, 그 수는 `retryCount`입니다(`SettlementListParts.tsx` 66) |
| 04b 자동 안내 | 현금영수증 카드의 이름이 화면은 `CASH_RECEIPT_REQUIRED`(`EventCard.tsx` 22 · 43, `threadService.ts` 253 · 256 · 391) | 서버 이름은 `CASH_RECEIPT_REQUESTED`이고 문장에 기한이 들어 있습니다. `EventCard.tsx` 34의 번호 표는 서버의 `eventNumber`로 바꿉니다. 새 코드는 `TAX_TYPE_CHANGE_*` · `BUSINESS_TYPE_CHANGE_*` · `ACCOUNT_CHANGE_RECEIVED` · `ACCOUNT_CHANGE_APPROVED` · `ACCOUNT_CHANGE_REJECTED` · `WITHDRAWAL_REJECTED` · `CONTRACT_TERMINATION_REJECTED` · `DRAFT_APPROVED` · `DRAFT_REVISION_REQUESTED` · `DRAFT_DEEMED_APPROVED`. 링크 글자는 승인 「기본정보 보기」, 반려 「이유 보기」이고 접수 안내에는 링크가 없습니다(04b W3) |
| 09 성과 | `performance/utils/devFill.ts` 30 · 55 · 72 | 게시물 `info`, 상품의 `options`, `daily`, `ordersClosedAt` · `settlementConfirmedAt` · `reportAvailable`, 보고서 `GET /v1/creator/performance/{groupBuyId}/report` |

### 1-3. 이름이 다른 값

화면이 임시로 붙인 이름과 서버 이름이 다릅니다. 서버 이름으로 바꿔 주세요.

| 쓰는 곳 | 화면의 임시 이름 | 서버 이름 |
|---|---|---|
| 성과 · 날짜별 조회와 주문 | `views` · `hourlyViews` · `hourlyOrders` | `postImpressions` · `hours[].postImpressions` · `hours[].orders` |
| 성과 · 게시물 정보 | `createdAt`(쇼룸 스튜디오는 `postedAt`) · `exposureStart` · `exposureEnd` | `publishedAt` · `exposedFrom` · `exposedTo` |
| 성과 · 옵션별 판매 | `priceDelta` | `extraPrice` |
| 파트너센터 반품·교환 · 반려 이의 | `disputedAt` | `filedAt` |
| 정산 · 지급 실패 사유 | `failReason` | `payoutFailure.reasonLabel` |
| 파트너센터 홈 · 첫 공구 가이드 | `stepState` | `current` |

### 1-4. 「게시물 보기 ›」

성과 상세의 「게시물 보기 ›」는 지금 눌리지 않습니다(파트너센터 `PerformanceCards.tsx` 255, 쇼룸 스튜디오 `PerformanceCards.tsx` 596). 새 주소를 기다리지 말고 **그 공구의 공구 상세**(파트너센터 09 · 쇼룸 스튜디오 07)로 보내 주세요. 게시물은 공구 상세의 게시물 카드에서 봅니다.

### 1-5. 서버를 기다리는 것

| 번호 | 무엇 | 그때까지 |
|---|---|---|
| AK-13 | 쇼룸 현황의 「팔로워 구매 경험」 「방문 많은 시간대」, 연령대 구분, 성과의 연령대별 인원과 리워드 지급일 | 지금처럼 「준비 중」 |
| AK-19 | 공구 상세의 상품별 판매 금액과 리워드(쇼룸 스튜디오 07) | 지금처럼 「준비 중」 |
| AK-20 | 파트너센터 온보딩의 브랜드 프로필 | `SHOW_BRAND_PROFILE`을 끈 채로 둡니다 |

## 2. 어드민 공통 규칙

디자인 시스템(`SHOWROOMZ_웹_디자인시스템_v1_2.html`) **14장 「새 화면 규칙」**에 같은 내용이 있습니다.

| 항목 | 스펙 | 근거 |
|---|---|---|
| 화면 모양 | 파트너센터 · 쇼룸 스튜디오와 맞추지 않습니다. 운영팀이 그 화면에서 하는 일에 맞춰 화면마다 모양이 다르고, 메뉴 · 글자 · 버튼 · 색만 같습니다 | 7-01 |
| 목록 화면(04 · 12 · 14 · 16) | 왼쪽 표 + 오른쪽 요약(420px, 상품 관리는 440px). 줄을 누르면 오른쪽만 바뀌고, 급한 처리와 메모는 그 자리에서 합니다. 표가 길면 표 안에서만 스크롤하고, 20 · 50 · 100개씩 봅니다 | 7-09 · 7-11 · 7-13 · 7-15 |
| 심사 화면(02 · 03 · 05) | 왼쪽 신청 목록(296px) + 오른쪽 신청 내용. 처리하면 다음 신청이 바로 열립니다 | 7-05 |
| 상세 화면(13 · 15 · 18) | 위쪽 숫자를 누르면 바로 아래 목록이 바뀝니다. 오른쪽 칸(380px)에 처리 · 연락처 · 메모 · 처리 이력. 「이전 · 다음」 버튼은 없고, 이름 왼쪽 ← 버튼(36px)이 보던 목록으로 돌아갑니다 | 7-10 |
| 주소 | 고른 줄 · 탭 · 정렬 · 쪽을 주소에 남깁니다. 링크로 들어오거나 뒤로 가도 같은 화면이 열립니다 | AF-21 · AF-29 · AF-54 |
| 왼쪽 메뉴 | 12개 한 벌. 이름과 순서는 지금 `common/constants/menu.ts`와 같습니다. 시안 메뉴에 있는 「수수료·정책」은 화면이 없으므로 넣지 않고, 시안이 없는 메뉴(공구 게시물 · 운영자 계정 관리 · 소셜 로그인 설정)는 지금 화면을 그대로 둡니다 | 1-02 |
| 메뉴 숫자 | 처리할 일의 수. 실패나 기한을 넘긴 일이 있는 메뉴만 빨강, 나머지는 바탕 없는 회색 숫자. 위 숫자 = 아래 숫자의 합, 모두 더하면 홈의 할 일 수. 회원 관리 아래의 브랜드 · 인플루언서 숫자는 회원 수가 아니라 **탈퇴 승인을 기다리는 수**, 0이면 그리지 않음 | 7-03 · AI-22 · AF-34 |
| 처리 기한 | 모두 접수일 + 3영업일(그날 23:59). 남으면 「MM.DD까지」, 지나면 빨강 「N일 지남」(달력 날짜로 셈). 입점 관리에서는 오늘이나 다음 영업일이 기한이면 노랑. 서버가 내려 주는 기한을 씁니다(화면에서 48시간으로 세던 `elapsedTime.ts`는 삭제) | 1-03 · AF-3 · AF-21 |
| 상태 | 새 화면은 배지를 쓰지 않고 글자로 적습니다. 활성 · 탈퇴 · 진열 · 없음은 회색, 나머지는 기본 글자색. 이름은 「탈퇴 대기」 | DS 7장 · 14장 |
| 빨강 | 기한을 넘긴 일과 실패, 되돌릴 수 없는 처리의 마지막 버튼에만 | DS 14장 |
| 확인 창 | 승인 · 반려 · 탈퇴 · 이용 정지는 창에서 한 번 더 묻고, 다시 진열과 메모는 바로 처리합니다 | 7-14 · 7-15 |
| 마우스 · 키보드 | 누를 수 있는 것은 마우스를 올리면 모두 반응합니다(줄 · 탭 = 연한 회색 바탕, 파란 글자 = 밑줄, 버튼 = 테두리나 바탕이 진해짐). 파란 테두리는 키보드로 옮겨 갈 때만 보입니다 | AF-29 |
| 복사 | 「복사」 자리에 체크가 1.2초 보였다가 돌아옵니다. 알림은 띄우지 않습니다 | AF-29 |
| 관리자 메모 | 쓸 때마다 쌓이고 최신이 맨 위. 300자. 내가 쓴 것만 24시간 안에 고치거나 지우고, 창을 띄우지 않습니다 | 7-14 · AF-52 |
| 처리 이력 | 최신 3건. 4건부터는 「이전 이력 N건 보기」를 눌러 그 자리에서 펼칩니다 | AF-35 · AF-43 |
| 알림(토스트) | 오른쪽 위 3초, 흰 바탕에 초록 체크. 자리와 시간은 지금 `common/constants/toast.ts`와 같고, **왼쪽 색 선만 뺍니다** | DS 10장 |
| 가린 값 | 인플루언서 이름 · 휴대폰 · 이메일과 브랜드 담당자는 가리지 않습니다. 인플루언서 생년월일은 [보기], 소비자의 이름 · 휴대폰 · 생년월일은 [가린 정보 보기]로 최고관리자만 이유를 고르고 10분 동안 봅니다 | 7-12 · 7-13 · AF-41 |
| 말투 | 화면 글은 짧은 합니다체 · 「운영자」. 상대에게 보내는 글은 해요체 | — |
| 부르는 말 | 1:1 대화 「소통 스레드」 · 운영자와의 대화 「운영팀 채널」 · 돈은 「지급 실패」 「재지급」(「분배」 「클로백」은 쓰지 않음) | AI-2 · AJ-23 |
| 그림 | 이모지와 글자로 만든 기호(✓ ✕ !)는 선 아이콘으로 바꿉니다. 색 타일과 왼쪽 색 선은 쓰지 않습니다 | DS 14장 |
| 설계 메모 | 시안의 `.stage` 밖 글(위쪽 메모 · 표 · 상태 설명)은 화면에 넣지 않습니다 | — |

## 3. 어드민 화면

파일 이름의 앞부분 `ui-admin-`은 뺐습니다. 「새로」는 10.21 공유본에 없던 파일입니다. 상태 번호(A1, C1 …)는 파일 안의 화면 이름입니다.

| 메뉴 (파일 · 판) | 볼 것 | 요청서 |
|---|---|---|
| 홈 (`00-home` rev.8 · 새로) | 위에서부터 ① 할 일 숫자 한 줄(급한 일 + 공구가 진행되는 순서 5단계 + 입점 · 회원 · 문의)과 누른 칸의 목록(H1 · H1-c) ② 이번 달 거래액과 최근 14일, 어제 같은 시각과 나란한 오늘 숫자 4개 ③ 일정 달력과 누른 날의 목록(H1-d) ④ 판매 중인 공구 5건(H1-b). 할 일이 없을 때(H2) · 배송 추적이 늦을 때 배너(H3). 할 일은 지금 응답으로 만들 수 있고, 새로 필요한 값은 AI-18 ~ AI-22. **계약 · 공구 · 거래 · 정산 · 문의로 가는 링크는 지금 있는 화면**으로 잇습니다 | AI-14 · AI-17 · AI-22 |
| 입점 · 브랜드 (`02-onboarding-brand` rev.5 · 새로) | 목록과 상세를 합친 한 화면(A1). 서류 크게 보기는 새 창 없이 오른쪽 자리에서: 50 ~ 400%, 끌어서 옮기기, 좌우 90° 돌리기, 원본 열기, ← → 키, PDF(D1). 간이과세자가 내지 않은 서류는 「제출 안 함」(A1-c). 반려 사유 6종(C1) · 처리한 뒤 다음 신청(T) | AF-19 · AF-20 · AF-21 |
| 입점 · 인플루언서 (`03-onboarding-influencer` rev.10) | 같은 틀. 팔로워 수와 [인스타그램에서 확인]이 맨 위. 「기타」로 반려하면 「신청자에게 보낼 사유」가 필수(C1-b). 14일 재신청 제한 문구 삭제. 반려한 신청은 14일 뒤 파기(B3 · B3-b) | AF-18 · AF-21 · AF-24 · AF-25 |
| 입점 · 변경 요청 (`05-change-requests` rev.13) | 서류와 **바뀌는 값**을 나란히, 안 바뀌는 값은 접어 둠(A1). 브랜드와 인플루언서로 나눠 보기, 같은 회원의 다른 대기 요청 [열기]. 요청 6종: 사업자 정보 · 정산 계좌(A2 · B2) · 개인사업자로(A3) · 비사업자로(A4) · 사업자 구분(A5, 서류 2개) · 과세유형(A6, 서류 없이 홈택스 확인). 반려 사유는 요청마다 다름(화면 아래 표) | AF-6 · AF-20 · AF-22 · AF-23 |
| 회원 · 브랜드 목록 (`14-brands` rev.11) | 표 6열과 오른쪽 요약(A1). 정렬 6가지(S1), 기본은 「확인할 일 먼저」. 검색은 브랜드명 · 번호 · 담당자 · 연락처 뒤 4자리 · 사업자등록번호(A5). 탈퇴 승인과 반려(C1 · C2) · 정지 해제(C3) · 메모 쓰기(A3) | AF-29 · AF-33 · AF-34 |
| 회원 · 브랜드 상세 (`15-brand-detail` rev.11) | 숫자 5개를 누르면 목록이 바뀜(A1 ~ A1-e). 처리 칸은 오른쪽 맨 위(A2 · A3), [이용 정지]는 오른쪽 맨 아래 고정. 정지 창(M1)은 고른 사유에 따라 「브랜드 몫 지급」 줄이 바뀜. 탈퇴한 브랜드(A4)는 보관 기한 한 줄만 | AF-33 · AF-35 · AF-52 · AJ-23 |
| 회원 · 인플루언서 목록 (`16-influencers` rev.12) | 14와 같은 구조. 열은 쇼룸 · 이름과 연락처 · 상태 · 확인할 일 · 기한 · 진행 중 공구. 이름과 휴대폰은 가리지 않음 | AF-38 · AF-41 |
| 회원 · 인플루언서 상세 (`18-influencer-detail` rev.7) | 15와 같은 구조. **과세유형 확인 칸**(A5): 홈택스에서 본 유형을 고르고 [확인 완료]. 고른 것과 다르면 창(M5)으로 한 번 더 묻고 바꿈, 반려는 없음. 생년월일 [보기] (M6 · A1-f) · 고정 지급비 표시(A1-d) | AF-18 · AF-41 · AF-43 · AF-46 · AF-52 |
| 회원 · 소비자 목록 (`12-consumers` rev.3 · 새로) | 14와 같은 구조. 주문번호(A2) · 휴대폰 뒤 4자리(A3)로 검색. 정지 해제와 이의 신청 기한(A4), 환불 실패가 있으면 맨 위 할 일(A6). 이름과 휴대폰은 가린 값 | AF-15 · AF-47 |
| 회원 · 소비자 상세 (`13-consumer-detail` rev.15) | 숫자 3개(주문 · 반품·교환 · 문의)와 목록. [가린 정보 보기] (M2 · A1-d)는 최고관리자만 10분. 약관 동의 4줄(필수 2 · 선택 2). 메모 수정과 삭제(A1-e · A1-f). 배송지 · 내외국인 · 통신사 칸 삭제 | AF-12 · AF-18 · AF-50 · AF-52 |
| 상품 관리 (`04-product-management` rev.11 · 새로) | **상세 화면이 없음**. 탭 4개(전체 · 재검토 대기 · 미진열 · 진열)와 공구 상태 선택. 재검토 대기는 「브랜드가 고친 내용」을 전 · 후로(A2), [다시 진열]은 창 없이 바로, [미진열 유지]는 사유 필수(M2). 상품 설명은 240px까지 + [모두 보기] (M4) · 이미지 크게(M3) · 카테고리와 고시 양식 표는 제목 옆 링크(G1) | AF-54 · AF-57 · AG-2 |
| 디자인 시스템 (`SHOWROOMZ_웹_디자인시스템_v1_2` · v1.1에서 업데이트) | **14장 새 화면 규칙**, 7장 상태 사전, 5장 메뉴 숫자 규칙. 색 · 글자 · 컨트롤 값은 그대로 | — |

## 4. 어드민 — 지금 코드에서 바꿀 파일

| 코드 (12.22) | 할 일 | 요청서 |
|---|---|---|
| `home/components/TodoTable.tsx` · `HomeRail.tsx` · `home/constants/labels.ts` 62 · 67 | 새 홈으로 교체. 「급한 순 · 사이드바 배지 합」 「자동 실행」 문구와 「!」 「✓」 글자 삭제 | AI-14 · AI-17 |
| `seller/pages/SellerRegistrationManagement` · `SellerRegistrationDetail` · `seller/components/DocumentPreviewModal` · `seller/constants/params.ts` · `seller/utils/elapsedTime.ts` | 두 화면을 하나로. 상세 주소로 들어와도 같은 화면. 서류 창 대신 오른쪽 자리에서 크게 보기, 반려 사유 6개, 기한은 서버 값으로 | AF-19 · AF-20 · AF-21 |
| `creator/pages/CreatorApplicationManagement` · `CreatorApplicationDetail`(110 · 436 · 443) · `ApplicationRejectionModal` 196 | 같은 방식. 14일 문구 삭제, 「신청자에게 보낼 사유」 칸 | AF-21 · AF-24 · AF-25 |
| `changeRequest/pages/ChangeRequestManagement` · `ChangeRequestDetail` · `EvidencePreviewModal` | 한 화면으로. 서류 창 삭제, 응답의 `changed`로 바뀌는 값과 아닌 값을 나눔 | AF-20 · AF-22 · AF-23 |
| `brandMember/pages/BrandMemberList.tsx` · `BrandMemberDetail.tsx` · `BrandCards.tsx` · `BrandRail.tsx` · `copy.ts` | 새 목록과 상세. 개발용 값을 쓰는 「최근 문의」 카드(`BrandCards.tsx` 429 ~ 476 · `mocks/brandMock.ts`)는 없어지고 「운영팀 채널」 한 줄로 바뀜 | AF-29 · AF-35 · AJ-23 |
| `influencerMember/pages/InfluencerMemberList.tsx` · `InfluencerMemberDetail.tsx` · `InfluencerTopCards.tsx` · `TaxTypeModals.tsx` · `influencerMember/constants/copy.tsx` | 새 목록과 상세. CI · DI 줄과 과세유형 반려 창 삭제 | AF-18 · AF-38 · AF-43 · AF-46 |
| `consumer/pages/ConsumerManagement.tsx` · `ConsumerDetail.tsx` · `RailCards.tsx` | 새 목록과 상세. 가입 수단 필터와 배송지 카드 삭제, [활성으로 변경] → [정지 해제] | AF-18 · AF-47 · AF-50 |
| 상품 목록 · `ProductDetailPage.tsx` | 상세 화면을 없애고 목록 옆으로. 다른 화면의 상품 링크도 이리로. 상품 설명은 `dangerouslySetInnerHTML`에 넣기 전에 `DOMPurify`로 거름 | AF-54 · AF-57 |
| 사이드바 · `common/constants/toast.ts` | 급한 메뉴만 빨강 숫자, 알림의 왼쪽 색 선 삭제 | AI-22 · DS 10장 |
| `index.html` | 브라우저 탭 아이콘과 탭 이름 「어드민 \| 쇼룸즈」. 지금은 Vite 기본 아이콘과 「front-end-admin」. 파일은 `7_탭_아이콘/어드민/` | AK-32 |

## 5. 파트너센터 — 바뀐 화면

상태마다 무엇이 바뀌었는지는 「화면별 변경기록」에 있습니다. 세 서비스 모두 처리 이력 줄은 날짜와 처리자를 한 줄로 두고, 제목만 낱말 단위로 줄을 바꿉니다.

### 5-1. 12.20 뒤에 바뀐 것

| 화면 (파일 · 판) | 바뀐 것 | 요청서 |
|---|---|---|
| 회원가입 (`02-signup` rev.4 · 묶음에 처음) | 서류 PDF 가능 · 1개 5MB, 결과는 「이메일」로만 · 심사 「영업일 기준 3일」, 「세금계산서 이메일」, 계좌번호는 숫자만 10 ~ 16자리 | AK-18 · AF-27 · Y-13 |
| 상품 관리 (`04-product-management` rev.37) | 운영팀이 미진열을 유지하면 「미진열」로 돌아가고 새 사유가 같은 자리에 보임(B14 · B15) · 건강기능식품 고시 칸(B1d · C2) | AG-2 · AK-15 |
| 기본정보 (`06-basic-info` rev.22) | 개인사업자의 **일반과세자 ↔ 간이과세자 변경 요청**(1-C2, 간이에서 일반으로 바꾸면 신고번호와 신고증도) · 법인은 바꿀 수 없다는 안내 · 서류 5MB · 결과는 「알림으로」. 하위 메뉴의 「택배 연동 · 준비중」 삭제(`SubNav.tsx` 47) | AF-22 · AF-27 · Y-13 · V-7 |
| 계약 관리 (`08-contracts` rev.24) | 표준 조항 카드와 전문은 서버가 주는 v1.6 문안 그대로, 「법률 검토 후 확정됩니다」 두 곳 삭제(`ClausesModal.tsx` 36 · `ClausesCard.tsx` 30) · 만료 이력은 「서명 기한이 지나 만료 · 시스템」(B7) | AG-22 · AK-16 |
| 주문 (`10a-orders-new` · `10b-orders-prep` · `10c-orders-shipping` · `10e-orders-all`) · 취소 (`10d-orders-cancel`) | **택배사 12곳**(CJ대한통운 · 우체국택배 · 한진택배 · 롯데택배 · 로젠택배 · 경동택배 · 대신택배 · 일양로지스 · CU 편의점택배 · GS25 편의점택배 · 합동택배 · 우리택배, 이 순서 그대로) · 「택배사 일괄 적용」의 첫 줄은 「선택해 주세요」 | AK-3 · Y-21 |
| 반품·교환 (`11-claims` rev.7) | 검수 화면의 금액 줄을 고정 배송비로(B1 · B1o · B1r · B2 · B2b · B2c) · 「법적 근거」 선택 칸 삭제, 사유에 따라 한 줄로 · 사유 필터에서 「사이즈가 맞지 않음」을 빼고 「기타」 · 교환 검수 안내 문구(A5) | AK-2 · AK-12 · AK-14 |
| 정산 (`13-settlement` rev.19) · 성과 (`12-performance` rev.16) | 배송비 세 줄의 이름: 「배송비」 · 「교환 · 재발송 배송비」 · 「반품 시 뺀 배송비」, 요약은 「배송비 합계」. 현금영수증 날짜의 이름은 「제출일」이고 지금 화면의 「제출 · 날짜 시각」이 맞으므로 그대로 둠 | AK-4 |
| 공구 관리 (`09-groupbuys` rev.11) | 공구는 운영팀이 만듭니다. 목록이 비어 있을 때 「계약이 체결되면 운영팀이 공구를 만들어요」(A2) | AK-30 |
| 온보딩 (`03-onboarding` rev.10) | 화면은 그대로. 맨 위 「브랜드 프로필」은 서버가 받을 수 있게 되면 켬 | AK-20 |
| 사용 가이드 (`21-tutorial` rev.6) | 사진 40장과 뒤 화면 3장을 다시 찍음. 파일 이름은 같으니 `guide/` 폴더를 통째로 바꾸면 됨. 글 한 곳(반품·교환 6장의 「재발송비는」 → 「교환 배송비는」)과 테두리 위치 두 곳(계약 10장 · 반품·교환 5장)도 바뀜: `guide/guideContent.ts` 332 · 521 · 525, 값은 `guide/guide-content.json` | — |

### 5-2. 12.20 시안에 있었지만 문서에 적지 않은 것

아래 화면은 12.20 묶음의 시안에서 이미 배치가 바뀌어 있었는데, 그때 문서에는 문구만 적고 배치는 적지 않았습니다. 그래서 지금 개발된 화면은 옛 배치입니다. **정책과 버튼의 동작은 그대로이고, 배치와 보여 주는 방식만** 시안에 맞추면 됩니다. 자세한 내용은 요청서의 번호에 있습니다.

| 화면 (파일 · 상태) | 지금 코드 | 바꿀 것 | 요청서 |
|---|---|---|---|
| 계약 목록 (`08-contracts` A1) | 「생성일」 칸, 「총 N건」(`columns.tsx` 68 · `ContractListPage.tsx` 177) | 「생성일」 → **「다음 할 일」**, 위 줄에 「내 서명이 필요한 계약 N건」, 정렬에 「기한순」. 서버 값이 필요함 | AK-21 |
| 계약 상세 (`08-contracts` B3c ~ B9) | 카드 7개를 세로로(`ContractReadView.tsx` 262) | 왼쪽은 계약 내용 한 장, **오른쪽은 상태 패널**(남은 날 · 상태 한 문장 · 서명 칸 2개 · 단계 4개 · 버튼 · 이력). 맨 위에 [목록] [‹ 이전] [다음 ›], 위쪽 안내 배너는 없앰, 「모두싸인」 → 「전자계약 서비스」 | AK-22 |
| 계약 작성 (`08-contracts` B1 ~ B3 · B2a) | 카드 한 줄 + 아래 고정 버튼(`ContractForm.tsx` 555) | **2단 + 오른쪽 고정 패널**(남은 필수 수 · 단계 4개 · 바로가기 7줄 · [검토 요청] [임시저장]). 계약 상품은 하나가 두 줄, 「자문대기 · PG」 글 삭제 | AK-23 |
| 공구 상세 (`09-groupbuys` B1 ~ B7) | 카드 10개(`GroupBuyDetailPage.tsx` 214 ~ 286) | 왼쪽은 지금 볼 카드 → 판매 요약 → 상품별 판매 → 게시물 → 계약 조건, 오른쪽은 상태 패널 | AK-24 |
| 상품 등록 · 수정 (`04-product-management` B1 ~ B15) | 제목 하나, 위쪽 배너, 오른쪽 버튼(`RegisterProductPage.tsx` 514 ~) | 섹션마다 카드, 오른쪽에 「상태」 카드와 「바로가기」, 아래 고정 줄에 저장 결과 한 줄과 [저장]. 수정 화면의 제목은 상품명 | AK-25 |
| 이슈 스레드 (`14-issue-thread` T1 ~ T4) | 큰 고정 카드와 요청 카드(`IssuePin.tsx` · `ThreadPanel.tsx` 396) | 가운데는 대화와 한 줄 안내만, 금액과 버튼은 **오른쪽 패널**로. 쇼룸 스튜디오의 `IssuePanel.tsx`와 같은 구조 | AK-26 |
| 반품·교환 목록 (`11-claims` A1) | 처리 대기 2칸(`ClaimListParts.tsx` 17 ~ 24) | 입고 확인 · 검수 · 재발송 3칸. 서버가 수를 나눠 준 뒤 | AK-27 |
| 홈 (`16-home` H1) | 급한 일이 건수만 나옴(`BottomCards.tsx` 76 ~ 104) | 한 건에 한 줄(공구명 · 기한), 취소 요청 응답과 현금영수증 확인을 더함. 서버 값이 필요함 | AK-28 |
| 상품 목록 (`04-product-management` A1) | 상품명 아래 카테고리가 비어 있음(`columns.tsx` 58) | 고칠 것 없음. 서버가 `categoryId`를 주면 바로 나옴 | AK-29 |
| 빈 화면 (04 · 07 ~ 13) | 다른 메뉴로 보내는 버튼과 아이콘 | 제목 한 줄과 설명 한 줄만. 화면마다 쓸 글과 파일은 요청서의 「AK-30에서 바꿀 글」 표 | AK-30 |
| 남은 옛 글 | 합니다체 · 옛 규칙 · 없는 기능 | 요청서의 「AK-31에서 바꿀 글」 표 | AK-31 |

## 6. 쇼룸 스튜디오 — 바뀐 화면

### 6-1. 12.20 뒤에 바뀐 것

| 화면 (파일 · 판) | 바뀐 것 | 요청서 |
|---|---|---|
| 로그인 · 신청 (`01-login` rev.8) | 반려 창은 [닫기] [새로 신청하기], 14일 문구 삭제(C) · 「기타」로 반려됐을 때는 운영팀이 적은 사유가 나옴(C-b) · 심사 중 창은 [확인] 하나(B) · **Apple 버튼의 로고 그림을 시안 것으로 바꿈**(`SocialButton.tsx` 39 ~ 46의 `AppleIcon`. 지금 그림은 아래가 잘림), 마우스와 키보드에 #333 · 「운영자」 → 「운영팀」(`SignupPage.tsx` 481) | AF-24 · AF-25 · AF-28 · AK-10 |
| 제안 초대 (`01m-invite-mobile`) | 「최근에 반려됨」 상태를 없애고, 링크가 살아 있으면 신청서로 · Apple 버튼은 로그인과 같은 부품이라 함께 바뀜 | AF-25 · AF-28 |
| 온보딩 (`02-onboarding` rev.9) | 서류 5MB · 과세유형 안내에 「다르면 맞는 유형으로 바꾼 뒤 알려 드려요」(`common/constants/taxType.ts` 37) | AF-46 · Y-13 |
| 홈 (`03-home` rev.9) · 토스트 (`14`) · 프로필 메뉴 (`16`) | 할 일 「제안 답하기」 · 기한은 게시물 등록 마감일 23:59 · 「운영자」 → 「운영팀」(`TodoList.tsx` 201) | AK-7 · AK-10 |
| 계약 관리 (`06-contracts` rev.15) | 만료 이력은 「서명 기한이 지나 만료 · 시스템」(S8) | AK-16 |
| 공구 관리 (`07-groupbuys` rev.11) | 직권 중단 통지: 배지는 소명 기한까지 남은 날(D-N), 보조 글 「MM.DD (요일) 23:59까지 소명할 수 있어요」(B13) · 노출 중지된 게시물을 고치면 운영팀이 확인한 뒤 풀거나 유지(B5a) · 빈 화면 글(A2) | AK-17 · AG-7 · AK-30 |
| 게시물 (`08-posts` rev.5) | 조치 사유와 운영정책 조항 이름은 서버가 내려 주는 값을 그대로 보여 줌(S8 · S10 · S11). 예시 글만 바뀜 | — |
| 기본정보 (`12-account` rev.7) · 사용 가이드 (`15-tutorial` rev.9) | 서류 5MB · 탈퇴 안내 「영업일 3일」(사용 가이드 글은 `guideContent.ts` 699) · 사진 26장과 뒤 화면 1장을 다시 찍음. `guide/` 폴더를 통째로 | Y-13 · AK-10 |

### 6-2. 12.20 시안에 있었지만 문서에 적지 않은 것

| 화면 | 지금 코드 | 바꿀 것 | 요청서 |
|---|---|---|---|
| 빈 화면 (06 ~ 11) | 계약 · 공구 · 성과 · 정산에 다른 메뉴로 보내는 버튼, 게시물에 아이콘, 쇼룸 현황에 「게시물 작성 ›」 | 제목 한 줄과 설명 한 줄만. 게시물만 [게시물 작성] 버튼을 둠. 글과 파일은 요청서의 「AK-30에서 바꿀 글」 표 | AK-30 |
| 남은 옛 글 | 「구매자」(`PerformanceCards.tsx` 1046) · 「크리에이터」(`SignupPage.tsx` 53) | 「구매 소비자 중 팔로워」 · 「이미 인플루언서로 가입한 계정이에요」 | AK-31 |

## 7. 소비자 앱

| 화면 | 바뀐 것 | 요청서 |
|---|---|---|
| 회원가입 · 약관 동의 | 선택 칸이 2개: 「광고성 정보 수신 동의」 · 「마케팅 목적의 개인정보 수집 및 이용 동의」. [전체 동의]는 두 칸을 함께 켬. 지금은 앞의 하나만 있음(`TermsAgreementList.tsx` 37) | AF-53 |
| 웹앱의 브라우저 탭 | 아이콘은 `7_탭_아이콘/소비자_웹앱/icon-512.png`를 `assets/favicon.png`로(`app.config.ts` 138), 탭 이름은 「쇼룸즈 \| 좋아하는 인플루언서의 공구」. 휴대폰 앱 이름 「쇼룸즈」는 그대로 두고 web 항목에만 이름을 더함 | AK-32 |

## 8. 지운 것

- 어드민: 상품 상세 화면 · 다시 진열 확인 창 · 서류 미리보기 창 2개 · 과세유형 반려 창 · 브랜드 상세의 「최근 문의」 카드 · 메모 수정과 삭제 창 · 소비자 상세의 배송지 카드와 내외국인 · 통신사 칸 · 소비자 목록의 가입 수단 필터 · 인플루언서 상세의 CI · DI 줄 · 상세 화면의 「이전 · 다음」 버튼 · 정지 창의 「소명 검토 · 접수 후 N영업일」
- 파트너센터: 반품 사유 「사이즈가 맞지 않음」 · 검수 반려의 「법적 근거」 선택 칸 · 쿠팡택배 · 하위 메뉴 「택배 연동」 · 계약 목록의 「생성일」 칸 · 계약 작성의 아래 고정 버튼 줄 · 이슈 스레드의 큰 고정 카드와 요청 카드 · 빈 화면에서 다른 메뉴로 보내는 버튼
- 쇼룸 스튜디오: 14일 재신청 안내와 날짜 · 제안 초대의 「최근에 반려됨」 · 빈 화면에서 다른 메뉴로 보내는 버튼

## 9. 지금 시작하지 않는 것

아래 어드민 화면은 새로 그리고 있어서 지금 만들면 다시 만들게 됩니다. 화면이 끝나면 다음 묶음으로 드립니다.

- 계약 관리(01) · 공구 관리(17) · 주문 조회 · 반품·교환 · 환불 · 예외(06a ~ 06d) · 정산(07a · 07b) · 1:1 문의(06) · 상품 문의(07) · FAQ(08) · 공지(09) · 약관·정책(10) · 게시물(11) · 운영팀 채널(20a) · 이슈 스레드(20b) · 운영 지표(21)
- 파트너센터와 쇼룸 스튜디오 화면에 먼저 들어가 있는 문구: 약관 개정 · 개정 취소 알림, 「운영팀이 환불했어요」, 받아들여진 이의 표시(파트너센터 11). 서버가 다음 묶음에서 보내므로 지금 화면 그대로 두면 됩니다
