package com.jc.oa;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OPT-B3 DB 规则反向断言集 — 把本仓 CHECK/唯一约束逐条写成「故意做不该成的事」
 * (对照 SRC tests/db/assert.sql 10 条 + assert_v8_v14.sql 16 条的台账形态)。
 * 全部裸 SQL 直打 DB (绕开应用层查重), 且不只判「抛错」—— root cause 消息必须点名
 * 目标约束, 证明拦住它的是那条约束本身而不是任何别的错误。
 * 覆盖: 结算链 4 条 (明细类型×单位唯一 / 一申请只并一单 / 拆批和=总额 / 供应商×打款公司×月唯一+补结算豁免)
 * + 退役付款许可表清理 + 银行财务 4 条 (一笔流水只一条有效核销+作废后可再核销 / 税率区间 / 应收与报销金额为正)
 * + 主数据 5 条 (项目状态枚举 / 合同额为正 / 供应商税点与团队类型枚举 / 成本挂点键枚举 / 日报一日一条)。
 * 不测清单 (落稿备注详述): 「未到已结算不得并单」「材料齐自动推进」在本仓无 DB 承载
 * (全 schema 仅 V2 一条外键、零触发器, 两条都是服务层规则, SettleBillFlowTest 正反例
 * 已钉死); 其余约束不重复覆盖。
 */
@Tag("release-boundary") public class DbRuleGuardTest extends OaIntegrationTest {

    /** 测试专用哨兵 id 段: 真实业务 id 为自增小值, 970000+ 不与之相撞 */
    private static final long SENT = 970000;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanSentinelRows() {
        jdbc.update("DELETE FROM settle_apply_line WHERE apply_id BETWEEN ? AND ?", SENT, SENT + 999);
        jdbc.update("DELETE FROM settle_bill_apply WHERE bill_id BETWEEN ? AND ? OR apply_id BETWEEN ? AND ?",
                SENT, SENT + 999, SENT, SENT + 999);
        jdbc.update("DELETE FROM settle_bill WHERE supplier_id BETWEEN ? AND ?", SENT, SENT + 999);
        jdbc.update("DELETE FROM bank_flow_match WHERE flow_id BETWEEN ? AND ?", SENT, SENT + 999);
        jdbc.update("DELETE FROM fin_invoice WHERE invoice_no LIKE 'DBG%'");
        jdbc.update("DELETE FROM fin_receivable WHERE code LIKE 'DBG%'");
        jdbc.update("DELETE FROM reim_reimbursement WHERE code LIKE 'DBG%'");
        jdbc.update("DELETE FROM prj_project WHERE code LIKE 'DBG%'");
        jdbc.update("DELETE FROM cus_contract WHERE no LIKE 'DBG%'");
        jdbc.update("DELETE FROM sup_supplier WHERE name LIKE 'DBG%'");
        jdbc.update("DELETE FROM cost_hook WHERE hook_key NOT IN ('settle', 'salary')");
        jdbc.update("DELETE FROM daily_report WHERE project_id BETWEEN ? AND ?", SENT, SENT + 999);
        // 前序同 fork 测试可能插入显式 id 供应商未复位序列, 补复位避免自增撞主键
        resetSequence("sup_supplier");
    }

    // ---------- 结算链 ----------

    /** BR-STL-1 (V297 换键): 同申请内 二级组合行 id 唯一; 逻辑删行释放占位 (partial index) */
    @Test
    void applyLineTypeUnitUniqueAmongLiveRows() {
        insertApplyLine(SENT + 1, "短视频分类", "条", 701L, false);
        assertThatThrownBy(() -> insertApplyLine(SENT + 1, "短视频分类", "条", 701L, false))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_settle_apply_line");
        // 行 id 参与键: 同类型不同组合行不撞 (不跨组合合并)
        assertThatCode(() -> insertApplyLine(SENT + 1, "短视频分类", "条", 702L, false)).doesNotThrowAnyException();
        jdbc.update("UPDATE settle_apply_line SET deleted = TRUE WHERE apply_id = ? AND combination_row_id = ?",
                SENT + 1, 701L);
        // 逻辑删后同键可重插 (换版重提场景), 且删行之间不互撞
        assertThatCode(() -> insertApplyLine(SENT + 1, "短视频分类", "条", 701L, false)).doesNotThrowAnyException();
        assertThatCode(() -> insertApplyLine(SENT + 1, "短视频分类", "条", 701L, true)).doesNotThrowAnyException();
        assertThatThrownBy(() -> insertApplyLine(SENT + 1, "短视频分类", "条", 701L, false))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_settle_apply_line");
    }

