package com.jc.oa.hros.payroll.notify;

/**
 * 工资条通知 (发放 / 解封): 模板 key / 变量名 / 变量界面标签与示例 (与 V190/V293 迁移逐字对应)。
 * 直投时代的 SLIP_MSG_TITLE/BODY 拼装常量随收编退役。
 */
public final class PayrollNotifyConstants {

    /** 工资条发放 → 批行员工 × 已绑定账号桥 */
    public static final String TPL_PAYSLIP_SEND = "payslip_send";

    /** 计薪解封 (工资条已发送月份取消确认) → 相关已发送批行员工 (V293, D21) */
    public static final String TPL_PAYSLIP_UNSEAL = "payslip_unseal";

    /** 变量名 (英文; 前端显示 LABEL_*) */
    public static final String VAR_YEAR = "year";
    public static final String VAR_MONTH = "month";

    /** 变量界面标签 */
    public static final String LABEL_YEAR = "工资年份";
    public static final String LABEL_MONTH = "工资月份";

    /** 变量示例 (前端编辑/预览用) */
    public static final String SAMPLE_YEAR = "2026";
    public static final String SAMPLE_MONTH = "10";

    private PayrollNotifyConstants() {
    }
}
