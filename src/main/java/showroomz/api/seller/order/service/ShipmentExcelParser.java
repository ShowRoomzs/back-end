package showroomz.api.seller.order.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import showroomz.global.error.exception.BusinessException;
import showroomz.global.error.exception.ErrorCode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * 송장 엑셀(§34-5 · AH-16) — 보낼 상품이 적힌 양식과 칸 이름으로 읽는 파싱. 파싱은 셀 값을 읽기만 한다 —
 * 분류(E3)·확정은 커맨드 서비스 몫이다.
 */
@Component
public class ShipmentExcelParser {

    /** @param rowNumber 엑셀 행 번호(1부터 · 헤더 포함) — 오류 안내가 「몇 행」을 지목한다 */
    public record RawRow(int rowNumber, String orderNumber, String carrierText, String trackingNumber) {
    }

    public List<RawRow> parse(InputStream inputStream, int maxRows) {
        return parseFile(inputStream, maxRows).rows();
    }

    /** 읽은 줄 · 건너뛴 빈 줄 수(택배사와 송장번호가 둘 다 빈 줄 — 오류가 아니다 · AH-16 ②). */
    public record Parsed(List<RawRow> rows, int blankSkipped) {
    }

    /**
     * 칸 이름으로 읽는다(AH-16 ②) — 7칸 다운로드 파일(상품주문번호 · 받는 사람 · 상품 · 옵션 · 수량 · 택배사 · 송장번호)과 옛 3칸 파일
     * (주문번호 · 택배사 · 송장번호)을 모두 받는다. 머리글에서 칸을 못 찾으면 옛 3칸 위치로 읽는다.
     */
    public Parsed parseFile(InputStream inputStream, int maxRows) {
        DataFormatter formatter = new DataFormatter();
        List<RawRow> rows = new ArrayList<>();
        int blank = 0;
        try (Workbook workbook = new XSSFWorkbook(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            int orderCol = 0;
            int carrierCol = 1;
            int trackingCol = 2;
            Row header = sheet.getRow(sheet.getFirstRowNum());
            if (header != null) {
                int product = -1;
                int order = -1;
                for (int c = 0; c < Math.max(header.getLastCellNum(), 0); c++) {
                    String name = text(formatter, header.getCell(c)).replace(" ", "");
                    switch (name) {
                        case "상품주문번호" -> product = c;
                        case "주문번호", "하위주문번호" -> order = order < 0 ? c : order;
                        case "택배사" -> carrierCol = c;
                        case "송장번호" -> trackingCol = c;
                        default -> { }
                    }
                }
                orderCol = product >= 0 ? product : (order >= 0 ? order : 0);
            }
            for (Row row : sheet) {
                if (header != null && row.getRowNum() == header.getRowNum()) {
                    continue; // 머리글
                }
                String orderNumber = text(formatter, row.getCell(orderCol));
                String carrierText = text(formatter, row.getCell(carrierCol));
                String trackingNumber = text(formatter, row.getCell(trackingCol));
                if (carrierText.isEmpty() && trackingNumber.isEmpty()) {
                    if (!orderNumber.isEmpty()) {
                        blank++; // 받은 양식에서 아직 안 보낸 줄 — 건너뛰고 수만 알린다
                    }
                    continue;
                }
                rows.add(new RawRow(row.getRowNum() + 1, orderNumber, carrierText, trackingNumber));
                if (rows.size() > maxRows) {
                    throw new BusinessException(ErrorCode.SHIPMENT_FILE_TOO_MANY_ROWS);
                }
            }
            return new Parsed(rows, blank);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // xlsx 가 아니거나 손상 — 양식 안내로 돌려보낸다.
            throw new BusinessException(ErrorCode.SHIPMENT_FILE_INVALID);
        }
    }

    /** 송장 입력 양식의 한 줄(AH-16 ①) — 보낼 항목. */
    public record TemplateRow(String productOrderNumber, String recipient, String productName, String optionName,
                              int quantity) {
    }

    /**
     * 보낼 상품이 적힌 송장 입력 양식(AH-16 ①) — 7칸. 택배사는 목록에서 고르고(추적 연동 업체만), 송장번호 칸은 글자 형식이라 앞자리
     * 0 · 12자리 숫자가 그대로 남는다.
     */
    public byte[] template(List<TemplateRow> lines, List<String> carrierLabels) {
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("송장 입력");
            CellStyle headerStyle = workbook.createCellStyle();
            Font bold = workbook.createFont();
            bold.setBold(true);
            headerStyle.setFont(bold);
            CellStyle textStyle = workbook.createCellStyle();
            textStyle.setDataFormat(workbook.createDataFormat().getFormat("@"));
            String[] headers = {"상품주문번호", "받는 사람", "상품", "옵션", "수량", "택배사", "송장번호"};
            int[] widths = {26, 12, 30, 20, 8, 14, 20};
            Row header = sheet.createRow(0);
            for (int c = 0; c < headers.length; c++) {
                Cell cell = header.createCell(c);
                cell.setCellValue(headers[c]);
                cell.setCellStyle(headerStyle);
                sheet.setColumnWidth(c, widths[c] * 256);
            }
            sheet.setDefaultColumnStyle(6, textStyle);
            for (int r = 0; r < lines.size(); r++) {
                TemplateRow line = lines.get(r);
                Row row = sheet.createRow(r + 1);
                row.createCell(0).setCellValue(line.productOrderNumber());
                row.createCell(1).setCellValue(line.recipient() == null ? "" : line.recipient());
                row.createCell(2).setCellValue(line.productName() == null ? "" : line.productName());
                row.createCell(3).setCellValue(line.optionName() == null ? "" : line.optionName());
                row.createCell(4).setCellValue(line.quantity());
                row.createCell(6).setCellStyle(textStyle);
            }
            if (!carrierLabels.isEmpty()) {
                org.apache.poi.ss.usermodel.DataValidationHelper helper = sheet.getDataValidationHelper();
                org.apache.poi.ss.util.CellRangeAddressList range = new org.apache.poi.ss.util.CellRangeAddressList(1,
                        Math.max(lines.size(), 1) + 200, 5, 5);
                org.apache.poi.ss.usermodel.DataValidation validation = helper.createValidation(
                        helper.createExplicitListConstraint(carrierLabels.toArray(String[]::new)), range);
                validation.setShowErrorBox(true);
                sheet.addValidationData(validation);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BusinessException(ErrorCode.INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * 첫 시트의 모든 행을 문자열 표로 읽는다 — 머리글 행 포함 · 완전히 빈 행은 건너뛴다. 열 위치가 고정이 아닌 파일
     * (재발송 목록 업로드 — 브랜드마다 컬럼 구성이 다르다)이 머리글로 열을 찾는 데 쓴다. 셀 읽기 규칙은 송장 업로드와 같다.
     */
    public List<List<String>> readRows(InputStream inputStream, int maxRows) {
        DataFormatter formatter = new DataFormatter();
        List<List<String>> rows = new ArrayList<>();
        try (Workbook workbook = new XSSFWorkbook(inputStream)) {
            Sheet sheet = workbook.getSheetAt(0);
            for (Row row : sheet) {
                List<String> cells = new ArrayList<>();
                for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
                    cells.add(text(formatter, row.getCell(c)));
                }
                if (cells.stream().allMatch(String::isEmpty)) {
                    continue;
                }
                rows.add(cells);
                if (rows.size() > maxRows + 1) {
                    throw new BusinessException(ErrorCode.SHIPMENT_FILE_TOO_MANY_ROWS);
                }
            }
            return rows;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException(ErrorCode.SHIPMENT_FILE_INVALID);
        }
    }

    /**
     * 셀 표시값. 숫자 셀은 <b>자릿수 그대로</b> 읽는다 — 엑셀에 붙여넣은 12자리 송장번호는 일반 서식의 숫자 셀이 되는데,
     * {@link DataFormatter}는 일반 서식의 큰 수를 지수 표기(1.23457E+11)로 돌려준다. 그대로 쓰면 숫자만 남기는 정제를
     * 거쳐 엉뚱한 번호(12345711)가 정상 행으로 등록된다.
     */
    private static String text(DataFormatter formatter, Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        return formatter.formatCellValue(cell).trim();
    }
}
