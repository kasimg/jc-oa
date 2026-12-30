package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollProps;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

/**
 * 薪酬写路径格式闸纯函数件 (自 Factory 拆分; 红线 16b service/support 纯静态件)。
 * DB 存在性/唯一性闸仍归各 WriteService (同 AttendanceFactory 分工口径)。
 */
public final class PayrollFormatGate {

    private PayrollFormatGate() {
    }

    /** 金额串解析闸单源 (数字串 → 非负 + NUMERIC(12,2) 列宽, 词面按传入错误码; 2~3 处同形收编) */
    public static BigDecimal requireMoney(String raw, PayrollErrorCode code) {
        BigDecimal value;
        try {
            value = new BigDecimal(OaTexts.text(OaTexts.trim(raw)));
        } catch (NumberFormatException e) {
            throw code.of(OaTexts.text(raw), PayrollConstants.AMOUNT_MAX.toPlainString());
        }
        if (value.signum() < 0 || value.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
            throw code.of(value.toPlainString(), PayrollConstants.AMOUNT_MAX.toPlainString());
        }
        return value.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** 日期串解析闸 (ISO yyyy-MM-dd; 非法 SAL-1068, 必填由请求契约 @NotBlank 承担) */
    public static LocalDate requireDate(String raw) {
        try {
            return LocalDate.parse(OaTexts.text(OaTexts.trim(raw)));
        } catch (DateTimeParseException | NullPointerException e) {
            throw PayrollErrorCode.DATE_INVALID.of(OaTexts.text(raw));
        }
    }

    /** 组方案档位闸 (刀3; 未传回落 DB 列默认, 解析为 null = 非法码 SAL-1070) */
    public static <E> int modeGate(Integer raw, E resolved, int fallback) {
        if (raw == null) {
            return fallback;
        }
        if (resolved == null) {
            throw PayrollErrorCode.GROUP_MODE_INVALID.of(OaTexts.text(raw));
        }
        return raw;
    }

    /** 组自定义月计薪天数 (未传折 props.monthWorkDays() 配置默认; 非法走金额闸词面) */
    public static BigDecimal customDays(String raw, PayrollProps props) {
        if (!OaTexts.hasText(raw)) {
            return props.monthWorkDays();
        }
        return requireMoney(raw, PayrollErrorCode.GROUP_MODE_INVALID).setScale(2, RoundingMode.HALF_UP);
    }
}
