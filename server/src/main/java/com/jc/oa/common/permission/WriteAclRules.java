package com.jc.oa.common.permission;

import java.util.List;
import java.util.Map;

/**
 * writeAcl 键查找 (审计覆盖刀 2026-10-31): 精确键优先, 其次 {var} 模板键逐段匹配 ——
 * 写闸与 OpLogAspect 共用同一判据。此前两处各自 containsKey, 模板键
 * {@code /api/portal/entry/{token}} 在运行时 URI 上永远查不中: 写闸靠 fail-open 放过,
 * 切面则一行不记。命中返回「策略键 + 格」, 策略键同时就是可入账的掩码 URI (token 段不落库)。
 */
public final class WriteAclRules {

    /** 命中结果: path = 策略键 (模板键原样, 即掩码后的 URI), rule = 该键的格 */
    public record Match(String path, PermissionPolicy.WriteRule rule) {
    }

    private final Map<String, PermissionPolicy.WriteRule> exact;
    private final List<String> templates;

    public WriteAclRules(Map<String, PermissionPolicy.WriteRule> writeAcl) {
        this.exact = writeAcl;
        this.templates = writeAcl.keySet().stream()
                .filter(key -> key.contains(PermissionConstants.PATH_VAR_OPEN)).toList();
    }

    /** 查无返回 null: 写闸据此 fail-closed (403), 切面据此不入账 */
    public Match findMatch(String uri) {
        PermissionPolicy.WriteRule hit = exact.get(uri);
        if (hit != null) {
            return new Match(uri, hit);
        }
        for (String template : templates) {
            if (segmentsMatch(template, uri)) {
                return new Match(template, exact.get(template));
            }
        }
        return null;
    }

    /** 逐段比对: 段数相等, 每段或字面相等, 或模板段为 {var} 形且实段非空 */
    private static boolean segmentsMatch(String template, String uri) {
        String[] tpl = template.split(PermissionConstants.PATH_SEP, -1);
        String[] real = uri.split(PermissionConstants.PATH_SEP, -1);
        if (tpl.length != real.length) {
            return false;
        }
        for (int i = 0; i < tpl.length; i++) {
            boolean variable = tpl[i].startsWith(PermissionConstants.PATH_VAR_OPEN)
                    && tpl[i].endsWith(PermissionConstants.PATH_VAR_CLOSE);
            if (variable ? real[i].isEmpty() : !tpl[i].equals(real[i])) {
                return false;
            }
        }
        return true;
    }
}
