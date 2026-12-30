package com.jc.oa.asset.util;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.asset.AssetConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.jc.oa.asset.enums.AssetColumnEnum;
import com.jc.oa.common.base.OaTexts;
import java.time.DateTimeException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 资产导入域特有件 —— 前端 parseImportCsv 的列定位 (findCols) 与单元格取值、
 * Excel 序列号与斜杠日期、千分位数字逐条移植。CSV 通用原语 (引号内逗号换行整表切分/去 BOM/
 * RFC 4180 转义) 已收编 common/sheet/CsvUtils (2026-11 收编刀), 本类不再持有;
 * 与前端 parseImportCsv 对齐的解析契约不因收编改变。
 * (AS2 折旧下线: 「是/否」布尔、起提月、残值率三原语随折旧列退役。)
 * 单元纯函数零状态, 与 {@link AssetImportParser} 分文件只为 FileLength 顶格纪律
 * 。
 */
public final class AssetCsvUtils {

    private static final Pattern DATE = Pattern.compile(AssetConstants.RE_CSV_DATE);
    private static final Pattern DATE_CN = Pattern.compile(AssetConstants.RE_CSV_DATE_CN);

    private AssetCsvUtils() {
    }

    /** 前 6 行里定位列 (去空白后等于或以键开头都算), 同时给出表头行 (前端 findCol) */
    public static Map<String, int[]> findCols(List<List<String>> raw) {
        Map<String, int[]> out = new LinkedHashMap<>();
        for (AssetColumnEnum col : AssetColumnEnum.values()) {
            out.put(col.key(), new int[] {-1, -1});
        }
        for (int ri = 0; ri < Math.min(6, raw.size()); ri++) {
            List<String> r = raw.get(ri);
            for (int c = 0; c < r.size(); c++) {
                String t = r.get(c).replaceAll(AssetConstants.RE_WS, EMPTY);
                for (AssetColumnEnum col : AssetColumnEnum.values()) {
                    if (out.get(col.key())[0] >= 0) {
                        continue;
                    }
                    for (String alias : col.aliases()) {
                        String key = alias.replaceAll(AssetConstants.RE_WS, EMPTY);
                        if (t.equals(key) || t.startsWith(key)) {
                            out.put(col.key(), new int[] {c, ri});
                            break;
                        }
                    }
                }
            }
        }
        return out;
    }

    public static String cell(List<String> r, Map<String, int[]> cols, String key) {
        int[] at = cols.get(key);
        return at[0] >= 0 && at[0] < r.size() ? OaTexts.trim(r.get(at[0])) : EMPTY;
    }

    /** 日期归一: Excel 序列号、2026/3/5 与 2026年10月3日 都认, 认不出返回 null (前端 importDate) */
    static LocalDate importDate(String v) {
        String s = v == null ? EMPTY : OaTexts.trim(v);
        if (s.isEmpty()) {
            return null;
        }
        try {
            long n = Long.parseLong(s);
            if (n > 1000 && n < 80000) {
                return LocalDate.of(1899, 12, 30).plusDays(n);
            }
        } catch (NumberFormatException ignored) {
            // swallow-ok: 非序列号 = 日期串, 落下方正则解析
        }
        Matcher m = DATE.matcher(s);
        if (!m.find()) {
            // 中文日期全格式 (缺日/缺年/夹空格一律不认, 与前端同构互校)
            m = DATE_CN.matcher(s);
            if (!m.find()) {
                return null;
            }
        }
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)));
        } catch (DateTimeException e) {
            return null; // swallow-ok: 正则已限数字格式, 仅拦 2 月 30 日这类非法日, 列级容错出 null
        }
    }

    /** 数字: 千分位/全角逗号/空格/「元」都剥掉; 空/认不出 → null (前端 importNum) */
    static BigDecimal importNum(String v) {
        String s = v == null ? EMPTY : OaTexts.trim(v).replaceAll(AssetConstants.RE_NUM_STRIP, EMPTY);
        if (s.isEmpty()) {
            return null;
        }
        return OaTexts.num(s);
    }

}
