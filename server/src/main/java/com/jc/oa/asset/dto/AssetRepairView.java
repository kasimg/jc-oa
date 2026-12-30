package com.jc.oa.asset.dto;

/**
 * 维修记录行出参 (AB2 bootstrap 第四键 assetRepairs, 照前端 {@code src/data/assets.ts}
 * AssetRepairRow 逐键): 资产名**不出键** —— 前端按 assetCode 对台账现查 (不落副本);
 * 附件 files 不出键 (前端无展示面); fee 经 outNum 出 number, null = 未登记。
 */
public record AssetRepairView(Long id, String assetCode, String sentOn, String vendor,
        Object fee, String state, String doneOn, String note, String srcInst) {
}
