package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import java.time.YearMonth;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * 自助月历 month 参数闸 (红线 I-24 规则外置): 空 = 本月 (OaTime 东八区);
 * 仅认 YYYY-MM 且月段 01~12 ({@link AttendanceConstants#RE_SELF_MONTH} 单源),
 * 非法格式 ATT-1116 (house 口径恒 200 + envelope 中文报错, 不做真 400)。
 */
@Component
public class AttendanceSelfMonthValidator {

    private static final Pattern MONTH_PARAM = Pattern.compile(AttendanceConstants.RE_SELF_MONTH);

    /** month 入参 → 年月 (空 = 本月; 非法格式 ATT-1116) */
    public YearMonth resolveMonth(String rawMonth) {
        if (!OaTexts.hasText(rawMonth)) {
            return YearMonth.from(OaTime.today());
        }
        String text = OaTexts.trim(rawMonth);
        if (!MONTH_PARAM.matcher(text).matches()) {
            throw AttendanceErrorCode.MONTH_PARAM_INVALID.of(text);
        }
        return YearMonth.parse(text);
    }
}
