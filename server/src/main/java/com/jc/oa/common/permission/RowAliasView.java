package com.jc.oa.common.permission;

/**
 * 行谓词接驳口 (FA2 面 6): customers 行从 Map 切 DTO 记录直出后, ⑥ 别名提取 (RowMasker) 对
 * 记录行不能再走键查 —— 行自报别名三元组 (真名/简称/代号), 提取按「Map 行走键读 / 记录行走
 * 本口」双轨取值 ({@link RowIdView} 同款先例, 面 1 起)。不上反射 (红线 H); 行内含别名材料
 * (name/short/code) 的 DTO 实现本口。取值须是掩码前的真值 (记录组件原值, 序列化层 MASK 不改组件)。
 */
public interface RowAliasView {

    /** 行真名读值 (与 Map 行的 name 键同值同形) */
    Object rowName();

    /** 行简称读值 (与 Map 行的 short 键同值同形; 空回退真名后的装配值, 语义同 Map 行) */
    Object rowShort();

    /** 行代号读值 (与 Map 行的 code 键同值同形) */
    Object rowCode();
}
