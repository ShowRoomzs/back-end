package showroomz.domain.settlement.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;

/**
 * 표 한 장짜리 xlsx — 원천세 신고 자료(44 어드민 설계서 5-5) · 연간 지급 내역(스튜디오 4-3). 숫자는 숫자 셀, 나머지는 문자 셀이고
 * 마지막에 굵은 합계 행을 둔다(명세 xlsx 와 같은 POI 경로).
 */
@Component
public class SettlementTableExcel {

    public SettlementStatementExcel.File write(String filename, String sheetName, List<String> headers,
                                               List<List<Object>> rows, List<Object> totalRow) {
        return writeSheets(filename, List.of(new SheetSpec(sheetName, null, headers, rows, totalRow)));
    }

    /** 한 장의 표 — {@code note} 가 있으면 맨 위 한 줄에 적고 그 아래에 표를 둔다(예: 「기간이 종료되지 않음」). */
    public record SheetSpec(String name, String note, List<String> headers, List<List<Object>> rows,
                            List<Object> totalRow) {
    }

    /** 여러 장짜리 xlsx — 부가세 신고 자료(68 계획 3-4 · AI-38)처럼 시트가 여럿인 파일. */
    public SettlementStatementExcel.File writeSheets(String filename, List<SheetSpec> sheets) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = workbook.createCellStyle();
            Font font = workbook.createFont();
            font.setBold(true);
            bold.setFont(font);
            for (SheetSpec spec : sheets) {
                Sheet sheet = workbook.createSheet(spec.name());
                int rowIndex = 0;
                if (spec.note() != null) {
                    Cell cell = sheet.createRow(rowIndex).createCell(0);
                    cell.setCellValue(spec.note());
                    cell.setCellStyle(bold);
                    rowIndex += 2;
                }
                Row header = sheet.createRow(rowIndex++);
                for (int c = 0; c < spec.headers().size(); c++) {
                    Cell cell = header.createCell(c);
                    cell.setCellValue(spec.headers().get(c));
                    cell.setCellStyle(bold);
                    sheet.setColumnWidth(c, 18 * 256);
                }
                for (List<Object> values : spec.rows()) {
                    fill(sheet.createRow(rowIndex++), values, null);
                }
                if (spec.totalRow() != null) {
                    fill(sheet.createRow(rowIndex + 1), spec.totalRow(), bold);
                }
            }
            workbook.write(out);
            return new SettlementStatementExcel.File(filename, out.toByteArray());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void fill(Row row, List<Object> values, CellStyle style) {
        for (int c = 0; c < values.size(); c++) {
            Object value = values.get(c);
            Cell cell = row.createCell(c);
            if (value instanceof Number number) {
                cell.setCellValue(number.doubleValue());
            } else {
                cell.setCellValue(value == null ? "" : value.toString());
            }
            if (style != null) {
                cell.setCellStyle(style);
            }
        }
    }
}