    /** 一申请只并一单 (settle_bill_apply 注释「仅已结算可并入, 一申请只并一单」的 DB 承载半边) */
    @Test
    void applyLinksToExactlyOneBill() {
        linkBillApply(SENT + 11, SENT + 12);
        // 换一张单并同一个申请 → 拒 (并单前置「仅已结算」是服务层规则, 见类注不测)
        assertThatThrownBy(() -> linkBillApply(SENT + 13, SENT + 12))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_settle_bill_apply_apply");
        // 同单并另一申请 → 放 (一单可聚合多申请)
        assertThatCode(() -> linkBillApply(SENT + 11, SENT + 14)).doesNotThrowAnyException();
    }

    /** 拆批和必等于总额 (SRC assert.sql ⑦): 插与改两侧都拦, 恰好相等放行 */
    @Test
    void billBatchSplitMustSumToAmount() {
        insertBill("DBG-SB-OK", SENT + 21, "2099-01", false, 100, 40, 60);
        assertThatThrownBy(() -> insertBill("DBG-SB-BAD", SENT + 22, "2099-01", false, 100, 99, 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_settle_bill_split");
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE settle_bill SET amount_mid = 1 WHERE code = 'DBG-SB-OK'"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_settle_bill_split");
    }

    /** 供应商×打款公司×付款月唯一 (SRC assert.sql ⑧): 首张放行、重复拒、补结算豁免可另开一张 */
    @Test
    void billUniquePerSupplierPayerMonthWithSupplementExemption() {
        insertBill("DBG-SB-1", SENT + 31, "2099-02", false, 10, 10, 0);
        assertThatThrownBy(() -> insertBill("DBG-SB-2", SENT + 31, "2099-02", false, 20, 20, 0))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_settle_bill");
        // 补结算豁免: 补单 (is_supplement=true) 不在唯一索引谓词内, 与首张并排存在
        assertThatCode(() -> insertBill("DBG-SB-1B", SENT + 31, "2099-02", true, 30, 30, 0))
                .doesNotThrowAnyException();
        // V34 批2·3 改部分唯一 (uk_settle_bill_first, WHERE is_supplement=FALSE AND status<>7):
        // 补单不进索引, 多张合法, 发号判重兜底 (bill-generate 的 -B/-B2 后缀)
        assertThatCode(() -> insertBill("DBG-SB-1B2", SENT + 31, "2099-02", true, 40, 40, 0))
                .doesNotThrowAnyException();
        // 换付款月不撞 (聚合口径 = 付款月份)
        assertThatCode(() -> insertBill("DBG-SB-3", SENT + 31, "2099-03", false, 50, 50, 0))
                .doesNotThrowAnyException();
    }

    /** 已停用的付款许可表已随 V428 下线 (迁移重放后不再存在) */
    @Test
    void obsoleteSettlePermitTableRemoved() {
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables "
                + "where table_schema = 'public' and table_name = 'settle_permit'", Integer.class))
                .isZero();
    }

    // ---------- 银行 / 财务 ----------

    /** 一笔流水只一条有效核销 (SRC assert_v8_v14 ⑧ BR-FLOW-7); 作废=voided 留痕后可再核销 (SRC ⑨) */
    @Test
    void flowMatchSingleLiveAndVoidReleases() {
        insertFlowMatch(SENT + 51, false);
        assertThatThrownBy(() -> insertFlowMatch(SENT + 51, false))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_bank_flow_match_live");
        // 解除核销走作废不删行, 释放后财务补挂可再成一条
        jdbc.update("UPDATE bank_flow_match SET voided = TRUE WHERE flow_id = ? AND voided = FALSE", SENT + 51);
        assertThatCode(() -> insertFlowMatch(SENT + 51, false)).doesNotThrowAnyException();
        assertThatThrownBy(() -> insertFlowMatch(SENT + 51, false))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_bank_flow_match_live");
        // 作废行之间不互占 (留痕可多条)
        assertThatCode(() -> insertFlowMatch(SENT + 51, true)).doesNotThrowAnyException();
    }

    /** 税率半开区间 [0,1) (SRC assert_v8_v14 ④「词表只认 N 种」同款): 100% 与负数都拦 */
    @Test
    void invoiceTaxRateMustBeWithinHalfOpenRange() {
        insertInvoice("DBG-INV-0", 0);
        assertThatThrownBy(() -> insertInvoice("DBG-INV-1", 1))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_fin_invoice_rate");
        assertThatThrownBy(() -> insertInvoice("DBG-INV-2", -0.01))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_fin_invoice_rate");
    }

    /** 应收金额为正 (0 与负数都不该成一条应收) */
    @Test
    void receivableAmountMustBePositive() {
        insertReceivable("DBG-AR-OK", 1);
        assertThatThrownBy(() -> insertReceivable("DBG-AR-0", 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_fin_receivable_amount");
        assertThatThrownBy(() -> insertReceivable("DBG-AR-N", -5))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_fin_receivable_amount");
    }

    /** 报销金额为正 (红冲走状态机不走负金额, DB 层先拦) */
    @Test
    void reimAmountMustBePositive() {
        insertReim("DBG-BX-OK", 1);
        assertThatThrownBy(() -> insertReim("DBG-BX-0", 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_reim_amount");
    }

    // ---------- 主数据 ----------

    /** 项目状态只认 0..6 词表 (SRC assert_v8_v14 ④「词表外即拒」同款) */
    @Test
    void projectStatusMustBeInDict() {
        insertProject("DBG-PJ-MAX", 6);
        assertThatThrownBy(() -> insertProject("DBG-PJ-BAD", 7))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_prj_project_status");
    }

    /** 合同额为正的硬规则 (0 元合同是口径事故源, 草稿走 signed_on 空而非 0 额) */
    @Test
    void contractAmountMustBePositive() {
        insertContract("DBG-HT-OK", 1);
        assertThatThrownBy(() -> insertContract("DBG-HT-0", 0))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_cus_contract_amount");
    }

    /** 供应商开票税点 13/9/6/3/1 与团队类型 1/2 都是封闭词表 */
    @Test
    void supplierVatRateAndTeamTypeMustBeInDict() {
        insertSupplier("DBG-SUP-OK", 1, 13);
        assertThatThrownBy(() -> insertSupplier("DBG-SUP-RATE", 1, 5))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_sup_supplier_vat_rate");
        assertThatThrownBy(() -> insertSupplier("DBG-SUP-TYPE", 3, 6))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_sup_supplier_team_type");
    }

    /** 成本挂点只认 settle/salary 两键 (SRC assert_v8_v14 ① 挂点词表的 DB 半边; 键外写不进=配错当场炸) */
    @Test
    void costHookKeyMustBeSettleOrSalary() {
        assertThatThrownBy(() -> jdbc.update("INSERT INTO cost_hook (hook_key, node_id) VALUES ('rent', 1)"))
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause().hasMessageContaining("ck_cost_hook_key");
    }

    /** 同项目×供应商×日期只一份日报 (V60 起 NULLS NOT DISTINCT, 汇总行 null 亦判重; 软删行不占键位) */
    @Test
    void dailyReportOncePerProjectSupplierDate() {
        insertDailyReport(SENT + 61, SENT + 62, "2099-06-01");
        assertThatThrownBy(() -> insertDailyReport(SENT + 61, SENT + 62, "2099-06-01"))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_daily_report");
        assertThatCode(() -> insertDailyReport(SENT + 61, SENT + 62, "2099-06-02")).doesNotThrowAnyException();
        insertDailyReport(SENT + 61, null, "2099-06-03");
        assertThatThrownBy(() -> insertDailyReport(SENT + 61, null, "2099-06-03"))
                .isInstanceOf(DuplicateKeyException.class)
                .rootCause().hasMessageContaining("uk_daily_report");
    }

    // ---------- 裸 SQL 夹具 ----------

    private void insertApplyLine(long applyId, String dataType, String unit, long comboId, boolean deleted) {
        jdbc.update("INSERT INTO settle_apply_line (apply_id, data_type, unit, combination_row_id, deleted) "
                + "VALUES (?, ?, ?, ?, ?)", applyId, dataType, unit, comboId, deleted);
    }

    private void linkBillApply(long billId, long applyId) {
        jdbc.update("INSERT INTO settle_bill_apply (bill_id, apply_id) VALUES (?, ?)", billId, applyId);
    }

    private void insertBill(String code, long supplierId, String payMonth, boolean supplement,
                            double amount, double mid, double end) {
        jdbc.update("INSERT INTO settle_bill (code, supplier_id, supplier_name, payer_id, payer_name,"
                + " pay_month, amount, amount_mid, amount_end, is_supplement, generated_by_name,"
                + " account_id, bank_snapshot, account_snapshot) VALUES (?, ?, 'DBG供应商', 1, '镇江嘉创',"
                + " ?, ?, ?, ?, ?, 'DBG', 1, 'DBG开户行', '62220000')",
                code, supplierId, payMonth, amount, mid, end, supplement);
    }
    private void insertFlowMatch(long flowId, boolean voided) {
        jdbc.update("INSERT INTO bank_flow_match (flow_id, kind, mode, operator_name, voided)"
                + " VALUES (?, 1, '单号直配', 'DBG', ?)", flowId, voided);
    }

    private void insertInvoice(String no, double taxRate) {
        jdbc.update("INSERT INTO fin_invoice (invoice_no, direction, invoice_type, issued_on,"
                + " amount_incl, tax_rate) VALUES (?, 1, '专票', '2099-01-01', 1000, ?)", no, taxRate);
    }

    private void insertReceivable(String code, double amount) {
        jdbc.update("INSERT INTO fin_receivable (code, customer_id, customer_name, amount)"
                + " VALUES (?, ?, 'DBG客户', ?)", code, SENT + 71, amount);
    }

    private void insertReim(String code, double amount) {
        jdbc.update("INSERT INTO reim_reimbursement (code, user_id, person_name, amount, reason)"
                + " VALUES (?, 1, 'DBG人员', ?, 'DBG事由')", code, amount);
    }
    private void insertProject(String code, int status) {
        // 发号前拨序列到 max(id): 4 fork 与显式 id 桩类 (ReimTestSupport 99xx) 同库共 fork 的序列错位自愈 (pkey 9903 实测)
        jdbc.queryForObject("SELECT setval(pg_get_serial_sequence('prj_project','id'), (SELECT COALESCE(MAX(id),1) FROM prj_project))", Long.class);
        jdbc.update("INSERT INTO prj_project (code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner)"
                + " VALUES (?, 'DBG项目', '2099-01-01', ?, 999999999, '管理员', '[\"管理员\"]'::jsonb, '[\"管理员\"]'::jsonb, '管理员')",
                code, status);
    }

    private void insertContract(String no, double amount) {
        jdbc.update("INSERT INTO cus_contract (no, name, customer_id, amount) VALUES (?, 'DBG合同', ?, ?)",
                no, SENT + 72, amount);
    }

    private void insertSupplier(String name, int teamType, int vatRate) {
        jdbc.update("INSERT INTO sup_supplier (name, team_type, category, register_address,"
                + " registered_capital, founded_on, revenue_share_pct, vat_rate,"
                + " special_invoice, coop_agreement, person_id_type, person_id_no, person_id_expiry)"
                + " VALUES (?, ?, 'DBG分类', '注册地址', 100, '2020-01-01', 50, ?,"
                + " TRUE, TRUE, '身份证', '32010119900101001X', '2030-12-31')", name, teamType, vatRate);
    }

    private void insertDailyReport(long projectId, Long supplierId, String date) {
        jdbc.update("INSERT INTO daily_report (project_id, supplier_id, report_date, by_name)"
                + " VALUES (?, ?, ?::date, 'DBG')", projectId, supplierId, date);
    }
}
