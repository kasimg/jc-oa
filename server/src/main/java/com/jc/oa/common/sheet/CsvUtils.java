package com.jc.oa.common.sheet;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaConstants;
import java.util.ArrayList;
import java.util.List;

/**
 * CSV 域无关原语单源 (与 {@link SheetTextUtils} 同居 common/sheet): 解析端与渲染端两端收编。
 * <p>解析端 {@link #parseCsv} 与前端 parseImportCsv 的 parseCsvAll 逐条对齐 —— 引号内逗号
 * 与换行的整表切分状态机、去 BOM、\r\n 与 \r 归一 \n; 与前端 parseImportCsv 对齐的解析契约
 * 不因收编改变。渲染端 {@link #renderCsv} 收编自考勤月报导出 (RFC 4180 转义 + BOM 头,
 * Excel 双击直开不乱码)。
 * <p>两端方向不同不硬并, 差异照登: ①解析端认 \r\n/\r 输入并归一, 渲染端恒出 \n;
 * ②解析端尾行空 cell 不落 (纯空行不记), 渲染端每行恒带尾换行; ③BOM 词与 RFC 4180
 * 转义/翻转义规则两端逐字同源, 收一份 (BOM 词归 OaConstants.CSV_*)。
 */
public final class CsvUtils {

    private CsvUtils() {
    }

    /** 整表 CSV 切分 (认引号内的逗号与换行; 前端 parseCsvAll 同状态机 —— 导出台账的备注带引号) */
    public static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        String s = text == null ? EMPTY : text.replace(OaConstants.CSV_BOM, EMPTY)
                .replace(OaConstants.CSV_CRLF, OaConstants.CSV_NEWLINE).replace('\r', '\n');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                        cell.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cell.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                row.add(cell.toString());
                cell.setLength(0);
            } else if (c == '\n') {
                row.add(cell.toString());
                rows.add(row);
                row = new ArrayList<>();
                cell.setLength(0);
            } else {
                cell.append(c);
            }
        }
        if (!cell.isEmpty() || !row.isEmpty()) {
            row.add(cell.toString());
            rows.add(row);
        }
        return rows;
    }

    /** 组装 CSV 全文 (BOM 头 + 表头 + 行集, 每行带尾换行; 字段自动转义) */
    public static String renderCsv(List<String> header, List<List<String>> rows) {
        StringBuilder sb = new StringBuilder(OaConstants.CSV_BOM);
        sb.append(escapeRow(header)).append(OaConstants.CSV_NEWLINE);
        for (List<String> row : rows) {
            sb.append(escapeRow(row)).append(OaConstants.CSV_NEWLINE);
        }
        return sb.toString();
    }

    /** 行转义 (RFC 4180: 含逗号/引号/换行的字段包引号, 内部引号翻倍) */
    private static String escapeRow(List<String> fields) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                sb.append(OaConstants.CSV_SEP);
            }
            sb.append(escapeField(fields.get(i)));
        }
        return sb.toString();
    }

    /** 字段转义 (RFC 4180): 需要才包引号 (与前端导出同口径, 不盲目全引) */
    private static String escapeField(String field) {
        String value = field == null ? EMPTY : field;
        if (value.contains(OaConstants.CSV_SEP)
                || value.contains(OaConstants.CSV_QUOTE_PAIR)
                || value.contains(OaConstants.CSV_NEWLINE)) {
            StringBuilder sb = new StringBuilder();
            sb.append(OaConstants.CSV_QUOTE)
                    .append(value.replace(OaConstants.CSV_QUOTE, OaConstants.CSV_QUOTE_PAIR))
                    .append(OaConstants.CSV_QUOTE);
            return sb.toString();
        }
        return value;
    }
}
