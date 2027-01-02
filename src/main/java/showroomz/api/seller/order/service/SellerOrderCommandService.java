package showroomz.api.seller.order.service;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import showroomz.api.seller.order.dto.BatchActionResponse;
import showroomz.api.seller.order.dto.CancelRequestRejectRequest;
import showroomz.api.seller.order.dto.PrepareStartRequest;
import showroomz.api.seller.order.dto.PurchaseOrderRequest;
import showroomz.api.seller.order.dto.PurchaseOrderTemplateDto;
import showroomz.api.seller.order.dto.SellerDirectCancelRequest;
import showroomz.api.seller.order.dto.SellerOrderDetailResponse;
import showroomz.api.seller.order.dto.ShipmentParseResponse;
import showroomz.api.seller.order.dto.ShipmentRegisterRequest;
import showroomz.api.seller.order.dto.ShipmentUpdateRequest;
import showroomz.api.seller.order.service.SellerOrderAccessGuard.SellerScope;
import showroomz.domain.order.service.OrderCancelRequestService;
import showroomz.domain.order.entity.MarketPurchaseOrderTemplate;
import showroomz.domain.order.entity.OrderCancelRequest;
import showroomz.domain.order.entity.OrderDeliveryGroup;
import showroomz.domain.order.entity.OrderProduct;
import showroomz.domain.order.entity.PurchaseOrderDownloadLog;
import showroomz.domain.order.repository.MarketPurchaseOrderTemplateRepository;
import showroomz.domain.order.repository.OrderCancelRequestRepository;
import showroomz.domain.order.repository.OrderDeliveryGroupRepository;
import showroomz.domain.order.repository.OrderProductRepository;
import showroomz.domain.order.repository.PurchaseOrderDownloadLogRepository;
import showroomz.domain.order.repository.SellerOrderRow;
import showroomz.domain.order.repository.SellerOrderSearchCondition;
import showroomz.domain.order.service.OrderClaimService;
import showroomz.domain.order.service.OrderFulfillmentService;
import showroomz.domain.order.type.CancelRequestStatus;
import showroomz.domain.order.type.DeliveryCarrier;
import showroomz.domain.order.type.FulfillmentActorType;
import showroomz.domain.order.type.FulfillmentEventType;
import showroomz.domain.order.type.FulfillmentStatus;
import showroomz.domain.order.type.OrderCancelType;
import showroomz.domain.order.type.OrderProductStatus;
import showroomz.domain.order.type.OrderTab;
import showroomz.domain.order.type.PurchaseOrderColumn;
import showroomz.domain.order.type.RefundTaskSource;
import showroomz.global.config.properties.OrderProperties;
import showroomz.global.delivery.tracker.DeliveryTrackerPort;
import showroomz.global.delivery.tracker.DeliveryTrackerPort.ValidationResult;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;
import showroomz.global.utils.KstDates;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 파트너센터 주문 실행(34 설계서 3절) — 준비 시작 · 발주서 · 송장 · 취소 3경로의 브랜드 쪽.
 *
 * <p>다건 액션은 행 단위 부분 성공이다 — 조건부 UPDATE 0행으로 떨어진 행만 사유와 함께 제외하고 나머지는 진행한다.
 * 돈의 시점·방향을 바꾸는 전이(배송완료·구매확정·환불 집행)는 여기에 없다(설계서 0-3).
 */
@Service
@RequiredArgsConstructor
public class SellerOrderCommandService {

    private static final Pattern SUB_ORDER_PATTERN = Pattern.compile(".+-\\d{2}$");
    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private final SellerOrderAccessGuard accessGuard;
    private final showroomz.domain.order.service.OrderShipmentService shipmentService;
    private final showroomz.domain.order.repository.OrderShipmentRepository shipmentRepository;
    private final SellerOrderQueryService queryService;
    private final OrderDeliveryGroupRepository deliveryGroupRepository;
    private final OrderProductRepository orderProductRepository;
    private final OrderCancelRequestRepository cancelRequestRepository;
    private final OrderCancelRequestService cancelRequestService;
    private final MarketPurchaseOrderTemplateRepository templateRepository;
    private final PurchaseOrderDownloadLogRepository downloadLogRepository;
    private final OrderFulfillmentService fulfillmentService;
    private final PurchaseOrderExcelWriter excelWriter;
    private final ShipmentExcelParser excelParser;
    private final DeliveryTrackerPort tracker;
    private final OrderProperties orderProperties;
    private final showroomz.domain.order.service.OrderStallChoiceService stallChoiceService;

    // ------------------------------------------------------------------ 준비 시작(3-1)

    @Transactional
    public BatchActionResponse prepareStart(String sellerEmail, PrepareStartRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        LocalDateTime now = LocalDateTime.now();
        List<BatchActionResponse.Skipped> skipped = new ArrayList<>();
        int succeeded = 0;
        LinkedHashSet<Long> ids = new LinkedHashSet<>(request.deliveryGroupIds());
        // 준비 시작 사유를 구분해 남긴다 — 개별 / 일괄 / 발주서 다운로드(어드민 06a 이력 · 1009 기획 수정본).
        String reason = ids.size() > 1 ? "일괄 준비 시작" : "개별 준비 시작";
        for (Long id : ids) {
            if (deliveryGroupRepository.startPreparation(id, scope.market().getId(), scope.sellerId(), now) == 1) {
                fulfillmentService.appendHistory(id, FulfillmentEventType.PREPARE_STARTED, FulfillmentActorType.SELLER,
                        scope.sellerId(), reason, now);
                succeeded++;
            } else {
                skipped.add(skipReason(id, scope));
            }
        }
        return new BatchActionResponse(succeeded, skipped);
    }

    // ------------------------------------------------------------------ 발주서(3-1)

    public record PurchaseOrderFile(byte[] content, String filename, int deliveryGroupCount, int preparedCount) {
    }

