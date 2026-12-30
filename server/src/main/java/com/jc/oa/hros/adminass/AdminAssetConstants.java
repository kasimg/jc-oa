package com.jc.oa.hros.adminass;

/**
 * 行政管理 (资产登记簿) 域常量 (读键 / 写权限点 / 台账桩闸值), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class AdminAssetConstants {

    // ==== 读键 (GET /api/adminasset/* 响应壳 @PolicyKey 引用) ====
    /** 资产台账分页读键 */
    public static final String KEY_ASSETS = "adminAssets";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    /** 登记/编辑/报废/领用/归还五写端点共用一个点 (照 payroll.monthly 多点共用语义) */
    public static final String EDIT_POINT = "adminasset.edit";

    // ==== 台账桩闸值 ====


    private AdminAssetConstants() {
    }
}
