package com.jc.oa.common.permission;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.jc.oa.common.base.OaTexts;

/**
 * 客户别名提取纯函数 (设计稿 §4.2 RowMasker 存留件): FA2 末刀起 maskMoney/maskCustomer 两路
 * 递归脱敏已随 Map 收窄链⑤⑥退役 (Jackson 新链 {@code @Masked} 承接), 本类只剩别名提取 ——
 * 生产别名源 {@link DbCustomerAliasSource} 轻查与手写 tables 的测试共用, 不依赖 Spring 与库。
 */
public final class RowMasker {

    /** 客户档案表键 —— 代号替换的别名源 (真名 → 代号; 键名契约在 BootstrapKeys) */
    public static final String CUSTOMER_TABLE = BootstrapKeys.CUSTOMERS;

    private RowMasker() {
    }

    /**
     * 别名提取 (行形状不限, FA2 面 6): customers 行直出记录形后双轨取值 —— Map 行走
     * name/short/code 键 (存量: 手写 tables), 记录行走 {@link RowAliasView} 自报。
     * 生产别名源 = {@link CustomerAliases} 轻查 (面 6 起收窄链不再从 tables 提取)。
     *
     * <p>真名 (name) 与简称 (short) 都进别名: 只换代名不换简称, 等于给真名留了侧门
     * (客户列表的简称列一样能认出是谁)。</p>
     */
    public static Map<String, String> customerAliases(Map<String, Object> tables) {
        Map<String, String> alias = new LinkedHashMap<>();
        Object rows = tables.get(CUSTOMER_TABLE);
        if (!(rows instanceof List<?> list)) {
            return alias;
        }
        for (Object row : list) {
            Object name;
            Object shortName;
            Object code;
            if (row instanceof Map<?, ?> map) {
                name = map.get(PermissionConstants.ALIAS_NAME);
                shortName = map.get(PermissionConstants.ALIAS_SHORT);
                code = map.get(PermissionConstants.ALIAS_CODE);
            } else if (row instanceof RowAliasView view) {
                name = view.rowName();
                shortName = view.rowShort();
                code = view.rowCode();
            } else {
                continue;
            }
            if (!OaTexts.hasText(OaTexts.text(code))) {
                continue;
            }
            if (name != null && !String.valueOf(name).isBlank()) {
                alias.put(String.valueOf(name), String.valueOf(code));
            }
            if (shortName != null && !String.valueOf(shortName).isBlank()) {
                alias.put(String.valueOf(shortName), String.valueOf(code));
            }
        }
        return alias;
    }
}
