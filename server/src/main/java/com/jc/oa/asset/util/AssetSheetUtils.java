package com.jc.oa.asset.util;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.read.metadata.ReadSheet;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.AssetErrorCode;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.util.CollectionUtils;
import com.alibaba.excel.ExcelReader;

/**
 * 资产台账 xlsx 读写原语 —— 读: easyexcel 读成与 {@link com.jc.oa.common.sheet.CsvUtils#parseCsv} 同构的二维字符串表;
 * 写: POI 原生造台账/模板 xlsx (数据验证下拉写不进 easyexcel 注解面, 直用其内嵌 poi 5.2.5)。
 * 读取三条:
 * ①主表按 sheet 名含「资产/台账」认 (与 oa-src assetImport 同判), 认不出取第一张;
 * ②单元格全按字符串出 (数字 toPlainString 防科学计数 / 日期出 ISO / 布尔出 是/否),
 * 下游 {@link AssetImportParser} 的文本归一 (Excel 序列号日期、千分位) 零改动吃两轨;
 * ③空行按 rowIndex 补齐, 行号与用户文件里的行一致 (issues 的 lineNo 才指得准)。
 * CSV 与 xlsx 分发见 {@link com.jc.oa.asset.service.AssetImportParser#parseFile}。
 */
public final class AssetSheetUtils {

    private AssetSheetUtils() {
    }

    /** 读整张主表 (含表头行; 空行补齐)。bytes 入参: sheet 认主要先扫一遍 sheet 名, 流只许走一遍 */
    public static List<List<String>> read(byte[] bytes) {
        try (ExcelReader reader = EasyExcel.read(new ByteArrayInputStream(bytes)).build()) {
            List<ReadSheet> sheets = reader.excelExecutor().sheetList();
            if (CollectionUtils.isEmpty(sheets)) {
                throw AssetErrorCode.XLSX_UNREADABLE.of();
            }
            ReadSheet pick = sheets.stream()
                    .filter(s -> s.getSheetName() != null
                            && (s.getSheetName().contains(AssetConstants.SHEET_KEYWORD_ASSET)
                            || s.getSheetName().contains(AssetConstants.SHEET_KEYWORD_LEDGER)))
                    .findFirst().orElse(sheets.get(0));
            return readSheet(bytes, pick.getSheetNo());
        } catch (BizException e) {
            throw e;
        } catch (RuntimeException e) {
            throw AssetErrorCode.XLSX_UNREADABLE.of();
        }
    }

    /** 单表读成字符串二维数组 (headRowNumber(0) = 表头行也走 invoke) */
    private static List<List<String>> readSheet(byte[] bytes, Integer sheetNo) {
        List<List<String>> out = new ArrayList<>();
        AnalysisEventListener<Map<Integer, Object>> listener = new AnalysisEventListener<>() {
            @Override
            public void invoke(Map<Integer, Object> row, AnalysisContext ctx) {
                int at = ctx.readRowHolder() == null ? out.size() : ctx.readRowHolder().getRowIndex();
                while (out.size() < at) {
                    out.add(List.of()); // 空行补齐, 行号对得上用户文件
                }
                List<String> cells = new ArrayList<>();
                for (int c = 0; c <= row.keySet().stream().max(Integer::compareTo).orElse(-1); c++) {
                    cells.add(cell(row.get(c)));
                }
                out.add(cells);
            }

            @Override
            public void doAfterAllAnalysed(AnalysisContext ctx) {
                // 整表读完, 无善后
            }
        };
        try (InputStream in = new ByteArrayInputStream(bytes)) {
            EasyExcel.read(in, listener).headRowNumber(0).sheet(sheetNo).doRead();
        } catch (IOException e) {
            throw AssetErrorCode.XLSX_UNREADABLE.of();
        } catch (RuntimeException e) {
            throw AssetErrorCode.XLSX_UNREADABLE.of();
        }
        return out;
    }

