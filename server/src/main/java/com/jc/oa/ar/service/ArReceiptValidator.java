package com.jc.oa.ar.service;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * 客户回款确认规则闸 (reconcile ticket 05): 实际到账日必填、批量选择同客户待收应收单、
 * 选中合计核对本笔转账金额、已收拒绝; 读侧日期/月份范围归一。失败抛域码, 服务只编排落库。
 */
@Component
public class ArReceiptValidator {

    /** 规范化后的回款日期范围 (空=不限) */
    public record DateRange(LocalDate from, LocalDate to) {
    }

    /** 实际到账日必填且为合法日期 (不再默认操作当天) */
    public LocalDate requireReceivedOn(String raw) {
        LocalDate date = ArMapping.dateValue(raw);
        if (date == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return date;
    }

    /** 单笔确认: 已回款不可重复确认 (AR-0002) */
    public void requireUnpaid(FinReceivableEntity row) {
        if (Integer.valueOf(ArConstants.REC_STATUS_PAID).equals(row.getStatus())) {
            throw ArErrorCode.ALREADY_RECEIVED.of();
        }
    }

    /** 批量选择: 非空、无空白单号、不可重复选择同一应收单 */
    public List<String> requireBatchIds(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String item : raw) {
            String code = OaTexts.trim(item);
            if (code.isEmpty() || !seen.add(code)) {
                throw ArErrorCode.FORM_INVALID.of();
            }
            out.add(code);
        }
        return out;
    }

    /** 本笔转账金额必填且大于 0 */
    public BigDecimal requireTransferAmount(BigDecimal raw) {
        BigDecimal value = OaMoneyUtils.cents(raw);
        if (raw == null || value.signum() <= 0) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    /** 锁后校验: 选中单号全部存在 */
    public void requireBatchRows(List<FinReceivableEntity> rows, List<String> codes) {
        if (rows.size() != codes.size()) {
            throw ArErrorCode.NOT_FOUND.of();
        }
    }

    /** 批量确认只允许同一客户的应收单 */
    public void requireSameCustomer(List<FinReceivableEntity> rows) {
        Long customerId = rows.isEmpty() ? null : rows.get(0).getCustomerId();
        for (FinReceivableEntity row : rows) {
            if (!Objects.equals(customerId, row.getCustomerId())) {
                throw ArErrorCode.BATCH_CUSTOMER_MISMATCH.of();
            }
        }
    }

    /** 批量中任一应收单已回款则整批拒绝 (已收单不可再次确认) */
    public void requireAllUnpaid(List<FinReceivableEntity> rows) {
        for (FinReceivableEntity row : rows) {
            requireUnpaid(row);
        }
    }

    /** 选中各单含税金额合计 (到分相加) */
    public BigDecimal sumAmount(List<FinReceivableEntity> rows) {
        BigDecimal total = BigDecimal.ZERO;
        for (FinReceivableEntity row : rows) {
            total = total.add(OaMoneyUtils.cents(row.getAmount()));
        }
        return OaMoneyUtils.cents(total);
    }

    /** 选中各单合计必须等于本笔转账金额 (核对到分) */
    public void requireTransferMatches(List<FinReceivableEntity> rows, BigDecimal transferAmount) {
        if (sumAmount(rows).compareTo(OaMoneyUtils.cents(transferAmount)) != 0) {
            throw ArErrorCode.BATCH_AMOUNT_MISMATCH.of();
        }
    }

    /** 读侧范围: from/to 日期与 month (YYYY-MM) 交集; 非法格式或倒挂 → AR-0005 */
    public DateRange range(String from, String to, String month) {
        DateRange base = new DateRange(optionalDate(from), optionalDate(to));
        return OaTexts.hasText(month) ? intersect(base, parseMonth(month)) : requireOrdered(base);
    }

    private static DateRange intersect(DateRange base, YearMonth ym) {
        return requireOrdered(new DateRange(maxDay(base.from(), ym.atDay(1)),
                minDay(base.to(), ym.atEndOfMonth())));
    }

    private static DateRange requireOrdered(DateRange range) {
        if (range.from() != null && range.to() != null && range.from().isAfter(range.to())) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return range;
    }

    private static LocalDate maxDay(LocalDate left, LocalDate right) {
        return left == null || left.isBefore(right) ? right : left;
    }

    private static LocalDate minDay(LocalDate left, LocalDate right) {
        return left == null || left.isAfter(right) ? right : left;
    }

    private static LocalDate optionalDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        LocalDate date = ArMapping.dateValue(raw);
        if (date == null) {
            throw ArErrorCode.FORM_INVALID.of();
        }
        return date;
    }

    private static YearMonth parseMonth(String raw) {
        try {
            return YearMonth.parse(OaTexts.trim(raw));
        } catch (DateTimeParseException e) {
            throw ArErrorCode.FORM_INVALID.of();
        }
    }
}
