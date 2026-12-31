package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 结算域集成测试公共夹具 (D-settle) —— 照 ArTestSupport 模式: 真 HTTP + Session Cookie,
 * 冒烟账号不碰 admin 口令; checkstyle 300 行上限倒逼用例拆类 (读/申请链/结算单链/错误码)。
 * 显式 id 造数用 9100+ 段, @BeforeEach 清 settle 域表 + 桩段 + 复位 identity 序列
 * (他域显式 id 插桩不推进序列, 不复位则首个 insert 撞主键 → reim/ar 同款坑)。
 */
public abstract class SettleTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "settle_smoke";
    protected static final String SMOKE_NAME = "结算冒烟账号";
    protected static final String SMOKE_PASSWORD = "SettleSmoke123";

    @Autowired
    protected JdbcTemplate jdbc;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        // 先子表后主表清本域 + 跨域留痕 (create 的项目留痕 prj_change_log)
        cleanTables("biz_trail_record", "settle_customer_line", "settle_customer", "settle_project_cycle",
                "settle_customer_cycle",
                "settle_customer_finance_grant", "settle_urge_log", "settle_bill_payment",
                "settle_bill_apply", "settle_bill_log", "settle_bill",
                "settle_apply_step", "settle_apply_line", "settle_apply", "settle_apply_batch", "prj_change_log");
        cleanSettleFixtures(); resetSettleSequences();
        // 批 3 写闸: settle 域写端点全挂功能点, 冒烟账号要过闸 (admin 基线恒通, 同 JVM 缓存会话)
        smokeUserId = authSmokeAdmin(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
    }

    /** 供应商/项目/客户/载体桩行清理 (establishSmokeSession 主体拆出守方法行数上限) */
    private void cleanSettleFixtures() {
        // 供应商桩段连带清理: 账户/联系人除按自身 id 段外, 还须按 supplier_id 段清 ——
        // 他域测试 (supplier invite/save) 的动态 id 会因本夹具 setval 推序列落进 9100 段,
        // 其 sup_bank_account 行是 identity 小 id, 仅按 id 段清会漏 (孤儿账户让
        // permit-issue 的首账户回落误命中, stl0005 全量跑红即此因)
        jdbc.update("delete from sup_bank_account where id between 9100 and 9199 "
                + "or supplier_id between 9100 and 9199");
        jdbc.update("delete from sup_contact where id between 9100 and 9199 "
                + "or supplier_id between 9100 and 9199");
        // 主档清段必须连带子表按 supplier_id 段清 (孤儿防串, 0923 复现实锤, 见下方法注释)
        cleanSupplierChildTables();
        jdbc.update("delete from sup_supplier where id between 9100 and 9199");
        jdbc.update("delete from prj_project where id between 9100 and 9199");
        jdbc.update("delete from prj_pricing where project_id between 9100 and 9199");
        jdbc.update("delete from prj_customer_stage where id between 9200 and 9299");
        jdbc.update("delete from cus_customer where id = 91880001");
        // stage 载体段逐例清 (SettleQueryService.loadStages 全量读不过滤归属, 残留即串行)
        jdbc.update("delete from sys_field_data where biz_object = 'settle_apply_line'");
        // 供应商扩展载体桩段连带清 (发起选备用账户用例直插 extraAccounts, 残留会串进他例读装配)
        jdbc.update("delete from sys_field_data where biz_object = 'supplier' and biz_id between 9100 and 9199");
    }

    /** 结算域序列复位 (他域显式 id 插桩不推进序列, 不复位则首个 insert 撞主键) */
    private void resetSettleSequences() {
        resetSequence("settle_apply"); resetSequence("settle_customer"); resetSequence("settle_customer_line");
        resetSequence("settle_project_cycle"); resetSequence("settle_customer_cycle");
        resetSequence("settle_customer_finance_grant"); resetSequence("biz_trail_record");
        resetSequence("settle_apply_line"); resetSequence("settle_apply_step");
        resetSequence("settle_bill"); resetSequence("settle_bill_payment"); resetSequence("settle_bill_apply");
        resetSequence("settle_bill_log"); resetSequence("settle_urge_log"); resetSequence("sup_supplier");
        resetSequence("sup_contact"); resetSequence("sup_bank_account"); resetSequence("prj_project");
        resetSequence("prj_customer_stage");
    }

    /** 供应商子档按 supplier_id 段清: 他域 invite 动态 id 会落进 9100 段又被本夹具
     *  setval 复用 (id 复用), 孤儿 change_req 会挂到复用档上让 SupplierPortalTest 全量跑红
     *  (0923 复现实锤: U07 清段删档留 req, 下一类 invite 重拿同 id, hasSize(1) 见 2 张) */
    private void cleanSupplierChildTables() {
        for (String table : new String[] {"sup_change_req", "sup_change_log", "sup_invite",
                "sup_file", "sup_exp"}) {
            jdbc.update("delete from " + table + " where supplier_id between 9100 and 9199");
        }
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** tables.settleApplies 里按单号取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> applyRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleApplies");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** tables.settleBills 里按单号取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> billRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleBills");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** 信封 message 简写 (错误文案逐字断言用) */
    protected static String message(String json) {
        return JsonPath.parse(json).read("$.message", String.class);
    }

    // ---------- 桩 (9100+ 段, 显式 id + @BeforeEach 清段保幂等) ----------

    /** 直插供应商桩 + main 联系人 + 收款账户 (bank/acct 供 who 校验与门户账户绑定) */
    protected long insertSup(long id, String name, String mainContact, String acct) {
        return insertSup(id, name, mainContact, acct, 0);
    }

    /** 状态参数化变体 (供应商状态闸 STL-0021 用: 0 启用 1 停用 2 待供应商完善) */
    protected long insertSup(long id, String name, String mainContact, String acct, int status) {
        // 协议号/签署日期全库唯一后成单前置闸 STL-0034 必填: 桩默认带唯一号 HT-<id> 与非未来签署日
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry,
                    status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, '身份证', '110000000000000000',
                    DATE '2030-01-01', ?, now())
                """, id, name, status);
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default)
                values (?, ?, DATE '2025-01-01', true)
                """, id, "HT-" + id);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 1, true, now())
                """, id, id, mainContact, String.format("138%08d", id % 100_000_000L));
        jdbc.update("""
                insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '工商银行桩分行', '0000', ?, ?, true, now())
                """, id, id, acct, name);
        grantPortalAccount(id, name);
        return id;
    }

    protected void grantPortalAccount(long supId, String nickname) {
        SettlePortalFixture.grantPortal(jdbc, passwordEncoder, supId, nickname);
    }

    protected void revokePortalAccount(long supId, boolean disableOnly) {
        SettlePortalFixture.revokePortal(jdbc, supId, disableOnly);
    }

    protected static Map<String, Object> pdfFile(String name, String path) {
        return SettlePortalFixture.pdfFile(name, path);
    }

    protected static Map<String, Object> realFiles() {
        return SettlePortalFixture.realFiles();
    }

    /** 直插项目桩 (code 供 create/proj 反查; 默认带一行自身计价 —— create 计价闸 STL-0020
     *  要 prj_pricing 有 supplier_id IS NULL 行, 要「未配置」态先删该行, 见 SettlePricingGateTest;
     *  V178 闸: 项目必属客户+负责人必填, 空挂 91880001 兜底客户;
     *  商务负责人默认冒烟账号 —— 发起闸 STL-0026 判「名单∩启用账号」, 测试库无「管理员」账号) */
    protected long insertProject(long id, String code, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880001, '结算兜底客户', 'STL-C9188', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, created_by, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 1, 91880001, '管理员', '["管理员"]'::jsonb, jsonb_build_array(?), ?, ?, now())
                """, id, code, name, SMOKE_NAME, SMOKE_NAME, smokeUserId);
        insertSelfItem(id, "语音转写", "条", "");
        return id;
    }

    /** 指定项目负责人与商务负责人的项目桩 (myApplies 例表: mine 认项目可见人, pending 认商务负责人名单) */
    protected long insertProject(long id, String code, String name, String pmName, String bizOwner) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880001, '结算兜底客户', 'STL-C9188', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, created_by, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 1, 91880001, ?, jsonb_build_array(?),
                    jsonb_build_array(?), ?, ?, now())
                """, id, code, name, pmName, pmName, bizOwner, bizOwner, smokeUserId);
        insertSelfItem(id, "语音转写", "条", "");
        return id;
    }

    /** 直插项目自身计价行 (supplier_id IS NULL; 计价闸放行侧夹具, 未配置态项目解除封锁用) */
    protected void insertSelfItem(long projectId, String type, String unit, String stage) {
        jdbc.update("insert into prj_pricing (project_id, data_type, unit, stage) values (?, ?, ?, ?)",
                projectId, type, unit, stage);
    }

    /** 直插供应商侧计价行 (party 条目; create 组合闸 STL-0025 放行侧夹具, 与 insertSelfItem 配对) */
    protected void insertSupItem(long projectId, long supplierId, String type, String unit, String stage) {
        jdbc.update("insert into prj_pricing (project_id, supplier_id, data_type, unit, stage) values (?, ?, ?, ?, ?)",
                projectId, supplierId, type, unit, stage);
    }

    /** 直插申请桩 (status 0 草稿 1 待商务 2 待供应商 3 待总经理 4 待财务 5 已结算 6 已回退) */
    protected long insertApply(long id, String code, long supId, String supName, long projId,
            String period, int status, int ver, String payer, int payWay, String amount) {
        return insertApply(id, code, supId, supName, projId, period, status, ver, payer, payWay, amount,
                smokeUserId, SMOKE_NAME);
    }

    /** 指定发起账号/姓名快照的申请桩 (created_by=null 即历史行, 读侧回落 initiator_name 认人) */
    protected long insertApply(long id, String code, long supId, String supName, long projId,
            String period, int status, int ver, String payer, int payWay, String amount,
            Long createdBy, String initiatorName) {
        jdbc.update("""
                insert into settle_apply (id, code, project_id, project_name, supplier_id, supplier_name,
                    period, pay_month, pay_way, payer_id, payer_name, status, version, amount_total,
                    bonus_total, initiator_name, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, '桩项目', ?, ?, ?, ?, ?, 1, ?, ?, ?, ?::numeric, 0, ?, ?::bigint, now(), now())
                """, id, code, projId, supId, supName, period, period, payWay, payer, status, ver,
                amount, initiatorName, createdBy);
        return id;
    }

    /** 直插明细桩 (price 传 null 即待定价行, 读侧 price/amount 出 "") */
    protected void insertLine(long applyId, String type, String unit, String qty,
            String price, String amount, String bonus) {
        jdbc.update("""
                insert into settle_apply_line (apply_id, data_type, unit, qty, price, amount, bonus)
                values (?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric)
                """, applyId, type, unit, qty, price, amount, bonus);
    }

    /** 直插流转留痕 (action 1 提交 2 通过 3 驳回 5 重提; created_at 显式给值定序) */
    protected void insertStep(long applyId, String node, int action, String who, String note, String at) {
        jdbc.update("""
                insert into settle_apply_step (apply_id, version, node, action, operator_name, comment, created_at)
                values (?, 1, ?, ?, ?, ?, ?::timestamptz)
                """, applyId, node, action, who, note, at);
    }

    /** 直插结算单桩 (status 0 待上传 1 待财务 2 待付款 3 支付成功; mid+end 必须=amount, V15 CHECK;
     *  V319: paid_amount 随状态回填 —— 支付成功桩=整额已付, 其余 0) */
    protected long insertBill(long id, String code, long supId, String supName, String payMonth,
            String amount, String mid, String end, int status, String costAt, String costNodeCode) {
        jdbc.update("""
                insert into settle_bill (id, code, supplier_id, supplier_name, payer_id, payer_name,
                    pay_month, periods, amount, status, stamp_count, invoice_count, generated_by_name,
                    account_id, bank_snapshot, account_snapshot, amount_mid, amount_end, paid_amount, cost_at,
                    cost_node_id, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, 1, '镇江嘉创', ?, ?::jsonb, ?::numeric, ?, 0, 0, '张云', 1,
                    '工商银行桩分行', ?, ?::numeric, ?::numeric, ?::numeric, ?::date,
                    (select id from exp_node where code = ?), ?, now(), now())
                """, id, code, supId, supName, payMonth, "[\"" + payMonth + "\"]", amount, status,
                acctOf(supId), mid, end, status == 3 ? amount : "0", costAt, costNodeCode, smokeUserId);
        return id;
    }

    /** 直插付款登记桩 (V319 append-only 台账; 注意 paid_amount 需要时另行 update 同步) */
    protected void insertPayment(long billId, String payDate, String amount, String note, String operator) {
        jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, note, operator_name, created_by, created_at)
                values (?, ?::date, ?::numeric, ?, ?, ?, now())
                """, billId, payDate, amount, note, operator, smokeUserId);
    }

    private String acctOf(long supId) {
        return jdbc.query("select account_no_enc from sup_bank_account where supplier_id = ? limit 1",
                rs -> rs.next() ? rs.getString(1) : null, supId);
    }

    /** 直插结算单↔申请关联 */
    protected void insertBillApply(long billId, long applyId) {
        jdbc.update("insert into settle_bill_apply (bill_id, apply_id) values (?, ?)", billId, applyId);
    }

    /** 直插结算单留痕 (act 文案直存中文) */
    protected void insertBillLog(long billId, String act, String who, String detail, String at) {
        jdbc.update("""
                insert into settle_bill_log (bill_id, action, detail, operator_name, created_at)
                values (?, ?, ?, ?, ?::timestamptz)
                """, billId, act, detail, who, at);
    }

}
