package com.jc.oa.hros.org.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.org.OrgErrorCode;
import com.jc.oa.hros.org.OrgExcelConstants;
import java.time.LocalDate;

/**
 * 导入单元格值归一 (行级错误一律 {@link OrgErrorCode#IMPORT_ROW_INVALID} 载体码 + 中文原因,
 * 具体原因进错误 Excel, 不逐条造错误码):
 * 空单元格统一返回 null = 「未填写」, 由调用方按新增/更新语义决定缺省或保留原值。
 */
public final class OrgExcelCellUtils {

    private OrgExcelCellUtils() {
    }

    /** 行级错误 (message 为可直接展示的中文一句; 走 ErrorCode.of 唯一出口) */
    public static BizException rowError(String message) {
        return OrgErrorCode.IMPORT_ROW_INVALID.of(message);
    }

    /** 整数列: 空 = null; 非整数报「xx 列须为整数」 */
    public static Integer integer(String raw, String column) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        try {
            return Integer.valueOf(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw rowError(String.format(OrgExcelConstants.MSG_INT_INVALID, column));
        }
    }

    /** 是否列: 空 = null; 只认 是/否/true/false/1/0/Y/N */
    public static Boolean bool(String raw, String column) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        String value = OaTexts.trim(raw);
        if (OrgExcelConstants.TRUE_TEXTS.contains(value)) {
            return Boolean.TRUE;
        }
        if (OrgExcelConstants.FALSE_TEXTS.contains(value)) {
            return Boolean.FALSE;
        }
        throw rowError(String.format(OrgExcelConstants.MSG_BOOL_INVALID, column));
    }

    /** 日期列: 空 = null; 只认 yyyy-MM-dd */
    public static LocalDate date(String raw, String column) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate date = OaTime.parseDate(OaTexts.trim(raw));
        if (date == null) {
            throw rowError(String.format(OrgExcelConstants.MSG_DATE_INVALID, column,
                    OrgExcelConstants.DATE_PATTERN_TEXT));
        }
        return date;
    }

    /** 名称长度带 (空由调用方先行判必填); 越界报该行长度文案 */
    public static String name(String raw, int min, int max, String lengthMessage) {
        String value = OaTexts.trim(raw);
        if (value.length() < min || value.length() > max) {
            throw rowError(lengthMessage);
        }
        return value;
    }
}