    @Transactional
    public PurchaseOrderFile downloadPurchaseOrder(String sellerEmail, PurchaseOrderRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        LocalDateTime now = LocalDateTime.now();
        List<PurchaseOrderColumn> columns = new ArrayList<>(new LinkedHashSet<>(request.columns()));
        if (columns.isEmpty()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_COLUMNS_REQUIRED);
        }
        if (request.downloadOnlyRequested()) {
            // 「다운로드만」은 없어졌다(34 설계서 3-1). 조용히 무시하면 그 옵션을 고른 브랜드의 주문이 준비 시작되고
            // 소비자 취소권이 닫힌다 — 되돌릴 수 없으므로 거절한다.
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE,
                    "발주서를 다운로드하면 준비 시작으로 처리됩니다. 다운로드만 하는 옵션은 지원하지 않습니다.");
        }

        List<SellerOrderRow> rows = collectTargets(scope, request, now);
        if (rows.size() > orderProperties.getPurchaseOrderMaxGroups()) {
            // 조용히 잘라 내려보내면 브랜드는 전부 받은 줄 안다 — 나눠 받게 한다.
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_TOO_MANY);
        }
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_EMPTY);
        }
        // 검토 중 취소 요청이 걸린 하위주문은 작업 큐 밖이다 — 발주서에도 싣지 않는다.
        Set<Long> pendingIds = cancelRequestRepository.findPendingByDeliveryGroupIds(
                        rows.stream().map(row -> row.group().getId()).toList()).stream()
                .map(r -> r.getDeliveryGroup().getId())
                .collect(Collectors.toSet());
        rows = rows.stream().filter(row -> !pendingIds.contains(row.group().getId())).toList();
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_EMPTY);
        }

        // 발주서 = 준비 시작(34 설계서 3-1) — 발주서를 뽑는 것은 보내겠다는 결정이다(§34-4). 신규 행을 하위주문 id
        // 오름차순으로 전이한다 — 소비자 배송지 변경(하위주문 → 주문 순서로 잠근다)과 잠금 순서가 같아 교착이 없다.
        int prepared = 0;
        List<SellerOrderRow> newRows = rows.stream()
                .filter(row -> row.group().getFulfillmentStatus() == FulfillmentStatus.NEW)
                .sorted(Comparator.comparing(row -> row.group().getId()))
                .toList();
        for (SellerOrderRow row : newRows) {
            if (deliveryGroupRepository.startPreparation(row.group().getId(), scope.market().getId(),
                    scope.sellerId(), now) == 1) {
                fulfillmentService.appendHistory(row.group().getId(), FulfillmentEventType.PREPARE_STARTED,
                        FulfillmentActorType.SELLER, scope.sellerId(), "발주서 다운로드", now);
                prepared++;
            }
        }

        // 전이 뒤에 하위주문·주문을 잠금 읽기로 다시 읽는다 — 앞에서 읽은 엔티티는 전이 UPDATE 가 영속성 컨텍스트를
        // 비워 분리됐고, 일반 SELECT 는 그사이 커밋된 배송지 변경을 보지 못한다(REPEATABLE READ 스냅숏).
        // 상품준비중이 아닌 행(결제 취소 선점 · 그사이 도착한 취소 요청 · 상태 변경으로 전이 0행)은 파일에서도 뺀다 —
        // 발주서에 실린 주문은 배송지가 더는 바뀌지 않아야 한다.
        Map<Long, OrderDeliveryGroup> preparing = deliveryGroupRepository.findAllWithOrderForShare(
                        rows.stream().map(row -> row.group().getId()).toList()).stream()
                .filter(group -> group.getFulfillmentStatus() == FulfillmentStatus.PREPARING)
                .collect(Collectors.toMap(OrderDeliveryGroup::getId, group -> group));
        rows = rows.stream().filter(row -> preparing.containsKey(row.group().getId())).toList();
        if (rows.isEmpty()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_EMPTY);
        }

        Map<Long, List<OrderProduct>> itemsByGroup = orderProductRepository.findByDeliveryGroupIds(
                        rows.stream().map(row -> row.group().getId()).toList()).stream()
                .collect(Collectors.groupingBy(item -> item.getDeliveryGroup().getId()));

        List<PurchaseOrderExcelWriter.Line> lines = new ArrayList<>();
        for (SellerOrderRow row : rows) {
            OrderDeliveryGroup group = preparing.get(row.group().getId());
            var order = group.getOrder();
            String address = (order.getAddress() == null ? "" : order.getAddress())
                    + (order.getDetailAddress() == null ? "" : " " + order.getDetailAddress());
            // 취소 항목은 발송하지 않는다 — 행에서도 상품정보 칸에서도 뺀다
            List<OrderProduct> allItems = itemsByGroup.getOrDefault(group.getId(), List.of()).stream()
                    .sorted(java.util.Comparator.comparing(OrderProduct::getId)).toList();
            List<OrderProduct> shipping = allItems.stream()
                    .filter(item -> item.getStatus() != OrderProductStatus.CANCELLED)
                    .toList();
            String productSummary = PurchaseOrderExcelWriter.productSummary(shipping.stream()
                    .map(item -> new PurchaseOrderExcelWriter.SummaryItem(
                            item.getProductName(), item.getOptionName(), item.getQuantity()))
                    .toList());
            for (OrderProduct item : shipping) {
                lines.add(new PurchaseOrderExcelWriter.Line(
                        row.orderNumber(), group.getSubOrderNumber(), order.getRecipientName(),
                        order.getRecipientPhone(), order.getZipCode(), address.trim(),
                        order.getAddress(), order.getDetailAddress(),
                        item.getProductName(), item.getOptionName(), item.getQuantity(), productSummary,
                        order.getDeliveryMemo(), row.groupBuyTitle(), row.paidAt(),
                        item.getPrice() * item.getQuantity(),
                        showroomz.domain.order.service.OrderShipmentService.productOrderNumber(group.getSubOrderNumber(),
                                allItems.indexOf(item) + 1)));
            }
        }

        if (Boolean.TRUE.equals(request.saveAsDefault())) {
            upsertTemplate(scope, columns);
        }
        String columnCsv = columns.stream().map(Enum::name).collect(Collectors.joining(","));
        // 반출 기록은 다운로드와 같은 트랜잭션 — 개인정보가 나가는데 기록이 빠지면 안 된다(§34-11).
        downloadLogRepository.save(PurchaseOrderDownloadLog.builder()
                .marketId(scope.market().getId())
                .sellerId(scope.sellerId())
                .deliveryGroupCount(rows.size())
                .columns(columnCsv)
                .prepareStarted(true)
                .downloadedAt(now)
                .build());

        byte[] content = excelWriter.write(columns, lines);
        return new PurchaseOrderFile(content, "발주서_" + FILE_STAMP.format(KstDates.toKst(now)) + ".xlsx", rows.size(), prepared);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderTemplateDto.Response getTemplate(String sellerEmail) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        List<PurchaseOrderColumn> columns = templateRepository.findByMarket_IdAndTemplateType(
                        scope.market().getId(), MarketPurchaseOrderTemplate.TYPE_PURCHASE_ORDER)
                .map(MarketPurchaseOrderTemplate::columnList)
                .orElseGet(() -> Arrays.stream(PurchaseOrderColumn.values())
                        .filter(PurchaseOrderColumn::isBasic).toList());
        List<PurchaseOrderTemplateDto.Response.Available> available = Arrays.stream(PurchaseOrderColumn.values())
                .map(code -> new PurchaseOrderTemplateDto.Response.Available(code, code.getHeader(), code.isBasic()))
                .toList();
        return new PurchaseOrderTemplateDto.Response(columns, available);
    }

    @Transactional
    public PurchaseOrderTemplateDto.Response updateTemplate(String sellerEmail,
                                                            PurchaseOrderTemplateDto.UpdateRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        List<PurchaseOrderColumn> columns = new ArrayList<>(new LinkedHashSet<>(request.columns()));
        if (columns.isEmpty()) {
            throw new BusinessException(ErrorCode.PURCHASE_ORDER_COLUMNS_REQUIRED);
        }
        upsertTemplate(scope, columns);
        return getTemplate(sellerEmail);
    }

    // ------------------------------------------------------------------ 송장 등록(3-2)

    @Transactional
    public BatchActionResponse registerShipments(String sellerEmail, ShipmentRegisterRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        LocalDateTime now = LocalDateTime.now();
        List<BatchActionResponse.Skipped> skipped = new ArrayList<>();
        Map<String, Long> seenInvoices = new HashMap<>();
        int succeeded = 0;

        for (ShipmentRegisterRequest.Row row : request.rows()) {
            String trackingNumber = normalize(row.trackingNumber());
            if (trackingNumber.isEmpty()) {
                continue; // 빈 값은 조용히 확정 대상에서만 제외한다(§34-5 전역 규칙)
            }
            String invoiceKey = row.carrier().name() + ":" + trackingNumber;
            Long first = seenInvoices.putIfAbsent(invoiceKey, row.deliveryGroupId());
            if (first != null && !first.equals(row.deliveryGroupId())) {
                skipped.add(new BatchActionResponse.Skipped(row.deliveryGroupId(), "INVOICE_DUPLICATE",
                        "같은 요청 안에서 중복된 송장번호입니다.").withItemNos(row.itemNos()));
                continue;
            }
            // ③ 전역 중복 — 겹치는 주문을 지목한다(지목하지 않으면 어느 쪽을 고칠지 모른다 · §34-5).
            OrderDeliveryGroup duplicate = findDuplicate(row.carrier(), trackingNumber, row.deliveryGroupId());
            if (duplicate != null) {
                skipped.add(new BatchActionResponse.Skipped(row.deliveryGroupId(), "INVOICE_DUPLICATE",
                        duplicateMessage(duplicate, scope)).withItemNos(row.itemNos()));
                continue;
            }
            // 추적 연동 업체만 — 출고 · 회수 · 재발송이 같은 목록을 쓴다(거래 관리 결정 5).
            if (!row.carrier().isSelectable()) {
                skipped.add(new BatchActionResponse.Skipped(row.deliveryGroupId(), "CARRIER_INVALID",
                        "추적 연동 택배사만 선택할 수 있습니다.").withItemNos(row.itemNos()));
                continue;
            }
            // ③ 형식 — 연동 업체가 최신 규칙으로 판정한다. 자릿수인지 체크디지트인지 구분하지 않는다(§34-5).
            ValidationResult validation = tracker.validateInvoice(row.carrier(), trackingNumber);
            if (validation == ValidationResult.INVALID) {
                skipped.add(new BatchActionResponse.Skipped(row.deliveryGroupId(), "INVOICE_FORMAT_INVALID",
                        "송장번호 형식이 올바르지 않아요. 다시 확인해 주세요.").withItemNos(row.itemNos()));
                continue;
            }
            // 상품마다 다른 송장(AH-15) — 항목 번호를 비우면 보내지 않은 항목 전부. 남은 항목이 없을 때만 배송중이 된다.
            var registration = shipmentService.register(row.deliveryGroupId(), scope.market().getId(), row.itemNos(),
                    row.carrier(), trackingNumber, now,
                    () -> deliveryGroupRepository.registerInvoice(row.deliveryGroupId(), scope.market().getId(),
                            row.carrier(), trackingNumber, now));
            if (registration.succeeded()) {
                String detail = row.carrier().getLabel() + " " + trackingNumber
                        + (registration.outcome() == showroomz.domain.order.service.OrderShipmentService.Outcome.PARTIAL
                        || (row.itemNos() != null && !row.itemNos().isEmpty())
                        ? " · 상품 " + registration.itemNos() : "")
                        + (validation == ValidationResult.UNAVAILABLE ? " · 형식 검증 생략(연동 전)" : "");
                fulfillmentService.appendShipmentHistory(row.deliveryGroupId(), registration.shipmentId(),
                        FulfillmentEventType.INVOICE_REGISTERED,
                        FulfillmentActorType.SELLER, scope.sellerId(), detail, now);
                succeeded++;
            } else if ("STATE_CHANGED".equals(registration.code())) {
                skipped.add(skipReason(row.deliveryGroupId(), scope).withItemNos(row.itemNos()));
            } else {
                skipped.add(new BatchActionResponse.Skipped(row.deliveryGroupId(), registration.code(),
                        registration.message()).withItemNos(row.itemNos()));
            }
        }
        return new BatchActionResponse(succeeded, skipped);
    }

    /**
     * 업로드 파싱·분류(E3) — <b>상태를 바꾸지 않는다.</b> 확정은 수기 입력과 같은 {@code registerShipments}다.
     *
     * <p>상품마다 다른 송장(68 계획 · AH-15 요청서 10번 · AH-16) — 주문번호 칸에 상품주문번호(하위주문번호-N)를 받는다. 주문번호(하위주문번호)만
     * 있으면 보내지 않은 항목 전부다. 발주서가 항목마다 한 줄이라 택배사 파일에도 같은 주문이 여러 줄로 오므로 ① 같은 주문 · 같은 송장번호가
     * 여러 줄이면 하나로 합치고 ② 같은 주문번호에 송장번호가 여러 개면 그 줄을 모두 빼며 ③ 상품주문번호로 적은 줄은 항목마다 받는다.
     */
    @Transactional(readOnly = true)
    public ShipmentParseResponse parseShipments(String sellerEmail, MultipartFile file) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        ShipmentExcelParser.Parsed parsed;
        try {
            parsed = excelParser.parseFile(file.getInputStream(), orderProperties.getShipmentUploadMaxRows());
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.SHIPMENT_FILE_INVALID);
        }
        List<ShipmentExcelParser.RawRow> rawRows = parsed.rows();
        List<ItemTarget> targets = rawRows.stream().map(raw -> ItemTarget.of(raw.orderNumber())).toList();
        List<ShipmentExcelParser.RawRow> lookups = new ArrayList<>();
        for (int k = 0; k < rawRows.size(); k++) {
            ShipmentExcelParser.RawRow raw = rawRows.get(k);
            lookups.add(new ShipmentExcelParser.RawRow(raw.rowNumber(), targets.get(k).orderKey(), raw.carrierText(),
                    raw.trackingNumber()));
        }

        Map<String, List<OrderDeliveryGroup>> byOrderNumber = groupByOrderNumber(scope, lookups);
        Map<String, OrderDeliveryGroup> bySubOrderNumber = groupBySubOrderNumber(scope, lookups);
        Map<String, OrderDeliveryGroup> activeInvoices = activeInvoiceOwners(lookups);
        Set<Long> pendingCancelIds = pendingCancelIds(byOrderNumber, bySubOrderNumber);
        Set<Long> groupIds = new HashSet<>();
        byOrderNumber.values().forEach(list -> list.forEach(g -> groupIds.add(g.getId())));
        bySubOrderNumber.values().forEach(g -> groupIds.add(g.getId()));
        Map<Long, List<OrderProduct>> itemsByGroup = groupIds.isEmpty() ? Map.of()
                : orderProductRepository.findByDeliveryGroupIds(groupIds).stream()
                .collect(Collectors.groupingBy(item -> item.getDeliveryGroup().getId()));

        // 주문번호로 적은 줄의 송장번호 — 한 주문에 둘 이상이면 그 줄을 모두 뺀다(②).
        Map<Long, Set<String>> wholeOrderInvoices = new HashMap<>();
        for (int k = 0; k < lookups.size(); k++) {
            if (targets.get(k).itemNo() != null) {
                continue;
            }
            OrderDeliveryGroup group = resolveGroup(lookups.get(k), byOrderNumber, bySubOrderNumber);
            String tn = normalize(lookups.get(k).trackingNumber());
            if (group != null && !tn.isEmpty()) {
                wholeOrderInvoices.computeIfAbsent(group.getId(), x -> new HashSet<>()).add(tn);
            }
        }

        UploadState state = new UploadState();
        List<ShipmentParseResponse.Row> rows = new ArrayList<>();
        int valid = 0;
        int merged = 0;
        for (int k = 0; k < lookups.size(); k++) {
            ShipmentParseResponse.Row parsedRow = classify(scope, rawRows.get(k), lookups.get(k), targets.get(k),
                    byOrderNumber, bySubOrderNumber, activeInvoices, pendingCancelIds, itemsByGroup, wholeOrderInvoices,
                    state);
            if (parsedRow == null) {
                merged++; // ① 같은 주문 · 같은 송장 — 하나로 합쳤다
                continue;
            }
            if (parsedRow.valid()) {
                valid++;
            }
            rows.add(parsedRow);
        }
        return new ShipmentParseResponse(rows.size(), valid, rows, parsed.blankSkipped(), merged);
    }

    /** 주문번호 칸의 값 — 상품주문번호(하위주문번호-N)면 항목 번호를 떼어 낸다. */
    record ItemTarget(String orderKey, Integer itemNo) {
        static ItemTarget of(String text) {
            if (text == null) {
                return new ItemTarget("", null);
            }
            String[] parts = text.split("-");
            // 주문번호 YYYYMMDD-NNNNNN(2) · 하위주문번호 +-NN(3) · 상품주문번호 +-N(4)
            if (parts.length >= 4 && parts[parts.length - 1].matches("\\d{1,3}")) {
                int cut = text.lastIndexOf('-');
                return new ItemTarget(text.substring(0, cut), Integer.parseInt(parts[parts.length - 1]));
            }
            return new ItemTarget(text, null);
        }
    }

    /** 한 파일 안에서 본 것 — 송장 → 하위주문, 항목, 주문번호 줄. */
    private static final class UploadState {
        final Map<String, Long> invoiceOwners = new HashMap<>();
        final Set<String> seenItems = new HashSet<>();
        final Set<Long> wholeOrderSeen = new HashSet<>();
    }

    private OrderDeliveryGroup resolveGroup(ShipmentExcelParser.RawRow lookup,
                                            Map<String, List<OrderDeliveryGroup>> byOrderNumber,
                                            Map<String, OrderDeliveryGroup> bySubOrderNumber) {
        if (SUB_ORDER_PATTERN.matcher(lookup.orderNumber()).matches()) {
            return bySubOrderNumber.get(lookup.orderNumber());
        }
        List<OrderDeliveryGroup> candidates = byOrderNumber.getOrDefault(lookup.orderNumber(), List.of());
        return candidates.size() == 1 ? candidates.get(0) : null;
    }

    /** 양식 최대 행(AH-16). */
    static final int SHIPMENT_TEMPLATE_MAX_ROWS = 1_000;

    /** 송장 입력 양식(AH-16 ①) — 보낼 상품이 적힌 7칸 엑셀. */
    @Transactional(readOnly = true)
    public byte[] shipmentTemplate(String sellerEmail) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        List<ShipmentExcelParser.TemplateRow> rows = templateRows(scope);
        List<String> carriers = Arrays.stream(DeliveryCarrier.values()).filter(DeliveryCarrier::isSelectable)
                .map(DeliveryCarrier::getLabel).toList();
        return excelParser.template(rows.subList(0, Math.min(rows.size(), SHIPMENT_TEMPLATE_MAX_ROWS)), carriers);
    }

    @Transactional(readOnly = true)
    public Map<String, Integer> shipmentTemplateCount(String sellerEmail) {
        int count = templateRows(accessGuard.resolve(sellerEmail)).size();
        return Map.of("itemCount", count, "includedCount", Math.min(count, SHIPMENT_TEMPLATE_MAX_ROWS));
    }

    /** 상품준비중 하위주문의 보내지 않은 항목 — 취소 요청 중 제외 · 발송 기한 빠른 순. */
    private List<ShipmentExcelParser.TemplateRow> templateRows(SellerScope scope) {
        List<OrderDeliveryGroup> groups = deliveryGroupRepository.findShippableForTemplate(scope.market().getId());
        if (groups.isEmpty()) {
            return List.of();
        }
        Map<Long, List<OrderProduct>> itemsByGroup = orderProductRepository.findByDeliveryGroupIds(
                        groups.stream().map(OrderDeliveryGroup::getId).toList()).stream()
                .collect(Collectors.groupingBy(item -> item.getDeliveryGroup().getId()));
        List<ShipmentExcelParser.TemplateRow> rows = new ArrayList<>();
        for (OrderDeliveryGroup group : groups) {
            List<OrderProduct> items = itemsByGroup.getOrDefault(group.getId(), List.of()).stream()
                    .sorted(java.util.Comparator.comparing(OrderProduct::getId)).toList();
            for (int k = 0; k < items.size(); k++) {
                OrderProduct item = items.get(k);
                if (item.isCancelled() || item.isShipped()) {
                    continue;
                }
                rows.add(new ShipmentExcelParser.TemplateRow(
                        showroomz.domain.order.service.OrderShipmentService.productOrderNumber(group.getSubOrderNumber(), k + 1),
                        group.getOrder().getRecipientName(), item.getProductName(), item.getOptionName(), item.getQuantity()));
            }
        }
        return rows;
    }

    /** 송장 수정(§34-6) — 배송중만 · 수정 이력 기록. {@code shipped_at}은 유지된다(발송기한 판정값). */
    @Transactional
    public SellerOrderDetailResponse updateShipment(String sellerEmail, Long deliveryGroupId,
                                                    ShipmentUpdateRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        OrderDeliveryGroup group = accessGuard.loadOwned(deliveryGroupId, scope);
        LocalDateTime now = LocalDateTime.now();
        String trackingNumber = normalize(request.trackingNumber());
        if (!request.carrier().isSelectable()) {
            throw new BusinessException(ErrorCode.INVOICE_FORMAT_INVALID, "추적 연동 택배사만 선택할 수 있습니다.");
        }
        if (trackingNumber.isEmpty()
                || tracker.validateInvoice(request.carrier(), trackingNumber) == ValidationResult.INVALID) {
            throw new BusinessException(ErrorCode.INVOICE_FORMAT_INVALID);
        }
        if (findDuplicate(request.carrier(), trackingNumber, deliveryGroupId) != null) {
            throw new BusinessException(ErrorCode.INVOICE_DUPLICATE);
        }
        String before = (group.getCarrier() == null ? "" : group.getCarrier().getLabel() + " ")
                + (group.getTrackingNumber() == null ? "" : group.getTrackingNumber());
        boolean stalled = group.getTrackingAlert() == showroomz.domain.order.type.TrackingAlert.STALLED;
        List<showroomz.domain.order.entity.OrderShipment> shipments = shipmentRepository.findByDeliveryGroupId(deliveryGroupId);
        var edited = shipments.size() <= 1 ? null : shipments.stream()
                .filter(s -> request.shipmentId() == null ? !s.isDelivered() : s.getId().equals(request.shipmentId()))
                .findFirst().orElse(null);
        var editedChoice = edited == null ? group.getStallChoice() : edited.getStallChoice();
        stalled = edited == null ? stalled
                : edited.getTrackingAlert() == showroomz.domain.order.type.TrackingAlert.STALLED;
        boolean whole = request.shipmentId() == null && (request.itemNos() == null || request.itemNos().isEmpty())
                && shipments.size() <= 1 && group.getFulfillmentStatus() == FulfillmentStatus.SHIPPING;
        String after = request.carrier().getLabel() + " " + trackingNumber;
        if (whole) {
            if (deliveryGroupRepository.updateInvoice(deliveryGroupId, scope.market().getId(), request.carrier(),
                    trackingNumber) != 1) {
                throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED);
            }
            shipments.forEach(s -> {
                s.changeInvoice(request.carrier(), trackingNumber);
                shipmentRepository.save(s);
            });
        } else {
            // 송장이 여러 장이거나 일부만 보낸 하위주문 — 그 송장(또는 고른 항목)만 고친다(AH-15 · 요청서 8번).
            // 상품준비중은 이미 보낸 송장이 있을 때만(일부 발송) — 하나도 안 보냈으면 고칠 송장이 없다.
            if ((group.getFulfillmentStatus() != FulfillmentStatus.SHIPPING
                    && group.getFulfillmentStatus() != FulfillmentStatus.PREPARING)
                    || (group.getFulfillmentStatus() == FulfillmentStatus.PREPARING && shipments.isEmpty())) {
                throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED);
            }
            try {
                var change = shipmentService.change(group, request.shipmentId(), request.itemNos(), request.carrier(),
                        trackingNumber, now);
                before = change.before();
                after = change.after();
            } catch (IllegalArgumentException e) {
                throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "ITEM_NOT_IN_SHIPMENT".equals(e.getMessage())
                        ? "이 송장에 없는 상품이에요." : "고칠 송장을 골라 주세요.");
            } catch (IllegalStateException e) {
                throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "이미 도착한 송장은 고칠 수 없어요.");
            }
        }
        fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.INVOICE_UPDATED,
                FulfillmentActorType.SELLER, scope.sellerId(), before.trim() + " → " + after, now);
        if (stalled) {
            // 추적 정지 건의 새 송장 — 소비자 재발송 선택의 처리다(1021 기-15). 선택은 이력으로 남긴다.
            fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.RESHIPPED_AFTER_STALL,
                    FulfillmentActorType.SELLER, scope.sellerId(), editedChoice == null ? "소비자 선택 전"
                            : "소비자 선택 · " + editedChoice.getLabel(), now);
        }
        return queryService.getOrder(sellerEmail, deliveryGroupId);
    }

    /**
     * 송장 지우기(68 계획 · AH-15 8번) — 집화 기록이 없는 송장에서 고른 상품만 상품준비중으로 되돌린다. 하위주문에 보낸 상품이 하나는
     * 남아야 한다(전부 잘못 보냈으면 송장을 고친다). 발송 기한은 원래대로다.
     */
    @Transactional
    public SellerOrderDetailResponse unshipItems(String sellerEmail, Long deliveryGroupId, Long shipmentId,
                                                 List<Integer> itemNos) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        accessGuard.loadOwned(deliveryGroupId, scope);
        OrderDeliveryGroup group = deliveryGroupRepository.findForUpdate(deliveryGroupId).orElseThrow();
        if (group.getFulfillmentStatus() != FulfillmentStatus.SHIPPING
                && group.getFulfillmentStatus() != FulfillmentStatus.PREPARING) {
            throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED);
        }
        String detail;
        try {
            detail = shipmentService.unship(group, shipmentId, itemNos);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT_VALUE, "ITEM_NOT_IN_SHIPMENT".equals(e.getMessage())
                    ? "이 송장에 없는 상품이에요." : "고칠 송장을 골라 주세요.");
        } catch (IllegalStateException e) {
            throw new BusinessException(ErrorCode.ORDER_STATE_CHANGED, "NO_ITEM_LEFT".equals(e.getMessage())
                    ? "보낸 상품이 하나는 남아야 해요. 송장번호를 고쳐 주세요." : "택배사가 이미 가져간 송장은 지울 수 없어요.");
        }
        fulfillmentService.appendHistory(deliveryGroupId, FulfillmentEventType.INVOICE_UPDATED,
                FulfillmentActorType.SELLER, scope.sellerId(), detail, LocalDateTime.now());
        return queryService.getOrder(sellerEmail, deliveryGroupId);
    }

    /**
     * 소비자 환불 선택 처리(1021 기-15 · 10c C7b) — 추적 정지 건에서 소비자가 환불을 골랐다. 분실 판정과 같은 효과(하위주문 취소 · 항목 +
     * 배송비 PG 환불)이고 운영자 분실 판정의 「추적 정지 N일」 조건은 면제된다.
     */
    @Transactional
    public SellerOrderDetailResponse refundStallChoice(String sellerEmail, Long deliveryGroupId, Long shipmentId) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        OrderDeliveryGroup group = accessGuard.loadOwned(deliveryGroupId, scope);
        stallChoiceService.refundByChoice(group.getId(), shipmentId, scope.market().getId(), FulfillmentActorType.SELLER,
                scope.sellerId(), LocalDateTime.now());
        return queryService.getOrder(sellerEmail, deliveryGroupId);
    }

    // ------------------------------------------------------------------ 취소(3-5)

    /** 직권 취소(E5) — NEW·PREPARING 허용(설계서 0-7). 걸린 취소 요청은 선처리 요구다. */
    @Transactional
    public BatchActionResponse directCancel(String sellerEmail, SellerDirectCancelRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        LocalDateTime now = LocalDateTime.now();
        List<Long> ids = new ArrayList<>(new LinkedHashSet<>(request.deliveryGroupIds()));
        Map<Long, OrderDeliveryGroup> owned = deliveryGroupRepository.findAllOwned(ids, scope.market().getId())
                .stream()
                .filter(group -> group.getOrder().getPaidAt() != null) // 결제 전은 셀러 화면 밖 — 없는 주문과 같다
                .collect(Collectors.toMap(OrderDeliveryGroup::getId, Function.identity()));
        Map<Long, List<OrderProduct>> itemsByGroup = owned.isEmpty() ? Map.of()
                : orderProductRepository.findByDeliveryGroupIds(owned.keySet()).stream()
                        .collect(Collectors.groupingBy(item -> item.getDeliveryGroup().getId()));

        List<BatchActionResponse.Skipped> skipped = new ArrayList<>();
        int succeeded = 0;
        for (Long id : ids) {
            OrderDeliveryGroup group = owned.get(id);
            if (group == null) {
                skipped.add(new BatchActionResponse.Skipped(id, ErrorCode.ORDER_GROUP_NOT_FOUND.getCode(),
                        "존재하지 않는 주문입니다."));
                continue;
            }
            // 이미 보낸 상품이 있으면 남은 상품만 취소한다(68 계획 · AH-15 6번).
            var partial = fulfillmentService.cancelUnshipped(id, scope.market().getId(), FulfillmentActorType.SELLER,
                    request.reasonCode(), request.consumerMessage(), now);
            if (partial != null) {
                if (partial.cancelledCount() == 0) {
                    skipped.add(skipReason(id, scope));
                    continue;
                }
                fulfillmentService.appendHistory(id, FulfillmentEventType.CANCELLED_BY_SELLER, FulfillmentActorType.SELLER,
                        scope.sellerId(), "남은 상품 " + partial.cancelledCount() + "건 · " + request.reasonCode().getLabel() + " · "
                                + request.consumerMessage(), now);
                succeeded++;
                continue;
            }
            if (deliveryGroupRepository.cancelDirect(id, scope.market().getId(), request.reasonCode(),
                    request.consumerMessage(), now) != 1) {
                skipped.add(skipReason(id, scope));
                continue;
            }
            List<OrderProduct> paidItems = itemsByGroup.getOrDefault(id, List.of()).stream()
                    .filter(item -> item.getStatus() == OrderProductStatus.PAID)
                    .toList();
            List<OrderProduct> cancelled = fulfillmentService.cancelItemsWithRestock(paidItems,
                    OrderCancelType.SELLER_DIRECT, now);
            int refundAmount = cancelled.stream().mapToInt(item -> item.getPrice() * item.getQuantity()).sum()
                    + fulfillmentService.lastRefundShippingFee(group); // 전체 취소 — 전액 환불(배송비 포함 · §34-8)
            fulfillmentService.enqueueRefund(group, RefundTaskSource.SELLER_DIRECT_CANCEL, null, refundAmount);
            fulfillmentService.appendHistory(id, FulfillmentEventType.CANCELLED_BY_SELLER, FulfillmentActorType.SELLER,
                    scope.sellerId(), request.reasonCode().getLabel() + " · " + request.consumerMessage(), now);
            succeeded++;
        }
        return new BatchActionResponse(succeeded, skipped);
    }

    /**
     * 승인(E6) — 요청 항목만 취소 · 남은 항목 발송 · 환불은 PG 즉시 자동 · 단건만(일괄 없음 · §34-8). 응답 기한(2영업일)이 지나면
     * 운영자가 브랜드 확인 후 같은 경로로 승인한다({@code OrderCancelRequestService#approveByOperator}) — 자동 승인은 없다.
     */
    @Transactional
    public SellerOrderDetailResponse approveCancelRequest(String sellerEmail, Long cancelRequestId) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        loadOwnedRequest(cancelRequestId, scope);
        Long groupId = cancelRequestService.approve(cancelRequestId, scope.sellerId(), LocalDateTime.now());
        return queryService.getOrder(sellerEmail, groupId);
    }

    /** 거부(E7) — 사유(드롭다운) 필수 · 소비자에게 그대로 전달 · 전 항목 배송 진행. 그룹 상태는 바뀐 적이 없어 복귀가 자동이다. */
    @Transactional
    public SellerOrderDetailResponse rejectCancelRequest(String sellerEmail, Long cancelRequestId,
                                                         CancelRequestRejectRequest request) {
        SellerScope scope = accessGuard.resolve(sellerEmail);
        loadOwnedRequest(cancelRequestId, scope);
        Long groupId = cancelRequestService.reject(cancelRequestId, scope.sellerId(), request.resolvedReasonCode(),
                request.resolvedDetail(), LocalDateTime.now());
        return queryService.getOrder(sellerEmail, groupId);
    }

    // ------------------------------------------------------------------ 내부

    /**
     * 0행의 사유를 가른다 — 취소 요청이 걸렸는지, 그 사이 상태가 변했는지. 요청 여부는 <b>내 마켓의</b> 하위주문일 때만
     * 드러낸다 — 남의 하위주문이면 없는 주문과 같은 「상태 변경」으로 답한다(4-4 존재 비노출).
     */
    private BatchActionResponse.Skipped skipReason(Long deliveryGroupId, SellerScope scope) {
        if (cancelRequestRepository.existsPendingOwned(deliveryGroupId, scope.market().getId())) {
            return new BatchActionResponse.Skipped(deliveryGroupId,
                    ErrorCode.CANCEL_REQUEST_PENDING_EXISTS.getCode(),
                    ErrorCode.CANCEL_REQUEST_PENDING_EXISTS.getMessage());
        }
        return new BatchActionResponse.Skipped(deliveryGroupId, ErrorCode.ORDER_STATE_CHANGED.getCode(),
                ErrorCode.ORDER_STATE_CHANGED.getMessage());
    }

    private OrderCancelRequest loadOwnedRequest(Long cancelRequestId, SellerScope scope) {
        OrderCancelRequest request = cancelRequestRepository.findWithGroup(cancelRequestId)
                .orElseThrow(() -> new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND));
        if (!Objects.equals(request.getDeliveryGroup().getMarketId(), scope.market().getId())) {
            throw new BusinessException(ErrorCode.ORDER_GROUP_NOT_FOUND);
        }
        return request;
    }

    /** 전역 송장 중복(§34-5 ③) — 종결 전 상태에서 같은 (택배사, 번호)를 쓰는 다른 하위주문. */
    private OrderDeliveryGroup findDuplicate(DeliveryCarrier carrier, String trackingNumber, Long selfId) {
        OrderDeliveryGroup byGroup = deliveryGroupRepository.findActiveByInvoice(carrier, trackingNumber,
                        FulfillmentStatus.INVOICE_ACTIVE).stream()
                .filter(g -> !g.getId().equals(selfId))
                .findFirst()
                .orElse(null);
        if (byGroup != null) {
            return byGroup;
        }
        // 대표가 아닌 송장(AH-15 · 요청서 9번) — 하위주문 송장 칸에는 없다.
        return shipmentService.findOtherGroupUsing(carrier, trackingNumber, selfId);
    }

    /**
     * 중복 안내 — 내 주문이면 겹치는 주문번호를 지목하고(어느 쪽을 고칠지 알아야 한다 · §34-5),
     * 다른 브랜드의 주문이면 번호를 숨긴다(4-4 존재 비노출).
     */
    private String duplicateMessage(OrderDeliveryGroup owner, SellerScope scope) {
        return OrderClaimService.duplicateInvoiceText(Objects.equals(owner.getMarketId(), scope.market().getId())
                ? owner.getOrder().getOrderNumber() : null);
    }

    private void upsertTemplate(SellerScope scope, List<PurchaseOrderColumn> columns) {
        templateRepository.findByMarket_IdAndTemplateType(scope.market().getId(),
                        MarketPurchaseOrderTemplate.TYPE_PURCHASE_ORDER)
                .ifPresentOrElse(
                        template -> template.update(columns, scope.sellerId()),
                        () -> templateRepository.save(
                                MarketPurchaseOrderTemplate.of(scope.market(), columns, scope.sellerId())));
    }

    /**
     * 발주서 대상 — 선택 건, 선택 없이 열면 현재 탭 전체(목록과 같은 필터 · §34-4). 발주서는 신규·상품준비중 탭의
     * 액션이다(§34-3) — <b>결제된 작업 큐(NEW·PREPARING)</b>만 싣는다. 결제 전이나 발송 이후 주문의 수취인·연락처·주소를
     * 다시 반출하지 않는다(§34-11). 상한 판정을 위해 상한 + 1건까지만 읽는다.
     */
    private List<SellerOrderRow> collectTargets(SellerScope scope, PurchaseOrderRequest request, LocalDateTime now) {
        if (request.deliveryGroupIds() != null && !request.deliveryGroupIds().isEmpty()) {
            return deliveryGroupRepository.findAllOwned(new LinkedHashSet<>(request.deliveryGroupIds()),
                            scope.market().getId()).stream()
                    .filter(group -> group.getOrder().getPaidAt() != null
                            && FulfillmentStatus.WORKABLE.contains(group.getFulfillmentStatus()))
                    .map(group -> new SellerOrderRow(group, group.getOrder().getOrderNumber(),
                            group.getOrder().getPaidAt(), group.getOrder().getRecipientName(),
                            queryService.resolveGroupBuyTitle(group)))
                    .toList();
        }
        OrderTab tab = request.tab() == null ? OrderTab.NEW : request.tab();
        SellerOrderSearchCondition condition = queryService.buildCondition(scope.market().getId(), tab,
                request.dateBasis(), request.from(), request.to(), request.searchType(), request.keyword(), null, now);
        if (tab != OrderTab.NEW && tab != OrderTab.PREPARING) {
            return List.of(); // 발주서가 없는 탭 — 조건 검증(기간 상한 등)만 하고 대상은 없다
        }
        int limit = orderProperties.getPurchaseOrderMaxGroups() + 1;
        return deliveryGroupRepository.searchForSeller(condition, PageRequest.of(0, limit)).getContent();
    }

    // ------------------------------------------------------------------ 업로드 분류(E3)

    private Map<String, List<OrderDeliveryGroup>> groupByOrderNumber(SellerScope scope,
                                                                     List<ShipmentExcelParser.RawRow> rows) {
        Set<String> orderNumbers = rows.stream()
                .map(ShipmentExcelParser.RawRow::orderNumber)
                .filter(n -> !n.isEmpty() && !SUB_ORDER_PATTERN.matcher(n).matches())
                .collect(Collectors.toSet());
        if (orderNumbers.isEmpty()) {
            return Map.of();
        }
        return deliveryGroupRepository.findByOrderNumbers(scope.market().getId(), orderNumbers).stream()
                .collect(Collectors.groupingBy(g -> g.getOrder().getOrderNumber()));
    }

    private Map<String, OrderDeliveryGroup> groupBySubOrderNumber(SellerScope scope,
                                                                  List<ShipmentExcelParser.RawRow> rows) {
        Set<String> subOrderNumbers = rows.stream()
                .map(ShipmentExcelParser.RawRow::orderNumber)
                .filter(n -> SUB_ORDER_PATTERN.matcher(n).matches())
                .collect(Collectors.toSet());
        if (subOrderNumbers.isEmpty()) {
            return Map.of();
        }
        return deliveryGroupRepository.findBySubOrderNumbers(scope.market().getId(), subOrderNumbers).stream()
                .collect(Collectors.toMap(OrderDeliveryGroup::getSubOrderNumber, Function.identity(), (a, b) -> a));
    }

    private Map<String, OrderDeliveryGroup> activeInvoiceOwners(List<ShipmentExcelParser.RawRow> rows) {
        Set<String> trackingNumbers = rows.stream()
                .map(raw -> normalize(raw.trackingNumber()))
                .filter(tn -> !tn.isEmpty())
                .collect(Collectors.toSet());
        if (trackingNumbers.isEmpty()) {
            return Map.of();
        }
        return deliveryGroupRepository.findActiveByTrackingNumbers(trackingNumbers, FulfillmentStatus.INVOICE_ACTIVE)
                .stream()
                .collect(Collectors.toMap(
                        g -> (g.getCarrier() == null ? "" : g.getCarrier().name()) + ":" + g.getTrackingNumber(),
                        Function.identity(), (a, b) -> a));
    }

    private Set<Long> pendingCancelIds(Map<String, List<OrderDeliveryGroup>> byOrderNumber,
                                       Map<String, OrderDeliveryGroup> bySubOrderNumber) {
        Set<Long> ids = new HashSet<>();
        byOrderNumber.values().forEach(groups -> groups.forEach(g -> ids.add(g.getId())));
        bySubOrderNumber.values().forEach(g -> ids.add(g.getId()));
        if (ids.isEmpty()) {
            return Set.of();
        }
        return cancelRequestRepository.findPendingByDeliveryGroupIds(ids).stream()
                .map(r -> r.getDeliveryGroup().getId())
                .collect(Collectors.toSet());
    }

    /** @return 정상 · 오류 줄 — 앞줄과 합친 줄이면 null */
    private ShipmentParseResponse.Row classify(SellerScope scope, ShipmentExcelParser.RawRow raw,
                                               ShipmentExcelParser.RawRow lookup, ItemTarget target,
                                               Map<String, List<OrderDeliveryGroup>> byOrderNumber,
                                               Map<String, OrderDeliveryGroup> bySubOrderNumber,
                                               Map<String, OrderDeliveryGroup> activeInvoices,
                                               Set<Long> pendingCancelIds,
                                               Map<Long, List<OrderProduct>> itemsByGroup,
                                               Map<Long, Set<String>> wholeOrderInvoices,
                                               UploadState state) {
        String trackingNumber = normalize(raw.trackingNumber());
        DeliveryCarrier carrier = raw.carrierText().isEmpty() ? null : DeliveryCarrier.fromLabel(raw.carrierText());

        OrderDeliveryGroup group;
        if (SUB_ORDER_PATTERN.matcher(lookup.orderNumber()).matches()) {
            group = bySubOrderNumber.get(lookup.orderNumber());
        } else {
            List<OrderDeliveryGroup> candidates = byOrderNumber.getOrDefault(lookup.orderNumber(), List.of());
            if (candidates.size() > 1) {
                return error(raw, carrier, trackingNumber, "AMBIGUOUS_ORDER",
                        "하위주문이 여러 건입니다. 하위주문번호로 입력해 주세요.");
            }
            group = candidates.isEmpty() ? null : candidates.get(0);
        }
        if (raw.orderNumber().isEmpty() || group == null) {
            return error(raw, carrier, trackingNumber, "ORDER_NOT_FOUND", "주문번호가 없습니다.");
        }
        if (trackingNumber.isEmpty()) {
            return error(raw, carrier, trackingNumber, "TRACKING_REQUIRED", "송장번호가 없습니다.");
        }
        // 택배사 칸이 비면 carrier: null 로 통과시킨다 — 「채우기」 뒤 목록 셀(택배사 일괄 적용)에서 고르고 확정한다.
        if (!raw.carrierText().isEmpty() && (carrier == null || !carrier.isSelectable())) {
            return error(raw, null, trackingNumber, "CARRIER_INVALID",
                    "지원하지 않는 택배사입니다. 목록의 택배사로 입력해 주세요.");
        }
        // 신규는 업로드에서 제외한다(rev.7) — 소비자 단순 취소권이 살아 있고, 배송중 → 준비중 복귀 경로가 없다.
        switch (group.getFulfillmentStatus()) {
            case NEW -> {
                return error(raw, carrier, trackingNumber, "NEW_NOT_ALLOWED",
                        "신규(준비 대기) 주문 · 준비 시작 전이라 송장을 등록할 수 없습니다.");
            }
            case SHIPPING, RETURNING, DELIVERED, CONFIRMED -> {
                return error(raw, carrier, trackingNumber, "ALREADY_SHIPPED", "이미 배송중인 상품이에요.");
            }
            case CANCELLED, PENDING -> {
                return error(raw, carrier, trackingNumber, "STATE_INVALID", "취소된 주문이에요.");
            }
            case PREPARING -> { /* 정상 */ }
        }
        if (pendingCancelIds.contains(group.getId())) {
            return error(raw, carrier, trackingNumber, "CANCEL_REQUEST_PENDING",
                    "취소 요청 중이에요. 취소 요청 탭에서 먼저 처리해 주세요.");
        }
        String invoiceKey = (carrier == null ? "" : carrier.name()) + ":" + trackingNumber;
        OrderDeliveryGroup owner = activeInvoices.get(invoiceKey);
        if (owner != null && !owner.getOrder().getOrderNumber().equals(group.getOrder().getOrderNumber())) {
            return error(raw, carrier, trackingNumber, "INVOICE_DUPLICATE", duplicateMessage(owner, scope));
        }
        Long invoiceOwner = state.invoiceOwners.get(trackingNumber);
        if (invoiceOwner != null && !invoiceOwner.equals(group.getId())) {
            return error(raw, carrier, trackingNumber, "INVOICE_DUPLICATE", "파일 안에서 중복된 송장번호입니다.");
        }
        List<OrderProduct> items = itemsByGroup.getOrDefault(group.getId(), List.of()).stream()
                .sorted(java.util.Comparator.comparing(OrderProduct::getId)).toList();
        List<Integer> itemNos = null;
        if (target.itemNo() == null) {
            // ② 한 주문에 송장번호가 둘 이상 — 어느 상품인지 모른다.
            if (wholeOrderInvoices.getOrDefault(group.getId(), Set.of()).size() > 1) {
                return error(raw, carrier, trackingNumber, "MULTIPLE_INVOICES",
                        "한 주문에 송장번호가 2개예요. 상품주문번호로 적어 주세요.");
            }
            if (!state.wholeOrderSeen.add(group.getId())) {
                return null; // ① 같은 주문 · 같은 송장 — 앞줄과 합친다
            }
        } else {
            int no = target.itemNo();
            if (no < 1 || no > items.size()) {
                return error(raw, carrier, trackingNumber, "ITEM_NOT_IN_ORDER", "이 주문에 없는 상품이에요.");
            }
            OrderProduct item = items.get(no - 1);
            if (item.isCancelled()) {
                return error(raw, carrier, trackingNumber, "ITEM_CANCELLED", "취소된 주문이에요.");
            }
            if (item.isShipped()) {
                return error(raw, carrier, trackingNumber, "ALREADY_SHIPPED", "이미 배송중인 상품이에요.");
            }
            if (!state.seenItems.add(group.getId() + ":" + no)) {
                return error(raw, carrier, trackingNumber, "ORDER_DUPLICATE_IN_FILE",
                        "파일 안에서 같은 상품이 두 번 입력되었습니다.");
            }
            itemNos = List.of(no);
        }
        state.invoiceOwners.put(trackingNumber, group.getId());
        return new ShipmentParseResponse.Row(raw.rowNumber(), group.getOrder().getOrderNumber(),
                group.getSubOrderNumber(), group.getId(), carrier, trackingNumber, true, null, null, itemNos,
                itemNos == null ? null : showroomz.domain.order.service.OrderShipmentService.productOrderNumber(
                        group.getSubOrderNumber(), itemNos.get(0)));
    }

    private ShipmentParseResponse.Row error(ShipmentExcelParser.RawRow raw, DeliveryCarrier carrier,
                                            String trackingNumber, String code, String message) {
        return new ShipmentParseResponse.Row(raw.rowNumber(), raw.orderNumber(), null, null, carrier, trackingNumber,
                false, code, message, null, null);
    }

    private String normalize(String trackingNumber) {
        return trackingNumber == null ? "" : trackingNumber.replaceAll("[^0-9]", "");
    }
}
