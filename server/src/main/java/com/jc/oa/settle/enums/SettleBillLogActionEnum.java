package com.jc.oa.settle.enums;

/**
 * settle_bill_log 留痕动作枚举 (V15; action 直存前端 act 逐字, 本枚举即值域单点)。
 * detail 一律多段复合文案 (聚合张数/拆批金额/盖章件份数…), 调用点现算, 不进枚举 ——
 * 配对收益 = 动作字面量单点 + 写入器类型收口 (传错动作编译不过)。
 */
public enum SettleBillLogActionEnum {

    /** 发起结算单 (已结算申请聚合链) */
    LAUNCH("发起结算单"),

    /** 上传材料并确认 */
    UPLOAD_CONFIRM("上传材料并确认"),

    /** 财务确认 (拆批) */
    FIN_CONFIRM("财务确认"),

    /** 财务驳回 (整单退回重传) */
    FIN_REJECT("财务驳回"),

    /** 财务审批退回 (释放申请可重发) */
    FIN_RETURN("财务审批退回"),

    /** 供应商撤回 (待财务审批窗口; 单作废, 释放申请可重发) */
    WITHDRAW("撤回结算单"),

    /** 财务审批通过 (账户发起时已绑, 审批只读) */
    FIN_APPROVE("财务审批通过"),

    /** 付款结果 (成功/失败共用, detail 区分) */
    PAY_RESULT("付款结果"),

    /** 登记付款 (分次付款部分登记; 付清腿走 PAY_RESULT) */
    PAY_REGISTER("登记付款"),

    /** 重新发起付款 */
    PAY_RETRY("重新发起付款"),

    /** 作废结算单 (未付款时财务退回并释放所挂申请) */
    VOID("作废结算单"),

    /** 冲正付款登记 (追加负数行) */
    PAY_REVERSE("冲正付款登记");

    private final String code;

    SettleBillLogActionEnum(String code) {
        this.code = code;
    }

    public String code() {
        return code;
    }
}
