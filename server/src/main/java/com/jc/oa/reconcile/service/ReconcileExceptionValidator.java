package com.jc.oa.reconcile.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.reconcile.ReconcileErrorCode;
import com.jc.oa.reconcile.ReconcileExceptionConstants;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;

/**
 * 跨月对账异常与待办中心入参规则闸 (ticket 10): 评估日 asOf / 查询月 month
 * (仅校验格式, 不裁掉历史未处理事项) / 类型与分类筛选归一; 非法统一 RCN-0011。
 */
@Component
public class ReconcileExceptionValidator {

    /** 评估日: 缺省当天 (约定回款日当天仍待办, 次日仍未收款才逾期) */
    public LocalDate asOf(String raw) {
        String text = OaTexts.trim(raw);
        if (text.isEmpty()) {
            return OaTime.today();
        }
        LocalDate date = OaTime.parseDate(text);
        if (date == null || date.toString().length() != text.length()) {
            throw ReconcileErrorCode.FORM_INVALID.of();
        }
        return date;
    }

    /** 查询月: 可空; 仅校验 YYYY-MM 格式 (异常中心独立于月份筛选, 历史未处理事项不随月份隐藏) */
    public String month(String raw) {
        String text = OaTexts.trim(raw);
        if (text.isEmpty()) {
            return "";
        }
        YearMonth parsed;
        try {
            parsed = YearMonth.parse(text);
        } catch (DateTimeParseException e) {
            throw ReconcileErrorCode.FORM_INVALID.of();
        }
        return parsed.toString().equals(text) ? text : invalid();
    }

    /** 类型筛选: 接受 TODO/EXCEPTION/待办/异常; 空 = 不限 */
    public String kind(String raw) {
        String text = OaTexts.trim(raw);
        if (text.isEmpty()) {
            return "";
        }
        if (ReconcileExceptionConstants.KIND_TODO.equalsIgnoreCase(text)
                || ReconcileExceptionConstants.KIND_TODO_TEXT.equals(text)) {
            return ReconcileExceptionConstants.KIND_TODO;
        }
        if (ReconcileExceptionConstants.KIND_EXCEPTION.equalsIgnoreCase(text)
                || ReconcileExceptionConstants.KIND_EXCEPTION_TEXT.equals(text)) {
            return ReconcileExceptionConstants.KIND_EXCEPTION;
        }
        throw ReconcileErrorCode.FORM_INVALID.of();
    }

    /** 分类筛选: 接受分类码或展示词; 空 = 不限; 未识别 → RCN-0011 */
    public String category(String raw) {
        String text = OaTexts.trim(raw);
        if (text.isEmpty()) {
            return "";
        }
        String code = ReconcileExceptionConstants.categoryCode(text);
        if (code.isEmpty()) {
            throw ReconcileErrorCode.FORM_INVALID.of();
        }
        return code;
    }

    /** 是否只看未关闭事项 (true/1) */
    public boolean onlyOpen(String raw) {
        String text = OaTexts.trim(raw);
        return "true".equalsIgnoreCase(text) || "1".equals(text);
    }

    public String clean(String raw) {
        return OaTexts.trim(raw);
    }

    private static String invalid() {
        throw ReconcileErrorCode.FORM_INVALID.of();
    }
}
