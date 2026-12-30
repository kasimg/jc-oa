package com.jc.oa.hros.approval.enums;

/**
 * 审批单据类型 (hros_approval_form.form_type)。
 * 码值对齐原站审批类型字典 (type_list 实采, recon/specs/approval.md §2.8〔人101〕:
 * 人事套件 1=录用, 2=转正申请, 3=离职申请, 4=调岗; 考勤 9=请假, 10=外出, 11=出差, 12=加班,
 * 13=打卡补卡, 30=调班, 32=销假) (V145 扩四型)。
 * 一期考勤只落三型; 全部类型名以企微为准 (V278 六改名: 2/3/10/13/40/43, 库行同名同步)。
 * 11 出差与其余 20+ 型后置。P2 起收编人事套件四型 (V143):
 * 沙箱口径「纯展示不闸」—— 人事单据挂 approval_form_id 只读展示, 审批通过不回写人事状态
 * (有意偏离原站「通过后自动生效」, 已在 V143 迁移注与 handoff 登记)。
 * 表单配置化 (模板/字段设计器) 一期不做, 内置枚举即单源。
 */
public enum ApprovalTypeEnum implements ApprovalCodedEnum {

    HIRE(1, "录用", false),
    FORMAL(2, "转正申请", false),
    RESIGN(3, "离职申请", false),
    /** 常量短名避开 AssetKindEnum.TRANSFER(3, 调拨) 全域对账歧义 (照 TransferTaskTypeEnum.REASSIGN 先例) */
    TRANSFER_JOB(4, "调岗", false),
    LEAVE(9, "请假", true),
    TRIP(10, "外出", false),
    /** V145 扩型 (码位对齐原站 type_list); 常量短名 BUSINESS_TRIP 避让 TRIP(10) */
    BUSINESS_TRIP(11, "出差", true),
    OVERTIME(12, "加班", true),
    PATCH_CARD(13, "打卡补卡", false),
    /** 常量短名 SHIFT_EXCHANGE 避让全局枚举对账歧义 (照 TRANSFER_JOB 先例) */
    SHIFT_EXCHANGE(30, "调班", false),
    CANCEL_LEAVE(32, "销假", true),
    /** V159 薪酬三型 (码位对齐原站 type_list 100 段); 定薪/调薪由薪酬入口按有无档案折型 */
    SALARY_HIRE(100, "入职定薪", false),
    SALARY_ADJUST(101, "薪资调整", false),
    SALARY_PAY(103, "薪资发放", false),

    /**
     * V168 资产五型 (自研码段 40~44, 原站 type_list 无此段): 审批中心直发, ext 载荷
     * (asset 必带 + 各型业务字段, 键名对齐 flow 表单快照), 通过经 asset 域
     * AssetApprovalWriteBackNotifier 落资产流转 (rejected 零副作用 —— 与 flow 钩子
     * 「approved-only seed」语义平移一致)。
     */
    ASSET_ISSUE(40, "物品领用", false),
    ASSET_LOAN(41, "资产租借", false),
    ASSET_RETURN(42, "资产归还", false),
    ASSET_REPAIR(43, "物品维修", false),
    ASSET_SCRAP(44, "资产报废", false);

    private final int code;
    private final String text;
    /** 结束日期是否必填: 请假/加班/出差/销假要起止, 外出止日可空 (= 单日); 打卡补卡/调班不消费 */
    private final boolean endDateRequired;

    ApprovalTypeEnum(int code, String text, boolean endDateRequired) {
        this.code = code;
        this.text = text;
        this.endDateRequired = endDateRequired;
    }

    @Override
    public int code() {
        return code;
    }

    @Override
    public String text() {
        return text;
    }

    public boolean endDateRequired() {
        return endDateRequired;
    }

    /** 码 → 枚举 (可空语义: null / 未登记码 → null, 调用方折 TYPE_INVALID) */
    public static ApprovalTypeEnum ofCode(Integer code) {
        return ApprovalCodedEnum.ofCode(ApprovalTypeEnum.class, code);
    }

    /** 码 → 文案 (DB CHECK 已限定值域, 未登记码兜空串不炸展示) */
    public static String textOf(Integer code) {
        return ApprovalCodedEnum.textOf(ApprovalTypeEnum.class, code);
    }
}