    /** 单元格转字符串: 数字 toPlainString (防 1.0E+8), 日期出 ISO (importDate 认)。
     *  布尔单元格 easyexcel 无 clazz 读出字符串 "true"/"false" —— 不做是/否魔法转换,
     *  让下游 bind 的值域报错兜底 (是否租赁「true」只认 购买 / 租赁) */
    static String cell(Object v) {
        if (v == null) {
            return OaConstants.EMPTY;
        }
        if (v instanceof BigDecimal n) {
            return n.toPlainString();
        }
        if (v instanceof LocalDateTime d) {
            return d.toLocalDate().toString();
        }
        if (v instanceof LocalDate d) {
            return d.toString();
        }
        return OaTexts.trim(String.valueOf(v));
    }

    /** 台账/模板 xlsx 写侧 (与 {@link #read} 同文件往返自洽): 主表名含「台账」= 导入认主表同判;
     *  选项表名「选项」刻意避开关键词 (防误认主表) 且写出即隐藏; hideData=true 只留表头+下拉 = 下载模板。
     *  单元格全写文本 (与读侧 cell() 出形同构, 日期 ISO / 价格 toPlainString 由调用方给), 模板列
     *  (列号 → 选项值) 挂数据验证下拉 (2000 行, 甲方 0923-3#1「单选列支持下拉」)。
     *  下拉一律**不锁输入** (POI 默认 showErrorBox=false, 列表外值照收; AssetSheetUtilsTest 钉住) ——
     *  持有人列 (在库/公共 两哨兵可选、人名手打) 正靠这一点, 别给整表开错误提示 */
    public static byte[] writeLedger(String[] headers, List<List<Object>> rows, Map<Integer, List<String>> options,
            boolean hideData) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet main = wb.createSheet(AssetConstants.SHEET_NAME_LEDGER);
            writeHeadRow(main, headers, headStyle(wb));
            if (!hideData) {
                writeDataRows(main, rows);
            }
            Sheet opt = wb.createSheet(AssetConstants.SHEET_NAME_OPTIONS);
            applyDropdowns(main, opt, options);
            wb.setSheetHidden(wb.getSheetIndex(opt), true);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw AssetErrorCode.LEDGER_EXPORT_FAIL.of();
        }
    }

    /** 表头行: 各列主名加粗灰底 */
    private static void writeHeadRow(Sheet main, String[] headers, CellStyle head) {
        Row headRow = main.createRow(0);
        for (int c = 0; c < headers.length; c++) {
            Cell cell = headRow.createCell(c);
            cell.setCellValue(headers[c]);
            cell.setCellStyle(head);
        }
    }

    /** 数据行: 逐格走读侧同款 cell() 归一 (价格 toPlainString / 日期 ISO), 保证写出的表能被 {@link #read} 原样读回 */
    private static void writeDataRows(Sheet main, List<List<Object>> rows) {
        int ri = 1;
        for (List<Object> r : rows) {
            Row row = main.createRow(ri++);
            for (int c = 0; c < r.size(); c++) {
                row.createCell(c).setCellValue(cell(r.get(c)));
            }
        }
    }

    /** 下拉验证: 每个选项列在「选项」表占一竖列, 主表对应列 1..2000 行挂公式引用 (空字典列不挂) */
    private static void applyDropdowns(Sheet main, Sheet opt, Map<Integer, List<String>> options) {
        DataValidationHelper dv = main.getDataValidationHelper();
        int oc = 0;
        for (Map.Entry<Integer, List<String>> en : options.entrySet()) {
            if (en.getValue().isEmpty()) {
                oc++;
                continue;
            }
            for (int r = 0; r < en.getValue().size(); r++) {
                Row orow = opt.getRow(r) == null ? opt.createRow(r) : opt.getRow(r);
                orow.createCell(oc).setCellValue(en.getValue().get(r));
            }
            String col = CellReference.convertNumToColString(oc);
            CellRangeAddressList range = new CellRangeAddressList(1, 2000, en.getKey(), en.getKey());
            String formula = String.format(AssetConstants.FMT_DV_FORMULA,
                    AssetConstants.SHEET_NAME_OPTIONS, col, col, en.getValue().size());
            DataValidation valid = dv.createValidation(dv.createFormulaListConstraint(formula), range);
            valid.setSuppressDropDownArrow(true);
            main.addValidationData(valid);
            oc++;
        }
    }

    /** 表头加粗灰底 (与读侧无关, 纯观感) */
    private static CellStyle headStyle(XSSFWorkbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setBorderBottom(BorderStyle.THIN);
        return style;
    }
}
