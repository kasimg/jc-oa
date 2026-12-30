package com.jc.oa.fin;

import com.jc.oa.common.web.ErrorCode;

/**
 * 银行流水写域错误码 (FIN-xxxx, E4) —— 语义逐条照本仓前端 {@code src/data/banks.ts} 的 /bank 页写交互。
 * 业务失败一律 HTTP 200 + envelope code, 不用 4xx 表达 (全域同款)。
 *
 * <p>读侧 (costs/bankAccounts/bankFlows) 无错误码: D-fin 只读三键的缺数据一律读侧归一
 * (契约 fin.md §1), 本枚举覆盖 E4 的五个写动作 + 新增的手工录入/退款剔除两动作。</p>
 */
public enum FinErrorCode implements ErrorCode {

    /** FIN-0001 解析规则不存在 (含逻辑删、id 非数字) */
    RULE_NOT_FOUND("FIN-0001", "解析规则不存在或已删除"),

    /** FIN-0002 适用账户缺失 (V19 bank_parse_rule.bank/payer NOT NULL, 只能从 bank_account 带出) */
    ACCOUNT_NOT_FOUND("FIN-0002", "适用账户不存在 —— 账户简称要与「银行账户」里的一字不差"),

    /** FIN-0003 导入批次不存在 (批次号 = bank_pull_batch.code, uk 唯一) */
    BATCH_NOT_FOUND("FIN-0003", "导入批次不存在或已删除"),

    /** FIN-0004 批次重复处理 (V19 注释「未确认不产生流水、落表不可撤销」; 前端仅待确认行出按钮) */
    BATCH_HANDLED("FIN-0004", "该批次已处理 —— 落表或剔除之后不可重复确认"),

    /** FIN-0005 账户未配解析规则 (bank_pull_batch.rule_id NOT NULL + rule_name 快照无源) */
    RULE_MISSING("FIN-0005", "该账户还没有解析规则 —— 请先在「解析规则」页签为它配一条"),

    /** FIN-0006 流水不存在 (含逻辑删、BF-xxx 编号非数字) */
    FLOW_NOT_FOUND("FIN-0006", "流水不存在或已删除"),

    /** FIN-0007 流水已核销 (uk_bank_flow_match_live 一流水一活关系; 解除核销本单元不做) */
    FLOW_MATCHED("FIN-0007", "该流水已核销 —— 一笔支出流水最多核销一张单据"),

    /** FIN-0008 核销撞上已剔除流水 (: 剔除与核销互斥, V19 bank_flow.excluded 非 0 即清洗掉了) */
    FLOW_EXCLUDED("FIN-0008", "这笔流水已在解析流程中剔除 —— 剔除与核销互斥"),

    /** FIN-0009 剔除撞上一条已处理过的流水 (: 只有「待核销」的支出流水能被剔除, 收入/已核销/已剔除都拒) */
    FLOW_NOT_PENDING("FIN-0009", "这笔流水已经处理过了 —— 只有待核销的支出流水能被剔除"),

    /** FIN-0010 手工录入流水必填字段缺 (交易日期/对方户名/摘要/对公账户) */
    FLOW_FIELD_REQUIRED("FIN-0010", "交易日期、对方户名、摘要与对公账户为必填"),

    /** FIN-0011 流水方向不认识 (收入/支出 外) */
    DIRECTION_BAD("FIN-0011", "方向须为 收入 / 支出"),

    /** FIN-0012 手工流水金额必须大于 0 (0 元行走解析剔除) */
    AMOUNT_POSITIVE("FIN-0012", "金额必须大于 0 —— 0 元行由解析流程自动剔除，不走手工录入"),

    /** FIN-0013 交易日期格式错 */
    TRADE_DATE_FMT("FIN-0013", "交易日期格式须为 YYYY-MM-DD"),

    /** FIN-0014 核销关联单据编号必填 */
    DOC_REQUIRED("FIN-0014", "关联单据编号为必填"),

    /** FIN-0015 核销金额不是数字 */
    AMOUNT_NOT_NUM("FIN-0015", "核销金额须为数字");

    private final String code;
    private final String message;

    FinErrorCode(String code, String message) {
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
