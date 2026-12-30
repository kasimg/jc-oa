package com.jc.oa.common.permission;

import java.util.Map;

/**
 * 客户真名 → 代号别名源 (PR4-4.2): MASK 态值降级时 {@link MaskingValueSerializer} 查它换代号。
 *
 * <p>对应老链 {@link RowMasker#customerAliases} 的提取语义 (name 与 short 都进别名, 只换代号
 * 不换简称等于给真名留侧门)。FA2 面 6 起**全站唯一别名源**: 具名单端点路径与 bootstrap 聚合
 * 路径的收窄链都从这里取 (收窄前 tables 提取随 customers 行直出记录形一并退役) —— 由实现方查
 * customers 全量行提取 (行数少, 每次轻查; 出现热点再上缓存, 不预优化)。「删键之前读别名」的
 * 时序戒律由轻查与收窄无涉天然满足。</p>
 */
@FunctionalInterface
public interface CustomerAliases {

    /** 真名/简称 → 代号; 实现不得返回 null */
    Map<String, String> current();
}
