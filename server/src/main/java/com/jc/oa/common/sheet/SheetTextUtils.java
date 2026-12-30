package com.jc.oa.common.sheet;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelReader;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.read.metadata.ReadSheet;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.util.CollectionUtils;

/**
 * 域无关 xlsx 读写原语 —— 读: EasyExcel 整表读成字符串二维数组 (表头行也走 invoke, 行号与用户文件一致);
 * 写: EasyExcel 表头 + 文本行, 导出与错误 Excel 共用。
 * 单元格全按字符串出 (数字 toPlainString 防科学计数, 日期 ISO), 下游按列名取值自行归一;
 * 失败一律折调用方给的域错误码 (组织/人事各自传入, 本类不持业务码)。
 */
public final class SheetTextUtils {

    private SheetTextUtils() {
    }

    /** 读第一张工作表 (含表头行; 空行按 rowIndex 补齐, 错误 Excel 的行号才指得准) */
    public static List<List<String>> read(byte[] bytes, Supplier<BizException> failure) {
        try (ExcelReader reader = EasyExcel.read(new ByteArrayInputStream(bytes)).build()) {
            List<ReadSheet> sheets = reader.excelExecutor().sheetList();
            if (CollectionUtils.isEmpty(sheets)) {
                throw failure.get();
            }
            return readSheet(bytes, sheets.get(0).getSheetNo(), failure);
        } catch (BizException e) {
            throw e;
        } catch (RuntimeException e) {
            throw failure.get();
        }
    }

    /** 单表读成字符串二维数组 (headRowNumber(0) = 表头行也走 invoke) */
    private static List<List<String>> readSheet(byte[] bytes, Integer sheetNo,
            Supplier<BizException> failure) {
        List<List<String>> out = new ArrayList<>();
        AnalysisEventListener<Map<Integer, Object>> listener = new AnalysisEventListener<>() {
            @Override
            public void invoke(Map<Integer, Object> row, AnalysisContext ctx) {
                int at = ctx.readRowHolder() == null ? out.size() : ctx.readRowHolder().getRowIndex();
                while (out.size() < at) {
                    out.add(List.of());
                }
                int max = row.keySet().stream().mapToInt(Integer::intValue).max().orElse(-1);
                List<String> cells = new ArrayList<>();
                for (int c = 0; c <= max; c++) {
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
            throw failure.get();
        } catch (RuntimeException e) {
            throw failure.get();
        }
        return out;
    }

    /** 单元格转字符串: 数字 toPlainString, 日期出 ISO, 其余 trim 后字符串 */
    private static String cell(Object value) {
        if (value == null) {
            return OaConstants.EMPTY;
        }
        if (value instanceof BigDecimal number) {
            return number.toPlainString();
        }
        if (value instanceof LocalDateTime dateTime) {
            return dateTime.toLocalDate().toString();
        }
        if (value instanceof LocalDate date) {
            return date.toString();
        }
        return OaTexts.trim(String.valueOf(value));
    }

    /** 表头行 → 列名索引 (重复列名取首次出现; 空表头跳过) */
    public static Map<String, Integer> headerIndex(List<String> header) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (int i = 0; i < header.size(); i++) {
            String name = OaTexts.trim(header.get(i));
            if (OaTexts.hasText(name) && !out.containsKey(name)) {
                out.put(name, i);
            }
        }
        return out;
    }

    /** 按别名数组找列号 (先到先得); 未命中 = -1 */
    public static int column(Map<String, Integer> index, String... aliases) {
        for (String alias : aliases) {
            Integer at = index.get(alias);
            if (at != null) {
                return at;
            }
        }
        return -1;
    }

    /** 按列号取单元格文本 (行列不存在/越界折空串) */
    public static String value(List<String> row, int column) {
        if (column < 0 || column >= row.size()) {
            return OaConstants.EMPTY;
        }
        return OaTexts.trim(row.get(column));
    }

    /** 整行是否空白 (全空行跳过, 不记错误) */
    public static boolean blankRow(List<String> row) {
        for (String cell : row) {
            if (OaTexts.hasText(cell)) {
                return false;
            }
        }
        return true;
    }

    /** 写出单表 xlsx (表头 + 文本行); 生成失败折调用方给的导出错误码 */
    public static byte[] write(String sheetName, String[] headers, List<List<String>> rows,
            Supplier<BizException> failure) {
        List<List<String>> head = new ArrayList<>();
        for (String header : headers) {
            head.add(List.of(header));
        }
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            EasyExcel.write(out).head(head).sheet(sheetName).doWrite(rows);
            return out.toByteArray();
        } catch (IOException e) {
            throw failure.get();
        } catch (RuntimeException e) {
            throw failure.get();
        }
    }
}
