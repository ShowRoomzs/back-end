package showroomz.api.admin.metrics.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import showroomz.api.admin.metrics.docs.AdminMetricsControllerDocs;
import showroomz.api.admin.metrics.dto.AdminMetricsDto;
import showroomz.api.admin.metrics.service.AdminMetricsQueryService;
import showroomz.api.admin.metrics.service.AdminMetricsQueryService.PeriodQuery;
import showroomz.api.admin.metrics.type.MetricKey;
import showroomz.api.admin.metrics.type.MetricsPeriodType;
import showroomz.api.admin.metrics.type.MetricsTableBy;
import showroomz.api.admin.metrics.type.MetricsUnit;

import java.time.LocalDate;

@RestController
@RequestMapping("/v1/admin/metrics")
@RequiredArgsConstructor
public class AdminMetricsController implements AdminMetricsControllerDocs {

    private final AdminMetricsQueryService metricsQueryService;

    @Override
    @GetMapping
    public ResponseEntity<AdminMetricsDto.Response> getMetrics(
            @RequestParam(required = false) MetricsPeriodType periodType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(metricsQueryService.getMetrics(new PeriodQuery(periodType, date, from, to)));
    }

    @Override
    @GetMapping("/{key}/chart")
    public ResponseEntity<AdminMetricsDto.Chart> getChart(
            @PathVariable MetricKey key,
            @RequestParam(required = false) MetricsPeriodType periodType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) MetricsUnit unit) {
        return ResponseEntity.ok(metricsQueryService.getChart(key, new PeriodQuery(periodType, date, from, to), unit));
    }

    @Override
    @GetMapping("/{key}/table")
    public ResponseEntity<AdminMetricsDto.Table> getTable(
            @PathVariable MetricKey key,
            @RequestParam(required = false) MetricsPeriodType periodType,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) MetricsTableBy by,
            @RequestParam(required = false) MetricsUnit unit,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate bucket) {
        return ResponseEntity.ok(metricsQueryService.getTable(key, new PeriodQuery(periodType, date, from, to), by, unit,
                bucket));
    }
}
