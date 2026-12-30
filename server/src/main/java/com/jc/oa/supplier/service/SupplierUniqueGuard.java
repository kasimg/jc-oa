package com.jc.oa.supplier.service;

import com.jc.oa.common.web.BizException;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;

/**
 * 供应商写侧撞唯一位翻译器 —— sup_supplier.name/credit_code 两枚表级 UNIQUE
 * 不带 deleted 条件 (逻辑删档仍占位)、uk_sup_contact_phone 与 uk_sup_supplier_agreement_no
 * 两枚 partial index (空白/逻辑删不占位), 撞上时 DuplicateKeyException 冒全局 handler 回裸
 * SYS-500 + SQL 约束名, 商务看到的是数据库内部命名而不是「这家供应商名称已存在」。这里按
 * 约束名映射成人话业务码 (SUP-0001/0011/0012/0023); 其余唯一冲突 (如 sup_change_req.code 并发撞)
 * 原样重抛, 保持 SYS-500 兜底语义。只做翻译不判业务规则, 与预检 (invite 名称查重) 并存防并发窗口。
 */
public final class SupplierUniqueGuard {

    /** PG 报文退化扫描: 真栈走 ServerErrorMessage.getConstraint, 单测构造的裸 message 走这里 */
    private static final Pattern CONSTRAINT = Pattern.compile(SupplierConstants.RE_UK_CONSTRAINT);

    private SupplierUniqueGuard() {
    }

    /** 执行写动作; 撞四枚唯一位之一 → 业务码 (HTTP 200 envelope), 其余原样冒 SYS-500 */
    public static void guard(Runnable action) {
        try {
            action.run();
        } catch (DuplicateKeyException e) {
            BizException mapped = translate(e);
            if (mapped == null) {
                throw e;
            }
            throw mapped;
        }
    }

    /** 约束名 → 业务码; 识别不出返回 null (调用方原样重抛; switch 不吃 null 先判空) */
    private static BizException translate(DuplicateKeyException e) {
        String constraint = constraintOf(e);
        if (constraint == null) {
            return null;
        }
        return switch (constraint) {
            case SupplierConstants.UK_SUPPLIER_NAME -> SupplierErrorCode.NAME_EXISTS.of();
            case SupplierConstants.UK_SUPPLIER_CREDIT_CODE -> SupplierErrorCode.CREDIT_CODE_EXISTS.of();
            case SupplierConstants.UK_CONTACT_PHONE -> SupplierErrorCode.PHONE_EXISTS.of();
            case SupplierConstants.UK_AGREEMENT_NO, SupplierConstants.UK_FRAMEWORK_AGREEMENT_NO ->
                SupplierErrorCode.AGREEMENT_NO_EXISTS.of();
            case SupplierConstants.UK_BANK_ACCOUNT_NO -> SupplierErrorCode.ACCOUNT_DUP_NO.of("");
            case SupplierConstants.UK_BANK_ACCOUNT_DEFAULT -> SupplierErrorCode.ACCOUNT_DEFAULT_INVALID.of();
            case SupplierConstants.UK_FRAMEWORK_AGREEMENT_DEFAULT -> SupplierErrorCode.AGREEMENT_DEFAULT_INVALID.of();
            default -> null;
        };
    }

    /** 沿 cause 链扫约束名 (PG 驱动是 runtime 依赖不进编译期; Spring 转译后的 message 链必含 constraint "xxx") */
    private static String constraintOf(Throwable e) {
        for (Throwable c = e; c != null; c = c.getCause()) {
            if (c.getMessage() != null) {
                Matcher m = CONSTRAINT.matcher(c.getMessage());
                if (m.find()) {
                    return m.group(1);
                }
            }
        }
        return null;
    }
}
