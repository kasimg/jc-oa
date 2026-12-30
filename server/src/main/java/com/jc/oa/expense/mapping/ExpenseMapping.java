package com.jc.oa.expense.mapping;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.expense.ExpenseConstants;
import com.jc.oa.expense.entity.ExpenseEntity;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 费用域纯映射单源: 类别/凭证/动作词面、金额两位字符串、单号生成、留痕前后快照、月份合法性。
 */
public final class ExpenseMapping {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final char[] CODE_CHARS = ExpenseConstants.CODE_CHARS.toCharArray();

    private ExpenseMapping() {
    }

    /** 类别码 → 展示词 (未知码回空串) */
    public static String kindText(String code) {
        if (ExpenseConstants.KIND_PROJECT.equals(code)) {
            return ExpenseConstants.KIND_PROJECT_TEXT;
        }
        if (ExpenseConstants.KIND_PENDING.equals(code)) {
            return ExpenseConstants.KIND_PENDING_TEXT;
        }
        return ExpenseConstants.KIND_PUBLIC.equals(code) ? ExpenseConstants.KIND_PUBLIC_TEXT : "";
    }

    /** 类别入参归一: 接受码或展示词; 非法 → "" */
    public static String kindCode(String raw) {
        String value = OaTexts.trim(raw);
        if (ExpenseConstants.KIND_PROJECT.equals(value) || ExpenseConstants.KIND_PROJECT_TEXT.equals(value)) {
            return ExpenseConstants.KIND_PROJECT;
        }
        if (ExpenseConstants.KIND_PENDING.equals(value) || ExpenseConstants.KIND_PENDING_TEXT.equals(value)) {
            return ExpenseConstants.KIND_PENDING;
        }
        if (ExpenseConstants.KIND_PUBLIC.equals(value) || ExpenseConstants.KIND_PUBLIC_TEXT.equals(value)) {
            return ExpenseConstants.KIND_PUBLIC;
        }
        return "";
    }

    /** 凭证类型 → 展示词 */
    public static String voucherTypeText(String type) {
        if (ExpenseConstants.VOUCHER_INVOICE.equals(type)) {
            return ExpenseConstants.VOUCHER_INVOICE_TEXT;
        }
        if (ExpenseConstants.VOUCHER_REIM.equals(type)) {
            return ExpenseConstants.VOUCHER_REIM_TEXT;
        }
        if (ExpenseConstants.VOUCHER_BANK_FLOW.equals(type)) {
            return ExpenseConstants.VOUCHER_BANK_FLOW_TEXT;
        }
        return ExpenseConstants.VOUCHER_OTHER_TEXT;
    }

    /** 留痕动作码 → 展示词 */
    public static String actionText(String action) {
        return switch (OaTexts.text(action)) {
            case ExpenseConstants.ACTION_CREATE -> "登记费用";
            case ExpenseConstants.ACTION_CORRECT -> "费用更正";
            case ExpenseConstants.ACTION_REFUND -> "费用退款";
            case ExpenseConstants.ACTION_ATTRIBUTE -> "归属调整";
            case ExpenseConstants.ACTION_PAY -> "实际收付登记";
            case ExpenseConstants.ACTION_LINK -> "关联凭证";
            default -> OaTexts.text(action);
        };
    }

    /** 金额入账到分字符串 (null → 空串) */
    public static String money(BigDecimal value) {
        return value == null ? "" : OaMoneyUtils.moneyText(value);
    }

    /** 日期直出 yyyy-MM-dd (空 → 空串) */
    public static String date(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    /** 时间直出 yyyy-MM-dd HH:mm:ss (空 → 空串) */
    public static String dateTime(LocalDateTime value) {
        return value == null ? "" : OaTime.DATE_TIME.format(value);
    }

    /** 费用归属月 yyyy-MM 合法性 */
    public static boolean validMonth(String value) {
        return value != null && value.matches("[0-9]{4}-(0[1-9]|1[0-2])");
    }

    /** 日期 → 归属月 yyyy-MM (空 → 空串) */
    public static String monthOf(LocalDate date) {
        return date == null ? "" : OaTime.MONTH.format(date);
    }

    /** 生成费用单号 FY+8 位 [A-Z0-9], 调用侧查重重试 */
    public static String genCode() {
        StringBuilder sb = new StringBuilder(ExpenseConstants.CODE_PREFIX.length() + 8);
        sb.append(ExpenseConstants.CODE_PREFIX);
        for (int i = 0; i < 8; i++) {
            sb.append(CODE_CHARS[RANDOM.nextInt(CODE_CHARS.length)]);
        }
        return sb.toString();
    }

    /** 留痕前后快照 (字段稳定, 金额十进制字符串, 归属项目/月份完整保留) */
    public static Map<String, Object> snapshot(ExpenseEntity e) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(ExpenseConstants.SNAP_KIND, OaTexts.text(e.getKind()));
        out.put("kindText", kindText(e.getKind()));
        out.put(ExpenseConstants.SNAP_PROJECT, OaTexts.text(e.getProjectCode()));
        out.put(ExpenseConstants.SNAP_PROJECT_NAME, OaTexts.text(e.getProjectName()));
        out.put(ExpenseConstants.SNAP_MONTH, OaTexts.text(e.getAttributionMonth()));
        out.put(ExpenseConstants.SNAP_OCCURRED, date(e.getOccurredOn()));
        out.put(ExpenseConstants.SNAP_AMOUNT, money(e.getAmount()));
        out.put(ExpenseConstants.SNAP_CATEGORY, OaTexts.text(e.getCategory()));
        out.put(ExpenseConstants.SNAP_PAYEE, OaTexts.text(e.getPayee()));
        out.put(ExpenseConstants.SNAP_REMARK, OaTexts.text(e.getRemark()));
        out.put(ExpenseConstants.SNAP_PAID_ON, date(e.getPaidOn()));
        out.put(ExpenseConstants.SNAP_PAID_AMOUNT, money(e.getPaidAmount()));
        out.put("version", e.getVersion() == null ? 1 : e.getVersion());
        return out;
    }
}
