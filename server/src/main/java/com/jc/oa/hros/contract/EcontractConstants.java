package com.jc.oa.hros.contract;

/**
 * 电子合同域常量 (读键 / 写权限点 / 台账桩闸值), 收编散落字面量 (红线 C21)。
 * 读键名 = permission-policy.json readAcl 键 (生成器扫 @PolicyKey 单源), 改键 = 改前端契约。
 */
public final class EcontractConstants {

    // ==== 读键 (GET /api/econtract/* 响应壳 @PolicyKey 引用) ====
    /** 合同台账分页读键 */
    public static final String KEY_CONTRACTS = "econtracts";

    // ==== 写权限点 (@RequiresPoint 引用; 一期仅 admin 基线持有, PointGate admin 恒通) ====
    /** 合同登记/编辑/解除三写端点共用一个点 (照 payroll.monthly 多点共用语义) */
    public static final String EDIT_POINT = "econtract.edit";

    // 即将到期窗口天数已迁 ContractProps (oa.contract.expiring-soon-days, 与 ContractConstants 同源共用)


    private EcontractConstants() {
    }
}
