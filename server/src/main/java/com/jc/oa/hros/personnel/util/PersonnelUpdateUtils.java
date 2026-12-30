package com.jc.oa.hros.personnel.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelUpdateTexts;

/**
 * 全量编辑请求体取值归一 (JSON 值 → 列值): 非法数字/布尔/引用 id 一律 PER-1079 带字段中文名;
 * 出参 null = 未填 (落库清空), 与「键未出现 = 保持原值」由调用方按 containsKey 区分。
 */
public final class PersonnelUpdateUtils {

    private PersonnelUpdateUtils() {
    }

    /** 文本归一: null → null, 其余去首尾空白 (空串保留, 落库前由调用方 blankToNull) */
    public static String raw(Object value) {
        return value == null ? null : OaTexts.trim(value.toString());
    }

    /** 整数归一: Number 直取, 数字串解析, 空 → null, 非法 → PER-1079 */
    public static Integer integer(Object value, String key) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        String text = raw(value);
        if (!OaTexts.hasText(text)) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException e) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(fieldName(key));
        }
    }

    /** 布尔归一: Boolean 直取, 数字 0/1, true/false 串, 空 → null, 其余 PER-1079 */
    public static Boolean bool(Object value, String key) {
        if (value instanceof Boolean flag) {
            return flag;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        String text = raw(value);
        if (!OaTexts.hasText(text)) {
            return null;
        }
        if (PersonnelUpdateTexts.TRUE_TEXT.equalsIgnoreCase(text)
                || PersonnelUpdateTexts.ONE_TEXT.equals(text)) {
            return true;
        }
        if (PersonnelUpdateTexts.FALSE_TEXT.equalsIgnoreCase(text)
                || PersonnelUpdateTexts.ZERO_TEXT.equals(text)) {
            return false;
        }
        throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(fieldName(key));
    }

    /** 引用 id 归一: 空 → null, 非数字 → PER-1079 (引用存在性由服务层再校验) */
    public static Long id(Object value, String key) {
        String text = raw(value);
        if (!OaTexts.hasText(text)) {
            return null;
        }
        Long id = OrgIdUtils.parseOrNull(text);
        if (id == null) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(fieldName(key));
        }
        return id;
    }

    /** 键 → 字段中文名 (字段字典查不到时原样出键, 供错误文案) */
    public static String fieldName(String key) {
        PersonnelFieldCatalog.FieldDef def = PersonnelFieldCatalog.field(key);
        return def == null ? key : def.name();
    }
}
