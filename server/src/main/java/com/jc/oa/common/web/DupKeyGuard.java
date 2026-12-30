package com.jc.oa.common.web;

import com.jc.oa.common.base.OaConstants;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.dao.DuplicateKeyException;

/**
 * uk 撞号翻译器 —— 应用层查重 (发号 while 循环 / findByKey) 与落库之间的并发窗口里,
 * DuplicateKeyException 冒全局 handler 回裸 SYS-500 + SQL 约束名, 业务看到的是数据库
 * 内部命名而不是人话。按约束名映射成业务码 (supplier SupplierUniqueGuard 先例推广, FX4);
 * 识别不出约束名或映射表没有的约束原样重抛, 保持 SYS-500 兜底语义。只做翻译不判业务规则,
 * 与预检查重并存。各域映射表挂在域 ErrorCode 枚举的 DUP_UKS (约束名与码同点定义)。
 */
public final class DupKeyGuard {

    /** PG 报文退化扫描: 真栈走 ServerErrorMessage.getConstraint, 单测构造的裸 message 走这里 */
    private static final Pattern CONSTRAINT = Pattern.compile(OaConstants.RE_UK_CONSTRAINT);

    private DupKeyGuard() {
    }

    /** 执行写动作; 撞映射表内的唯一位 → 业务码 (HTTP 200 envelope), 其余原样冒 SYS-500 */
    public static void guard(Runnable action, Map<String, ErrorCode> uks) {
        try {
            action.run();
        } catch (DuplicateKeyException e) {
            BizException mapped = translate(e, uks);
            if (mapped == null) {
                throw e;
            }
            throw mapped;
        }
    }

    /** 约束名 → 业务码; 映射表没有返回 null (调用方原样重抛) */
    private static BizException translate(DuplicateKeyException e, Map<String, ErrorCode> uks) {
        String constraint = constraintOf(e);
        ErrorCode code = constraint == null ? null : uks.get(constraint);
        return code == null ? null : new BizException(code);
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
