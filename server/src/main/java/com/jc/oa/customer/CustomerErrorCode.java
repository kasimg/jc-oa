package com.jc.oa.customer;

import com.jc.oa.common.web.ErrorCode;

/**
 * 客户域错误码 (CUS-xxxx) —— 语义逐条照抄前端 CustomerDrawer 的提示文案 (契约 §2)。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 */
public enum CustomerErrorCode implements ErrorCode {

    /** CUS-0001 名称或代号重复 (BR-CUS-1/7 全局唯一) */
    DUPLICATE("CUS-0001", "客户名称或代号已存在 —— 两者全局唯一"),

    /** CUS-0002 客户不存在 (含逻辑删) */
    NOT_FOUND("CUS-0002", "客户不存在或已删除"),

    /** CUS-0003 开票行成组校验失败 (填了任一项则抬头 + 税号齐全) */
    INVOICE_INCOMPLETE("CUS-0003", "开票信息可留空，填了就要「发票抬头 + 纳税人识别号」齐全"),

    /** CUS-0004 合同不存在 (含逻辑删、id 非数字) */
    CONTRACT_NOT_FOUND("CUS-0004", "合同不存在或已删除"),

    /**
     * CUS-0005 合同编号重复 (V21 uk_cus_contract_no 全局唯一)。真实文案在唯一抛出点
     * {@code ContractWriteService.assertNoUnique} 带编号「合同编号 {no} 已经存在」(逐字照 SRC
     * ContractForm, 与前端 mock 轨同源); 本兜底 message 仅防未带 message 的误用。
     */
    CONTRACT_NO_EXISTS("CUS-0005", "合同编号 {} 已经存在"),

    /**
     * CUS-0006 合同金额非法 (V21 ck_cus_contract_amount 定死 amount &gt; 0)。
     * 前端表单允许金额留空 (toAmt 折成 "0"), 该路径在 mock 轨能过、落库必炸 CHECK,
     * 故服务端把它升格成业务错误; 已登记状态板「待追认」(要允许 0 需新 migration 放 CHECK)。
     */
    CONTRACT_AMOUNT_INVALID("CUS-0006", "合同金额须是大于 0 的数字 —— 框架协议也要填预估合同额"),

    /** CUS-0007 合同日期格式非法 (前端一律 YYYY-MM-DD, 空串 = 未填) */
    CONTRACT_DATE_INVALID("CUS-0007", "日期格式须为 YYYY-MM-DD (留空表示未填)"),

    /** CUS-0008 客户状态值不认识 (启用/停用 外) */
    STATUS_INVALID("CUS-0008", "状态只能是 启用 / 停用"),

    /** CUS-0009 合同数值列非数字 (label=列名, 契约校验共用) */
    CONTRACT_FIELD_NUM("CUS-0009", "{}须为数字"),

    /** CUS-0010 合同数组列不是数组 (label=列名, 契约校验共用) */
    CONTRACT_FIELD_LIST("CUS-0010", "{}须为数组"),

    /** CUS-0011 商务负责人必填 (必填与展示统一 B1, 2026-10-19: 仅 create 拦, 编辑可清空不拦 —— Q13=B
     * 供商务离职交接; 文案照项目侧 PRJ-0017 同一句) */
    BIZ_OWNER_REQUIRED("CUS-0011", "商务负责人必填，至少选一位"),

    /**
     * CUS-0012 开票行格式校验失败 (税号 18 位统一社会信用代码 / 银行账号 9-25 位数字 / 开票电话 5-20 位)。
     * 空值放行 (必填归 CUS-0003), 且只复查改动过的行 —— 后端是绕过 UI 的兜底闸, 正则与前端
     * validators (web/app 的 isUscc/isAcctNo/isInvoiceTel) 同一口径, SUP-0018 同款手法。
     */
    INVOICE_FORMAT("CUS-0012", "开票信息格式不对：税号须为 18 位统一社会信用代码，银行账号须为 9-25 位数字，开票电话须为 5-20 位数字或横线"),

    /** CUS-0013 合同税率越界 (百分数存法 0~100; V224 ck_cus_contract_tax_rate 同闸) */
    CONTRACT_TAX_RATE_RANGE("CUS-0013", "税率要在 0~100 之间"),

    /** CUS-0014 客户有在途删除申请: 主档+子表全部写操作锁 (V327 主数据删除) */
    DELETE_PENDING("CUS-0014", "该客户有在途删除申请，暂不可操作"),

    /** CUS-0015 客户删除前置状态: 须先停用 (V327) */
    DELETE_STATUS("CUS-0015", "客户须先停用才能申请删除"),

    /** CUS-0016 客户存在未完结业务引用不能删除 ({} = 类别/条数/示例编号) */
    DELETE_REFERENCED("CUS-0016", "客户存在未完结业务引用，不能删除：{}"),

    /** CUS-0017 删除原因为必填 (V327) */
    DELETE_REASON_REQUIRED("CUS-0017", "删除原因为必填"),

    /** CUS-0018 删除原因超长 (列宽 500) */
    DELETE_REASON_TOO_LONG("CUS-0018", "删除原因最长 {} 字"),

    /** CUS-0019 客户页签不合法 (缺 tab 或值域外; ADR 0027 工单 03) */
    TAB_INVALID("CUS-0019", "客户页签不合法"),

    /** CUS-0020 无权查看该页签 (未持对应 act:customer.tab.<签> 权限点) */
    TAB_FORBIDDEN("CUS-0020", "无权查看该页签"),

    /** CUS-0021 合同页签参数不合法 (GET /api/contractTabs?tab=owner|all) */
    CONTRACT_TAB_INVALID("CUS-0021", "合同页签参数不合法"),

    /** CUS-0022 无权查看该合同页签 (缺少对应 act:contract.tab.* 权限点) */
    CONTRACT_TAB_FORBIDDEN("CUS-0022", "无权查看该合同页签");

    private final String code;
    private final String message;

    CustomerErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
