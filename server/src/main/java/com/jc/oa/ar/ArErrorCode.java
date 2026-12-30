package com.jc.oa.ar;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * AR 域错误码 (AR-0001~0005 契约 §2 逐字 + AR-0007~0014 对账票 04 增补), 业务失败一律 HTTP 200 + envelope。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达。
 */
public enum ArErrorCode implements ErrorCode {

    /** AR-0001 应收不存在或已删除 (映射行不存在复用本码的对象不存在语义, 实现报告已注明) */
    NOT_FOUND("AR-0001", "应收不存在或已删除"),

    /** AR-0002 已回款不可重复确认 (确认收款不可撤回) */
    ALREADY_RECEIVED("AR-0002", "已回款不可重复确认"),

    /** AR-0003 仅整理中可录入完成 */
    NOT_IN_ENTRY("AR-0003", "仅整理中可录入完成"),

    /** AR-0004 映射已存在 (pdf 查重; 更新侧排除自身) */
    MAP_EXISTS("AR-0004", "映射已存在"),

    /** AR-0005 表单校验失败 (必填/金额>0/客户项目存在/票种税率抵扣催收方式值域) */
    FORM_INVALID("AR-0005", "表单校验失败"),

    /** AR-0006 发号域不认识 (ArNextCodeContributor 自版发号) */
    CODE_DOMAIN_BAD("AR-0006", "未知发号域: {}"),

    /** AR-0007 销项发票号已存在 (沿用 fin_invoice 防重复校验) */
    INVOICE_DUP("AR-0007", "发票号已存在，请核对后再登记"),

    /** AR-0008 发票所选项目不属于所选客户 (每张销项发票必须且只能归属该客户的一个项目) */
    PROJECT_CUSTOMER_MISMATCH("AR-0008", "所选项目不属于该客户，发票只能归属所选客户的一个项目"),

    /** AR-0009 客户结算期不存在或不属于该发票的客户/项目 (跨客户/跨项目关联拒绝) */
    SETTLE_MISMATCH("AR-0009", "客户结算期不存在或不属于该发票的客户和项目"),

    /** AR-0010 客户结算期已关联其他发票 (同一笔结算至多关联一张有效发票, 含并发抢占) */
    SETTLE_ALREADY_LINKED("AR-0010", "所选客户结算期已关联发票，不能重复或跨票关联"),

    /** AR-0011 发票不存在或已删除 */
    INVOICE_NOT_FOUND("AR-0011", "发票不存在或已删除"),

    /** AR-0012 发票已有结算关联, 不能变更客户或项目归属 */
    INVOICE_HAS_LINKS("AR-0012", "发票已关联客户结算期，不能变更客户或项目归属"),

    /** AR-0013 保存后改票关键字段必须填写原因 */
    CORRECT_REASON_REQUIRED("AR-0013", "更正发票关键字段必须填写原因"),

    /** AR-0014 票面金额彼此不一致 (不含税金额 + 税额 ≠ 价税合计) */
    AMOUNT_MISMATCH("AR-0014", "票面金额不一致：不含税金额 + 税额 必须等于价税合计"),

    /** AR-0015 批量确认收款只能选择同一客户的应收单 */
    BATCH_CUSTOMER_MISMATCH("AR-0015", "批量确认收款只能选择同一客户的应收单"),

    /** AR-0016 所选应收单合计与本笔转账金额不一致 */
    BATCH_AMOUNT_MISMATCH("AR-0016", "所选应收单合计与本笔转账金额不一致"),

    /** AR-0017 解除关联时所选客户结算期未关联该发票 (ticket 07) */
    SETTLE_NOT_LINKED("AR-0017", "所选客户结算期未关联该发票");

    /** uk 约束名 → 业务码 (DupKeyGuard 撞号翻译: 并发重复票号 / 结算期并发抢占) */
    public static final Map<String, ErrorCode> DUP_UKS = Map.of(
            "uk_fin_invoice_no", INVOICE_DUP,
            "uk_fin_invoice_settle_link_settle", SETTLE_ALREADY_LINKED,
            "uk_fin_invoice_settle_link_invoice_settle", SETTLE_ALREADY_LINKED);

    private final String code;
    private final String message;

    ArErrorCode(String code, String message) {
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
