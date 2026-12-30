package com.jc.oa.common.trail;

import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailSensitivityEnum;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 留痕字段规则单源 (ticket 02): 关键字段敏感分类 (原因必填)、既有字段脱敏映射、供应商可见字段白名单。
 * 写侧校验原因与读侧动态脱敏共用同一套判定, 避免「写侧放行读侧另算」。
 */
public final class TrailFieldRules {

    /** 项目归属关键字 (key 归一化后匹配) */
    private static final List<String> PROJECT_KEY_HINTS = List.of("project", "proj");
    private static final List<String> PROJECT_LABEL_HINTS = List.of("项目");

    /** 时间归属关键字 */
    private static final List<String> TIME_KEY_HINTS = List.of("attribution", "month", "period", "startdate",
            "enddate", "starton", "endon", "issuedon", "receivedon", "occurredon", "paydate", "paymentdate",
            "bizdate", "servicedate", "settledate");
    private static final List<String> TIME_LABEL_HINTS = List.of("归属", "时间", "日期", "结算期", "开票日",
            "到账日", "打款日", "付款日", "业务日", "所属月");

    /** 金额关键字 */
    private static final List<String> AMOUNT_KEY_HINTS = List.of("amount", "total", "price", "tax", "bonus",
            "fee", "money", "cost", "balance", "salary");
    private static final List<String> AMOUNT_LABEL_HINTS = List.of("金额", "单价", "税额", "含税", "价税",
            "费用", "成本", "应付", "应收", "余额", "合计");

    /** 金额精确键 (不在上面的片段表里) */
    private static final Set<String> AMOUNT_EXACT_KEYS = Set.of("sum", "paid", "unpaid", "ar", "ap");

    /** 供应商可见变更字段白名单 (默认拒绝: 未列明字段不向门户时间线暴露) */
    private static final Set<String> SUPPLIER_SAFE_KEYS = Set.of("amount", "total", "qty", "price", "coef",
            "bonus", "month", "period", "paymonth", "payway", "payer", "remark", "note", "listprice",
            "amountedited", "priceedited", "settledate");

    private static final String KEY_AMOUNT = "amount";
    private static final String KEY_TAX = "tax";
    private static final String KEY_PRICE = "price";
    private static final String KEY_BONUS = "bonus";
    private static final String KEY_MID = "mid";
    private static final String KEY_END = "end";
    private static final String ACL_INVOICES = "invoices";
    private static final String ACL_RECEIVABLES = "receivables";
    private static final String ACL_SETTLE_APPLIES = "settleApplies";
    private static final String ACL_SETTLE_BILLS = "settleBills";

    private TrailFieldRules() {
    }

    /** 字段敏感分类 (项目归属 > 时间归属 > 金额): 用于原因必填与展示分类 */
    public static TrailSensitivityEnum sensitivity(String field, String label) {
        String key = norm(field);
        if (containsAny(key, PROJECT_KEY_HINTS) || containsAny(label, PROJECT_LABEL_HINTS)) {
            return TrailSensitivityEnum.PROJECT_ATTRIBUTION;
        }
        if (timeish(key, label)) {
            return TrailSensitivityEnum.TIME_ATTRIBUTION;
        }
        if (isAmount(field, label)) {
            return TrailSensitivityEnum.AMOUNT;
        }
        return TrailSensitivityEnum.NONE;
    }

    /** 金额类字段判定 (读侧金额脱敏独立于原因分类优先级) */
    public static boolean isAmount(String field, String label) {
        String key = norm(field);
        if (AMOUNT_EXACT_KEYS.contains(key) || containsAny(key, AMOUNT_KEY_HINTS)) {
            return true;
        }
        return containsAny(label, AMOUNT_LABEL_HINTS);
    }

    /** 值是否变化 (用于决定关键字段是否必须写原因) */
    public static boolean changed(Object before, Object after) {
        return !Objects.deepEquals(before, after);
    }

