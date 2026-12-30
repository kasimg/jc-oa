package com.jc.oa.hros.personnel.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelExcelTexts;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.time.LocalDate;

/**
 * 人事导入单元格归一 (行级失败折 PER-1083 + 中文原因, 进错误 Excel 第二列)。
 * 日期只认 yyyy-MM-dd; 性别只认 男/女 (兼容枚举码 0/1)。
 */
public final class PersonnelExcelCellUtils {

    private PersonnelExcelCellUtils() {
    }

    /** 行级错误 (文案为第二列原因; 行号由导入主流程另行记录) */
    public static BizException rowError(String message) {
        return PersonnelErrorCode.IMPORT_ROW_INVALID.of(message);
    }

    /** 整数列: 空 = null; 非整数报「xx 列须为整数」 */
    public static Integer integer(String raw, String column) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        try {
            return Integer.valueOf(OaTexts.trim(raw));
        } catch (NumberFormatException e) {
            throw rowError(String.format(PersonnelExcelTexts.MSG_INT_INVALID, column));
        }
    }

    /** 日期列: 空 = null; 只认 yyyy-MM-dd */
    public static LocalDate date(String raw, String column) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate date = OaTime.parseDate(OaTexts.trim(raw));
        if (date == null) {
            throw rowError(String.format(PersonnelExcelTexts.MSG_DATE_INVALID, column));
        }
        return date;
    }

    /** 性别列: 男/女 (兼容 1/0), 空/其他 = 行级错误 */
    public static Integer sex(String raw) {
        String value = OaTexts.trim(raw);
        if (PersonnelExcelTexts.SEX_MALE_TEXT.equals(value)
                || PersonnelExcelTexts.SEX_MALE_CODE.equals(value)) {
            return Integer.valueOf(PersonnelExcelTexts.SEX_MALE_CODE);
        }
        if (PersonnelExcelTexts.SEX_FEMALE_TEXT.equals(value)
                || PersonnelExcelTexts.SEX_FEMALE_CODE.equals(value)) {
            return Integer.valueOf(PersonnelExcelTexts.SEX_FEMALE_CODE);
        }
        throw rowError(PersonnelExcelTexts.MSG_SEX_INVALID);
    }

    /** 性别列 (更新模式): 空 = 不改, 其他同 {@link #sex(String)} */
    public static Integer sexOrNull(String raw) {
        return OaTexts.hasText(raw) ? sex(raw) : null;
    }

    /** 用工性质列: 全职/实习/兼职/劳务/其他 (兼容枚举码 0~4), 空 = null */
    public static Integer workType(String raw) {
        String value = OaTexts.trim(raw);
        if (!OaTexts.hasText(value)) {
            return null;
        }
        for (WorkTypeEnum type : WorkTypeEnum.values()) {
            if (type.text().equals(value) || String.valueOf(type.code()).equals(value)) {
                return type.code();
            }
        }
        throw rowError(PersonnelExcelTexts.MSG_WORK_TYPE_INVALID);
    }
}
