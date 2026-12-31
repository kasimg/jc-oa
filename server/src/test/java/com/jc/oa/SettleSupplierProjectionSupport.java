package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商会话结算投影夹具 (SettleSupplierProjectionTest 用): 9101 供应商/项目桩 + 八行申请/九行结算单
 * 数据表与种子、供应商/内部角色会话、回包取值与投影断言件; 类长上限 300 行倒逼拆件。
 */
abstract class SettleSupplierProjectionSupport extends SettleTestSupport {

    protected static final String PWD = SMOKE_PASSWORD;
    protected static final String SUP_USER = "proj_sup_a";
    protected static final String INITIATOR = "门户发起人";
    protected static final String PAY_NOTE = "内部打款备注";
    /** 申请八行: code / 内部 status / 本家确认留痕 / 供应商词面 */
    protected static final Object[][] APPLIES = {
            {"SA-2607-01", 0, false, "未开始"}, {"SA-2607-02", 1, false, "未开始"},
            {"SA-2607-03", 2, false, "待确认"}, {"SA-2607-04", 2, true, "已确认"},
            {"SA-2607-05", 3, false, "已确认"}, {"SA-2607-06", 4, false, "已确认"},
            {"SA-2607-07", 5, false, "已结算"}, {"SA-2607-08", 6, false, "已回退"}};
    /** 结算单九行: code / 内部 status / 供应商词面 */
    protected static final Object[][] BILLS = {
            {"SB-2611-01", 6, "已发起"}, {"SB-2611-02", 0, "待上传材料"},
            {"SB-2611-03", 1, "材料已提交"}, {"SB-2611-04", 2, "待付款"},
            {"SB-2611-05", 8, "支付中"}, {"SB-2611-06", 3, "支付成功"},
            {"SB-2611-07", 4, "支付失败"}, {"SB-2611-08", 5, "待重新上传"},
            {"SB-2611-09", 7, "已退回"}};
    /** 结算单留痕: 单号 / 原 act / 原 who / 原 detail / 供应商 act / 供应商 who */
    protected static final Object[][] LOGS = {
            {"SB-2611-01", "生成结算单", "张云", "聚合 1 张已结算申请，待财务审批", "已发起", "我方"},
            {"SB-2611-01", "财务审批通过", "傅财务", "收款账户 4402****9101 · 工商银行桩分行，待供应商上传盖章件与发票", "我方已受理", "我方"},
            {"SB-2611-02", "上传材料并确认", "张三", "盖章件 1 份 + 发票 1 份，状态 → 待财务确认", "你已上传材料并确认", "张三"},
            {"SB-2611-03", "财务确认", "傅财务", "材料核对无误，进入待付款，拆批：月中 1000 / 月末 0", "我方已确认材料", "我方"},
            {"SB-2611-03", "系统同步", "张三", "进度同步", "进度更新", "张三"},
            {"SB-2611-04", "登记付款", "付财务", "已付 400（2026-08-01），累计已付 400 / 待付 600", "付款结果", "我方"},
            {"SB-2611-05", "付款结果", "付财务", "支付成功；成本计入「生产成本-项目成本 / 外协采购」", "付款结果", "我方"},
            {"SB-2611-06", "重新发起付款", "付财务", "重新发起付款", "重新发起付款", "我方"},
            {"SB-2611-07", "付款结果", "付财务", "支付失败，请联系我方对接人核对账户", "付款结果", "我方"},
            {"SB-2611-08", "财务驳回", "傅财务", "材料不清（第 1 轮材料已归档）", "待重新上传", "我方"},
            {"SB-2611-09", "财务审批退回", "傅财务", "材料不全（1 张申请已释放，可重新发起）", "已退回", "我方"}};
    protected static final String[] APPLY_BANNED = {"草稿", "待商务审批", "待总经办审批", "待财务审批",
            "待供应商确认", "PM 提交", "商务审批", "总经办审批", "财务审批", "沈枭雄", "林川", SMOKE_USER};
    protected static final String[] BILL_BANNED = {"待商务审批", "待总经办审批", "待财务审批", "待财务确认",
            "待供应商上传确认", "PM 提交", "商务审批", "总经办审批", "财务审批", "财务确认", "财务驳回",
            "成本计入", "生产成本", "外协采购", "张云", "傅财务", "付财务", SMOKE_USER};

    private String supplierCarrier;

