package com.jc.oa.asset.enums;

import com.jc.oa.asset.AssetConstants;

/**
 * 资产导入 CSV 列定位枚举 (顺序 = 前端 C 常量; 「使用项目」本仓存项目 code,
 * 表里写项目名或 code 都认)。原 COLS String[][] 收编。
 * AS2 折旧下线: 计提折旧/使用年限/残值率/起提月四列退役; 价格列兼容旧「原值」表头。
 * AS6 只建不覆盖: 「保修至」列退役 (旧模板多余列忽略, 不借壳给「到期时间」),
 * 「是否租赁」「到期时间」两列顶上 (到期一格落 lease_to/use_to 哪列由是否租赁定)。
 * 2026-10-21 导入接持有人: 「当前持有人」「起提日期」两列从只导出升级为可导入
 * (持有人非空 ⇒ 落库同事务补记一条领用日志), 「状态」列仍只导出不导入。
 * 2026-11-02 改名 (只改词面, 键/列/逻辑不动): org「公司」→「使用部门」, dept「使用部门」→「使用区域」。
 * 旧表头**不再认** (用户裁: 只要当前版本) —— 旧名「公司/子公司/所属公司」与旧「使用部门」(dept 义) 一律不列为别名:
 * 新主名「使用部门」若留给 dept 作旧名会与 org 主名撞车, 旧文件导入时「公司」列对不上报必填、旧「使用部门」列
 * 被当 org 查字典报不在字典 —— 都是明报错不静默。
 */
public enum AssetColumnEnum {

    ID(AssetConstants.ID, "资产编号", "编号"),
    ORG(AssetConstants.ORG, "使用部门"),
    NAME(AssetConstants.NAME, "名称", "资产名称"),
    CAT(AssetConstants.CAT, "类别", "资产类别"),
    MODEL(AssetConstants.MODEL, "型号"),
    SN(AssetConstants.SN, "序列号SN", "序列号", "SN"),
    BUY_ON(AssetConstants.BUY_ON, "购入日期", "购入时间", "购置日期"),
    PRICE(AssetConstants.PRICE, "价格", "原值", "金额", "purchase"),
    LEASE(AssetConstants.LEASE, "是否租赁", "租赁与购买", "取得方式"),
    CONSUMABLE(AssetConstants.CONSUMABLE, "是否易耗品"),
    IS_PUBLIC(AssetConstants.IS_PUBLIC, "是否公共"),
    DUE(AssetConstants.DUE, "到期时间", "租赁到期时间", "使用到期时间", "到期日"),
    PLACE(AssetConstants.PLACE, "存放地", "存放位置", "位置"),
    DEPT(AssetConstants.DEPT, "使用区域"),
    PROJECT(AssetConstants.PROJECT, "使用项目", "项目"),
    NOTE(AssetConstants.NOTE, "备注"),
    HOLDER(AssetConstants.HOLDER, AssetConstants.LABEL_HOLDER),
    FIRST_ON(AssetConstants.FIRST_ON, AssetConstants.LABEL_FIRST_ON, "起用日期");

    private final String key;
    private final String[] aliases;

    AssetColumnEnum(String key, String... aliases) {
        this.key = key;
        this.aliases = aliases;
    }

    /** 出键 (CSV 定位 / 修补 JSON 键名共用) */
    public String key() {
        return key;
    }

    /** 表头别名组 (首元素即主名) */
    public String[] aliases() {
        return aliases;
    }

    /** 键 → 表头主名 (预览明细「字段：值」人话化单源; 键不认识回原键裸出, 导出/导入词表与本枚举同源) */
    public static String labelFor(String key) {
        if (AssetConstants.LEASE_TO.equals(key)) {
            return AssetConstants.LABEL_LEASE_TO;
        }
        if (AssetConstants.USE_TO.equals(key)) {
            return AssetConstants.LABEL_USE_TO;
        }
        for (AssetColumnEnum col : values()) {
            if (col.key.equals(key)) {
                return col.aliases[0];
            }
        }
        return key;
    }

    /** 台账 18 列主名 (17 可填列 + 只读一列「状态」; 导出/模板表头与前端 LEDGER_CSV_ALL_COLS 同序。
     *  2026-10-21: 当前持有人/起提日期从只导出升级为可导入 (补记领用), 状态列仍只导出) */
    public static String[] ledgerHeaders() {
        String[] out = new String[values().length + 1];
        int i = 0;
        for (AssetColumnEnum col : values()) {
            out[i++] = col.aliases[0];
        }
        out[i] = AssetConstants.LABEL_STATUS;
        return out;
    }
}
