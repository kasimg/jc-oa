package com.jc.oa.settle;

/** 供应商应付/实付与余额读口常量 (ticket 06; 实际打款日核实状态文案单源)。 */
public final class SettlePayableConstants {

    /** 付款日期核实状态: 来自实际付款流水 */
    public static final String PAID_DATE_VERIFIED = "已核实";
    /** 付款日期核实状态: 历史旧单缺实际打款日 (不拿计划付款月/操作日替代) */
    public static final String PAID_DATE_UNVERIFIED = "待核实";

    private SettlePayableConstants() {
    }
}
