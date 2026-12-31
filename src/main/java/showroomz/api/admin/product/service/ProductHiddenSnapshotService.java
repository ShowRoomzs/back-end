package showroomz.api.admin.product.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import showroomz.api.admin.product.DTO.ProductChangeDto.Change;
import showroomz.api.admin.product.DTO.ProductChangeDto.Image;
import showroomz.api.admin.product.DTO.ProductChangeDto.Row;
import showroomz.api.common.product.service.ProductNoticeViews;
import showroomz.api.common.product.service.CategoryPaths;
import showroomz.domain.product.entity.Product;
import showroomz.domain.product.entity.ProductHiddenSnapshot;
import showroomz.domain.product.entity.ProductImage;
import showroomz.domain.product.repository.ProductHiddenSnapshotRepository;
import showroomz.domain.product.type.ProductDisplayStatus;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 미진열한 순간의 상품 정보 한 벌(1226 AF-55) — 운영자가 미진열하거나 미진열을 유지할 때 새로 저장하고, 다시 진열하면 지운다.
 * 재고는 견주지 않는다. 이미지는 주소만 저장한다 — 상품에서 이미지를 빼도 S3 원본을 지우는 코드가 없어 그대로 열린다.
 * 나중에 상품 이미지를 지우는 경로를 만들면 이 스냅샷의 이미지는 빼야 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class ProductHiddenSnapshotService {

    private static final Pattern IMAGE_SRC = Pattern.compile("<img[^>]*?\\ssrc\\s*=\\s*[\"']([^\"']+)[\"']", Pattern.CASE_INSENSITIVE);

    private final ProductHiddenSnapshotRepository repository;
    private final ProductNoticeViews noticeViews;
    private final ObjectMapper objectMapper;

    public void capture(Product product, LocalDateTime now) {
        try {
            repository.save(new ProductHiddenSnapshot(product.getProductId(), objectMapper.writeValueAsString(of(product)), now));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("상품 정보 저장에 실패했습니다.", e);
        }
    }

    public void discard(Long productId) {
        repository.findById(productId).ifPresent(repository::delete);
    }

    /** 재검토 대기 상품의 달라진 칸 — 재검토 대기가 아니거나 저장해 둔 정보가 없으면(이 기능 전의 미진열) null. */
    @Transactional(readOnly = true)
    public List<Change> changes(Product product) {
        if (product.getDisplayStatus() != ProductDisplayStatus.PENDING_REVIEW) {
            return null;
        }
        return repository.findById(product.getProductId()).map(saved -> {
            try {
                return diff(objectMapper.readValue(saved.getSnapshotJson(), Snapshot.class), of(product));
            } catch (JsonProcessingException e) {
                log.warn("[product-snapshot] 읽을 수 없는 스냅샷 productId={}", product.getProductId());
                return null;
            }
        }).orElse(null);
    }

    private Snapshot of(Product product) {
        Set<String> images = new LinkedHashSet<>();
        if (product.getThumbnailUrl() != null) {
            images.add(product.getThumbnailUrl());
        }
        product.getProductImages().stream()
                .sorted(Comparator.comparing(ProductImage::getOrder, Comparator.nullsLast(Comparator.naturalOrder())))
                .map(ProductImage::getUrl).filter(Objects::nonNull).forEach(images::add);
        Map<String, String> options = new LinkedHashMap<>();
        product.getOptionGroups().forEach(group -> group.getOptions()
                .forEach(option -> options.put(group.getName() + " · " + option.getName(), won(option.getPrice()))));
        Map<String, String> notice = new LinkedHashMap<>();
        notice.put("고시 양식", product.getNoticeType().getLabel());
        noticeViews.items(product).forEach(item -> notice.put(item.label(), item.value()));
        return new Snapshot(product.getName(), product.getRegularPrice(),
                product.getCategory() == null ? null : String.join(" › ", CategoryPaths.names(product.getCategory())),
                List.copyOf(images), options, product.getDescription(), notice, product.isOpenedWithdrawalRestricted());
    }

    private static List<Change> diff(Snapshot before, Snapshot after) {
        List<Change> changes = new ArrayList<>();
        value(changes, "NAME", "상품명", before.name(), after.name());
        value(changes, "REGULAR_PRICE", "정가", won(before.regularPrice()), won(after.regularPrice()));
        value(changes, "CATEGORY", "카테고리", before.categoryPath(), after.categoryPath());
        List<Image> images = images(before.images(), after.images());
        if (!images.isEmpty()) {
            changes.add(new Change("IMAGES", "상품 이미지", null, null, List.of(), images));
        }
        rows(changes, "OPTIONS", "옵션 · 옵션가", before.options(), after.options());
        if (!Objects.equals(before.description(), after.description())) {
            changes.add(new Change("DESCRIPTION", "상품 설명", before.description(), after.description(), List.of(),
                    images(imagesIn(before.description()), imagesIn(after.description()))));
        }
        rows(changes, "NOTICE", "상품 정보 제공 고시", before.notice(), after.notice());
        value(changes, "WITHDRAWAL_RESTRICTION", "단순 변심 반품", restriction(before), restriction(after));
        return changes;
    }

    private static void value(List<Change> changes, String field, String label, String before, String after) {
        if (!Objects.equals(before, after)) {
            changes.add(new Change(field, label, before, after, List.of(), List.of()));
        }
    }

    private static void rows(List<Change> changes, String field, String label, Map<String, String> before, Map<String, String> after) {
        Set<String> keys = new LinkedHashSet<>(before.keySet());
        keys.addAll(after.keySet());
        List<Row> rows = keys.stream().filter(key -> !Objects.equals(before.get(key), after.get(key)))
                .map(key -> new Row(key, before.get(key), after.get(key))).toList();
        if (!rows.isEmpty()) {
            changes.add(new Change(field, label, null, null, rows, List.of()));
        }
    }

    private static List<Image> images(List<String> before, List<String> after) {
        List<Image> images = new ArrayList<>();
        before.stream().filter(url -> !after.contains(url)).forEach(url -> images.add(new Image("REMOVED", url)));
        after.stream().filter(url -> !before.contains(url)).forEach(url -> images.add(new Image("ADDED", url)));
        return images;
    }

    private static List<String> imagesIn(String html) {
        List<String> urls = new ArrayList<>();
        Matcher matcher = IMAGE_SRC.matcher(html == null ? "" : html);
        while (matcher.find()) {
            urls.add(matcher.group(1));
        }
        return urls;
    }

    private static String restriction(Snapshot snapshot) {
        return snapshot.openedWithdrawalRestricted() ? "개봉하거나 사용하면 안 됨" : "제한 없음";
    }

    private static String won(Integer amount) {
        return amount == null ? null : String.format("%,d원", amount);
    }

    /** 저장 형식 — 칸을 더할 때는 옛 JSON 도 읽히게 한다. */
    record Snapshot(String name, Integer regularPrice, String categoryPath, List<String> images, Map<String, String> options,
                    String description, Map<String, String> notice, boolean openedWithdrawalRestricted) {
    }
}