    /** 既有读键字段脱敏映射: 留痕字段 → (原读键, 原字段名); 无登记映射返回 null (沿用公开身校验) */
    public static AclTarget aclTarget(String docType, String field) {
        String key = norm(field);
        if (TrailDocTypeEnum.SALES_INVOICE.code().equals(docType)) {
            return invoiceTarget(key);
        }
        if (TrailDocTypeEnum.RECEIVABLE.code().equals(docType)
                || TrailDocTypeEnum.RECEIPT.code().equals(docType)) {
            return KEY_AMOUNT.equals(key) ? new AclTarget(ACL_RECEIVABLES, KEY_AMOUNT) : null;
        }
        if (TrailDocTypeEnum.SETTLE_APPLY.code().equals(docType)) {
            return applyTarget(key);
        }
        if (TrailDocTypeEnum.SETTLE_BILL.code().equals(docType)
                || TrailDocTypeEnum.SETTLE_PAYMENT.code().equals(docType)) {
            return billTarget(key);
        }
        return null;
    }

    /** 供应商时间线可见的字段变更白名单 */
    public static boolean supplierSafe(String field) {
        return SUPPLIER_SAFE_KEYS.contains(norm(field));
    }

    /** 原始/确认值差异 (按 key 并集, 不一致的项出 {before,after}); 非 Map 简化为整体比较 */
    public static Map<String, Object> diffOf(Object raw, Object confirmed) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (raw instanceof Map<?, ?> left && confirmed instanceof Map<?, ?> right) {
            java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
            left.keySet().forEach(k -> keys.add(String.valueOf(k)));
            right.keySet().forEach(k -> keys.add(String.valueOf(k)));
            for (String key : keys) {
                Object before = left.get(key);
                Object after = right.get(key);
                if (!Objects.deepEquals(before, after)) {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put(TrailConstants.KEY_BEFORE, before);
                    item.put(TrailConstants.KEY_AFTER, after);
                    out.put(key, item);
                }
            }
            return out;
        }
        if (!Objects.deepEquals(raw, confirmed)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put(TrailConstants.KEY_BEFORE, raw);
            item.put(TrailConstants.KEY_AFTER, confirmed);
            out.put("all", item);
        }
        return out;
    }

    private static AclTarget invoiceTarget(String key) {
        if (KEY_AMOUNT.equals(key) || "amountincl".equals(key)) {
            return new AclTarget(ACL_INVOICES, KEY_AMOUNT);
        }
        return KEY_TAX.equals(key) || "taxamount".equals(key) ? new AclTarget(ACL_INVOICES, KEY_TAX) : null;
    }

    private static AclTarget applyTarget(String key) {
        if (KEY_PRICE.equals(key) || KEY_BONUS.equals(key) || KEY_AMOUNT.equals(key)) {
            return new AclTarget(ACL_SETTLE_APPLIES, key);
        }
        return null;
    }

    private static AclTarget billTarget(String key) {
        return switch (key) {
            case KEY_AMOUNT -> new AclTarget(ACL_SETTLE_BILLS, KEY_AMOUNT);
            case KEY_BONUS -> new AclTarget(ACL_SETTLE_BILLS, KEY_BONUS);
            case KEY_MID -> new AclTarget(ACL_SETTLE_BILLS, KEY_MID);
            case KEY_END -> new AclTarget(ACL_SETTLE_BILLS, KEY_END);
            case "paidamount" -> new AclTarget(ACL_SETTLE_BILLS, "paidAmount");
            case "unpaidamount" -> new AclTarget(ACL_SETTLE_BILLS, "unpaidAmount");
            default -> null;
        };
    }

    private static boolean timeish(String key, String label) {
        return containsAny(key, TIME_KEY_HINTS) || key.endsWith("date") || key.endsWith("month")
                || key.endsWith("period") || containsAny(label, TIME_LABEL_HINTS);
    }

    private static boolean containsAny(String value, List<String> hints) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (String hint : hints) {
            if (value.contains(hint)) {
                return true;
            }
        }
        return false;
    }

    /** 键归一: 小写、去下划线/连字符/空白 (camelCase 与 snake_case 同判) */
    private static String norm(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "").replace(" ", "");
    }

    /** 既有字段脱敏目标 (原读键 + 原字段 wire 名) */
    public record AclTarget(String readKey, String field) {
    }
}