    @BeforeEach
    void seedSupplierPointsAndStub() {
        supplierCarrier = carrierOf("supplier");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, '{"base":"supplier","points":["act:settle.confirm",
                    "act:settle.reject","act:bill.gen","act:bill.upload"]}'::jsonb
                from sys_role r where r.role_key = 'supplier'
                on conflict (biz_object, biz_id) do update set data = excluded.data
                """);
        insertSup(9101, "投影供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-PJ", "投影项目");
    }

    @AfterEach
    void restoreCarrierAndBankFlow() {
        jdbc.update("delete from bank_flow_match where flow_id between 9451 and 9459");
        jdbc.update("delete from bank_flow where id between 9451 and 9459");
        cleanRole("proj_pm_r");
        cleanRole("proj_business_r");
        cleanRole("proj_finance_r");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = "
                + "(select id from sys_role where role_key = 'supplier')");
        if (supplierCarrier != null) {
            jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                    + "select 'sysadmin.role', id, ?::jsonb from sys_role where role_key = 'supplier'",
                    supplierCarrier);
        }
    }

    // ---------------------------------------------------------------- 种子

    protected void seedApplies() {
        for (int i = 0; i < APPLIES.length; i++) {
            long id = 9301 + i;
            insertApply(id, (String) APPLIES[i][0], 9101, "投影供应商", 9101, "2026-07",
                    (int) APPLIES[i][1], 1, "镇江嘉创", 3, "100", smokeUserId, INITIATOR);
            insertLine(id, "语音转写", "条", "10", "1", "10", "0");
            insertStep(id, "PM 提交", 1, "沈枭雄", "内部意见", "2026-07-31 18:20:00");
            insertStep(id, "商务审批", 2, "林川", "内部意见", "2026-08-01 09:10:00");
            if (Boolean.TRUE.equals(APPLIES[i][2])) {
                insertStep(id, "供应商确认", 2, "张三", "", "2026-08-02 10:00:00");
            }
        }
        jdbc.update("update settle_apply_step set created_by = ?", smokeUserId);
    }

    protected void seedBills() {
        insertApply(9399, "SA-2699-01", 9101, "投影供应商", 9101, "2026-11", 5, 1, "镇江嘉创", 3, "1000");
        for (int i = 0; i < BILLS.length; i++) {
            insertBill(9501 + i, (String) BILLS[i][0], 9101, "投影供应商", "2026-%02d".formatted(i + 1),
                    "1000", "1000", "0", (int) BILLS[i][1], "2026-08-15", "E2-4");
        }
        for (int i = 0; i < LOGS.length; i++) {
            insertLogAsSmoke(9501 + billIndexOf((String) LOGS[i][0]), (String) LOGS[i][1], (String) LOGS[i][2],
                    (String) LOGS[i][3], "2026-08-0" + (i % 9 + 1) + " 09:0" + (i % 9) + ":00");
        }
        insertBillApply(9501, 9399);
        insertPayment(9501, "2026-08-01", "400", "内部付款备注", "付财务");
        jdbc.update("update settle_bill set generated_by = ? where supplier_id = 9101", smokeUserId);
        jdbc.update("update settle_bill set pay_note = ?, pay_note_logs = cast(? as jsonb) where supplier_id = 9101",
                PAY_NOTE, "[{\"at\":\"2026-08-01 10:00\",\"who\":\"付财务\",\"from\":\"内部甲\",\"to\":\"内部乙\"}]");
        jdbc.update("update settle_bill set reject_note = '请补充盖章件' where code = 'SB-2611-08'");
        jdbc.update("update settle_bill set reject_note = '材料不全' where code = 'SB-2611-09'");
        jdbc.update("update settle_bill set stamp_files = cast(? as jsonb) where code = 'SB-2611-06'",
                "[{\"id\":\"f1\",\"name\":\"盖章件.pdf\",\"size\":100,\"type\":\"stamp\","
                        + "\"path\":\"/p/1.pdf\",\"at\":\"2026-08-02 10:00\",\"by\":\"张三\"}]");
        jdbc.update("""
                insert into bank_flow (id, bank_account_id, trade_date, direction, amount, summary, counterparty)
                OVERRIDING SYSTEM VALUE values (9451, (select id from sup_bank_account where supplier_id = 9101),
                    DATE '2026-08-01', 1, 540, '投影核销款', '端点物业公司')
                """);
        jdbc.update("""
                insert into bank_flow_match (flow_id, kind, doc_id, doc_code, mode, alloc, operator_name)
                values (9451, 1, 0, 'SB-2611-01', '单号直配', '[]'::jsonb, '冒烟账号')
                """);
    }

    /** S6 写端点桩: 两张待确认申请 + 一张已结算申请 + 待财务审批单 + 待上传单 */
    protected void seedWriteCases() {
        insertApply(9301, "SA-2607-01", 9101, "投影供应商", 9101, "2026-07", 2, 1, "镇江嘉创", 3, "100",
                smokeUserId, INITIATOR);
        insertApply(9302, "SA-2607-02", 9101, "投影供应商", 9101, "2026-07", 2, 1, "镇江嘉创", 3, "100",
                smokeUserId, INITIATOR);
        insertApply(9303, "SA-2607-03", 9101, "投影供应商", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "100",
                smokeUserId, INITIATOR);
        insertLine(9301, "语音转写", "条", "10", "1", "10", "0");
        for (long id : new long[] {9301, 9302}) {
            insertStep(id, "PM 提交", 1, "沈枭雄", "内部意见", "2026-07-31 18:20:00");
            insertStep(id, "商务审批", 2, "林川", "内部意见", "2026-08-01 09:10:00");
        }
        insertBill(9511, "SB-2611-11", 9101, "投影供应商", "2026-10", "1000", "1000", "0", 6,
                "2026-08-15", "E2-4");
        insertBill(9512, "SB-2611-12", 9101, "投影供应商", "2026-11", "1000", "1000", "0", 0,
                "2026-08-15", "E2-4");
        insertLogAsSmoke(9511, "财务审批通过", "傅财务", "收款账户 4402****9101，待供应商上传盖章件与发票",
                "2026-08-01 09:00:00");
        jdbc.update("update settle_bill set pay_note = ?, generated_by = ? where supplier_id = 9101",
                PAY_NOTE, smokeUserId);
    }

    /** 直插留痕并带内部账号 (append-only 禁 UPDATE, 建行时即写 created_by) */
    private void insertLogAsSmoke(long billId, String act, String who, String detail, String at) {
        jdbc.update("""
                insert into settle_bill_log (bill_id, action, detail, operator_name, created_by, created_at)
                values (?, ?, ?, ?, ?, ?::timestamptz)
                """, billId, act, detail, who, smokeUserId, at);
    }

    // ---------------------------------------------------------------- 会话与取值

    protected String supplierSession() {
        long userId = ensureUser(SUP_USER, "投影供应商A号", PWD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, SUP_USER);
        return loginSession(SUP_USER, PWD);
    }

    /** 内角色会话: 自建 data_scope=1 (全公司) 角色挂在指定基线上 (预置 pm 已被 V308 收成 mine) */
    protected String internalSession(String username, String base) {
        Long uid = ensureUser(username, "投影·" + username, PWD);
        String roleKey = "proj_" + base + "_r";
        cleanRole(roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 993, 1, 0, false)", roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "?::jsonb from sys_role where role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":[\"act:project.tab.all\",\"act:settle.record.all\",\"act:settle.bill.all\"]}",
                roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, PWD);
    }

    private void cleanRole(String roleKey) {
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> rowOf(String session, String key, String code) {
        List<Map<String, Object>> rows =
                (List<Map<String, Object>>) TestTableReader.rows(rest, cookieHeader(session), key);
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    protected String detailOf(String session, String bill, int idx) {
        List<Map<String, Object>> logs =
                (List<Map<String, Object>>) rowOf(session, "settleBills", bill).get("logs");
        return (String) logs.get(idx).get("detail");
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    protected void assertBillProjected(Map<String, Object> bill) {
        assertThat(bill).containsEntry("payNote", "").containsEntry("payNoteLogs", List.of())
                .containsEntry("costAt", "").containsEntry("costNode", "")
                .containsEntry("flowMatched", "0.00").containsEntry("genAcct", "").containsEntry("genBy", "");
        assertThat((List<Map<String, Object>>) bill.get("logs"))
                .allSatisfy(l -> assertThat(l).containsEntry("acct", ""));
    }

    @SuppressWarnings("unchecked")
    protected void assertInternalApply(String label, String session) {
        Map<String, Object> apply = rowOf(session, "settleApplies", "SA-2607-04");
        assertThat(apply).as(label).containsEntry("state", "待供应商确认")
                .containsEntry("batch", "SA-2607-04");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) apply.get("steps");
        assertThat(steps).as(label).extracting(m -> m.get("node"))
                .containsExactly("PM 提交", "商务审批", "供应商确认");
        assertThat(steps.get(0)).containsEntry("who", "沈枭雄").containsEntry("acct", SMOKE_USER);
    }

    @SuppressWarnings("unchecked")
    protected void assertInternalBill(String label, String session) {
        Map<String, Object> bill = rowOf(session, "settleBills", "SB-2611-01");
        assertThat(bill).as(label).containsEntry("state", "待财务审批")
                .containsEntry("payNote", PAY_NOTE).containsEntry("costNode", "E2-4")
                .containsEntry("costAt", "2026-08-15").containsEntry("flowMatched", "540.00")
                .containsEntry("genAcct", SMOKE_USER).containsEntry("genBy", "张云");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) bill.get("logs");
        assertThat(logs.get(0)).containsEntry("act", "生成结算单").containsEntry("who", "张云")
                .containsEntry("acct", SMOKE_USER);
        assertThat(bill.get("payNoteLogs")).asList().hasSize(1);
        List<Map<String, Object>> pays = (List<Map<String, Object>>) bill.get("payments");
        assertThat(pays).singleElement().satisfies(p -> assertThat(p)
                .containsEntry("who", "付财务").containsEntry("note", "内部付款备注"));
    }

    private String carrierOf(String roleKey) {
        List<String> rows = jdbc.queryForList("select data::text from sys_field_data "
                + "where biz_object = 'sysadmin.role' and biz_id = (select id from sys_role where role_key = ?)",
                String.class, roleKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static int billIndexOf(String code) {
        for (int i = 0; i < BILLS.length; i++) {
            if (BILLS[i][0].equals(code)) {
                return i;
            }
        }
        throw new IllegalArgumentException(code);
    }
}
