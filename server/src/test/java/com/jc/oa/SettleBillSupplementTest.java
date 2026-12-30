package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * L12 补单链集成测试 (批2·2 coef/list_price + 批2·3 部分唯一 + F77 withdraw + F78 五枚端点):
 * bill-generate 首张 status=6 待财务审批 (账户发起时必选绑定 STL-0039) / 同月补第二张 -B 不撞号
 * (部分唯一索引下 supplement 不设库侧唯一, 发号 -B/-B2 判重) / bill-approve 通过不改绑账户·退回释放申请 / bill-finance-confirm
 * 驳回 ver+1 后重传算新一轮 / bill-mark-result 失败不落成本·成功与 mark-paid 同法 / bill-repay
 * 原因必填 STL-0008 / withdraw 本人+窗口双守卫 / coef 0~100 整数校验与 amount_total 新口径。
 */
public class SettleBillSupplementTest extends SettleTestSupport {

    /** 发起权单源收供应商后 (V74) bill-generate 写闸 bases=["supplier"], 成单链调用以
     *  supplier 角色会话过闸; 其余端点 (审批/确认/重付) 仍走父类 admin 冒烟账号 */
    private static final String SUP_SMOKE_USER = "settle_smoke_sup";
    private static final String SUP_SMOKE_NAME = "结算冒烟供应商";
    private String supCookie;

    /**
     * 供应商角色会话 (惰性建立, 每例首次调用): 建号 + 挂 9101 档联系人 + 授 supplier 角色 + 登录取 cookie。
     * 挂联系人 = sid 两级解析的①级, 成单资格闸只认本档 —— 不挂即身份链断, 成单一律 STL-0027
     * (2026-11-07 从严刀: 判据以角色为准, 此前无 sid 的供应商角色被当非供应商放行, 本夹具曾靠这个洞成单)。
     * 须在用例 insertSup(9101) 之后首调 (supPost 首调即此), 联系人行由 insertSup 建。
     */
    private String supplierSession() {
        if (supCookie != null) {
            return supCookie;
        }
        long userId = ensureUser(SUP_SMOKE_USER, SUP_SMOKE_NAME, SMOKE_PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, SUP_SMOKE_USER);
        supCookie = loginSession(SUP_SMOKE_USER, SMOKE_PASSWORD);
        return supCookie;
    }

    /** 供应商会话 POST (业务失败也恒 200, 断言交给 envelope code) */
    private String supPost(String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(supplierSession())), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @Test
    @SuppressWarnings("unchecked")
    void billGenerateCreatesFirstBillPendingFinanceWithCoefTotals() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "单测项目");
        // coef 口径 (批2·2): amount_total = Σ(ROUND(amount×coef/100)+bonus) —— 50400×80%=40320-400=39920
        insertApply(9301, "SA-2607-901", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "39920");
        insertLineCoef(9301, "违规归类", "条", "42000", "1.2", "50400", "-400", 80, "1.5");
        insertApply(9302, "SA-2607-902", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "66000");
        insertLineCoef(9302, "内容审核", "条", "60000", "1.1", "66000", "0", 100, null);

        String out = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> created = (List<Map<String, Object>>) data(out).get("created");
        assertThat(created).hasSize(1);
        // 供应商会话响应走门户投影; 内部字段由 admin 读口核
        assertThat(created.get(0)).containsEntry("id", "SB-2607-S9101").containsEntry("state", "已发起");
        Map<String, Object> bill = billRow("SB-2607-S9101");
        assertThat(bill).containsEntry("id", "SB-2607-S9101").containsEntry("state", "待财务审批")
                .containsEntry("amount", "105920.00") // Σ amount_total (coef 口径已落库)
                .containsEntry("payMonth", "2026-07").containsEntry("agreementNo", "HT-9101")
                .containsEntry("agreementSignedOn", "2025-01-01").containsEntry("agreementDateSource", "AT_GENERATION")
                .containsEntry("genBy", SUP_SMOKE_NAME)
                .containsEntry("bank", "工商银行桩分行").containsEntry("acct", "4402****9101"); // 账户 = 发起所选
        assertThat(bill.get("applies")).isEqualTo(List.of("SA-2607-901", "SA-2607-902"));
        // 协议号单一维护口 = 供应商档案 (桩默认 HT-9101; 生成不再回写)
        assertThat(jdbc.queryForObject(
                "select agreement_no from sup_framework_agreement where supplier_id = 9101", String.class)).isEqualTo("HT-9101");
        // 明细 coef/list_price 落库 + bootstrap 读回 (前端明细弹窗消费)
        Map<String, Object> line = ((List<Map<String, Object>>) rows("settleApplies"))
                .stream().filter(r -> "SA-2607-901".equals(((Map<String, Object>) r).get("id")))
                .map(r -> (List<Map<String, Object>>) ((Map<String, Object>) r).get("lines"))
                .findFirst().orElseThrow().get(0);
        assertThat(line).containsEntry("coef", 80).containsEntry("listPrice", "1.5")
                .containsEntry("priceEdited", false).containsEntry("amountEdited", false);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) bill.get("logs");
        assertThat(logs.get(0)).containsEntry("act", "发起结算单")
                .containsEntry("detail", "聚合 2 张已结算申请，待财务审批");
        // 无可生成申请 (全挂单) → STL-0012
        assertThat(code(supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"))))
                .isEqualTo("STL-0012");
    }

    @Test
    @SuppressWarnings("unchecked")
    void sameMonthSecondBillGetsSupplementSuffixNoUniqueConflict() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "单测项目");
        insertApply(9301, "SA-2607-901", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        String first = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(first)).isEqualTo("OK");
        assertThat(((List<Map<String, Object>>) data(first).get("created")).get(0))
                .containsEntry("id", "SB-2607-S9101").containsEntry("state", "已发起");
        assertThat(billRow("SB-2607-S9101")).containsEntry("state", "待财务审批");
        // 首张在用 (status=6 ≠ 已退回) → 第二批同月申请 = 补结算, 发 -B 且不撞部分唯一索引
        insertApply(9302, "SA-2607-902", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "50000");
        String second = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(second)).isEqualTo("OK");
        Map<String, Object> b2 = ((List<Map<String, Object>>) data(second).get("created")).get(0);
        assertThat(b2).containsEntry("id", "SB-2607-S9101-B").containsEntry("state", "已发起");
        assertThat(billRow("SB-2607-S9101-B")).containsEntry("state", "待财务审批");
        assertThat(b2.get("applies")).isEqualTo(List.of("SA-2607-902"));
        // 第三张 → -B2 (带尾巴的号参与判重)
        insertApply(9303, "SA-2607-903", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "30000");
        String third = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(third)).isEqualTo("OK");
        assertThat(((List<Map<String, Object>>) data(third).get("created")).get(0))
                .containsEntry("id", "SB-2607-S9101-B2");
        // 库侧终态: 三张同 (sup, payer, pay_month), 首张唯一索引只压 is_supplement=false 那张
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill where supplier_id = 9101 and pay_month = '2026-07'",
                Integer.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill where supplier_id = 9101 and pay_month = '2026-07' "
                        + "and is_supplement = false", Integer.class)).isEqualTo(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void billApproveKeepsGeneratedAccountAndReturnReleasesApplies() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "单测项目");
        insertApply(9301, "SA-2607-901", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "100000");
        insertApply(9302, "SA-2607-902", 9101, "单测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 1, "50000");
        supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        // 退回: note 必填 → status=7 已退回 + 关联行删 (申请释放)
        assertThat(code(post("/api/settle/bill-approve", Map.of("id", "SB-2607-S9101", "pass", false))))
                .isEqualTo("STL-0003");
        String back = post("/api/settle/bill-approve",
                Map.of("id", "SB-2607-S9101", "pass", false, "note", "金额与日报对不上，退回重发"));
        assertThat(code(back)).isEqualTo("OK");
        assertThat(data(back)).containsEntry("state", "已退回")
                .containsEntry("rejectNote", "金额与日报对不上，退回重发");
        assertThat(data(back).get("applies")).isEqualTo(List.of());
        assertThat(jdbc.queryForObject(
                "select count(*) from settle_bill_apply where bill_id = "
                        + "(select id from settle_bill where code = 'SB-2607-S9101')", Integer.class))
                .isEqualTo(0);
        // 释放后可重生成: base 被退回单占 → base-2; 退回单豁免部分唯一索引 (V34)
        String regen = supPost("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(regen)).isEqualTo("OK");
        Map<String, Object> regenBill = ((List<Map<String, Object>>) data(regen).get("created")).get(0);
        assertThat(regenBill).containsEntry("id", "SB-2607-S9101-2").containsEntry("state", "已发起");
        assertThat(billRow("SB-2607-S9101-2")).containsEntry("state", "待财务审批");
        assertThat(regenBill.get("applies")).isEqualTo(List.of("SA-2607-901", "SA-2607-902"));
        // 通过: 账户发起时已绑, 审批只读不改绑 → status=0 待供应商上传确认;
        // 旧客户端多传的 bank/acct 被忽略 (DTO 收窄后 Jackson 不落, 快照原样)
        String ok = post("/api/settle/bill-approve", Map.of("id", "SB-2607-S9101-2", "pass", true,
                "bank", "别家银行", "acct", "0000"));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(data(ok)).containsEntry("state", "待供应商上传确认")
                .containsEntry("bank", "工商银行桩分行").containsEntry("acct", "4402****9101");
        // 状态闸: 非待财务审批 (status=6) 不可再批 → STL-0002
        assertThat(code(post("/api/settle/bill-approve", Map.of("id", "SB-2607-S9101-2", "pass", true))))
                .isEqualTo("STL-0002");
        // 已退回单 (status=7) 也不可批
        assertThat(code(post("/api/settle/bill-approve", Map.of("id", "SB-2607-S9101", "pass", true))))
                .isEqualTo("STL-0002");
    }

    @Test
    @SuppressWarnings("unchecked")
    void financeConfirmRejectArchivesAndUploadBumpsVersion() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "单测供应商", "2026-07", "214800", "214800", "0", 1, null, null);
        // 驳回: 意见必填 STL-0003 → 已驳回 (status=5) + ver+1
        assertThat(code(post("/api/settle/bill-finance-confirm",
                Map.of("id", "SB-2607-S9101", "pass", false)))).isEqualTo("STL-0003");
        String rej = post("/api/settle/bill-finance-confirm",
                Map.of("id", "SB-2607-S9101", "pass", false, "note", "发票抬头错误，请重传"));
        assertThat(code(rej)).isEqualTo("OK");
        assertThat(data(rej)).containsEntry("state", "已驳回").containsEntry("ver", 1)
                .containsEntry("rejectNote", "发票抬头错误，请重传");
        // 已驳回可重传: 只有重传才算新一轮 ver+1 (驳回本身不涨, 与 Web 1→2→3 同口径)
        String up = post("/api/settle/bill-upload", Map.of("id", "SB-2607-S9101", "files", realFiles()));
        assertThat(code(up)).isEqualTo("OK");
        assertThat(data(up)).containsEntry("state", "待财务确认").containsEntry("ver", 2);
        // 通过 (缺省 pass=true 向后兼容): 沿用成单拆批 214800/0 不再重算 (BR-STL-16.4)
        insertBill(9502, "SB-2606-S9101", 9101, "单测供应商", "2026-06", "165000", "165000", "0", 1, null, null);
        String ok = post("/api/settle/bill-finance-confirm", Map.of("id", "SB-2606-S9101"));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(data(ok)).containsEntry("state", "待付款")
                .containsEntry("mid", "165000.00").containsEntry("end", "0.00");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) data(ok).get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "财务确认")
                .containsEntry("detail", "材料核对无误，进入待付款，拆批：月中 165,000 / 月末 0");
    }

    @Test
    @SuppressWarnings("unchecked")
    void markResultFailNoCostThenRepayRequiresNote() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "单测供应商", "2026-07", "214800", "214800", "0", 2, null, null);
        // 失败腿: 置支付失败, 不落成本快照 (计入时点=打款完成)
        String fail = post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2607-S9101", "ok", false, "note", "户名不符被银行退票"));
        assertThat(code(fail)).isEqualTo("OK");
        assertThat(data(fail)).containsEntry("state", "支付失败").containsEntry("costAt", "")
                .containsEntry("costNode", "");
        // repay: 原因必填 STL-0008 → 回待付款
        assertThat(code(post("/api/settle/bill-repay", Map.of("id", "SB-2607-S9101", "note", " "))))
                .isEqualTo("STL-0008");
        String repay = post("/api/settle/bill-repay",
                Map.of("id", "SB-2607-S9101", "note", "更正户名后重新排入 8 月批次"));
        assertThat(code(repay)).isEqualTo("OK");
        assertThat(data(repay)).containsEntry("state", "待付款");
        // 成功腿: 与 mark-paid 同一套成本落法 (costAt=今日 / costNode=E2-4)
        String ok = post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2607-S9101", "ok", true, "note", "网银支付成功"));
        assertThat(code(ok)).isEqualTo("OK");
        Map<String, Object> row = data(ok);
        assertThat(row).containsEntry("state", "支付成功")
                .containsEntry("costNode", "E2-4")
                .containsEntry("paidAmount", "214800.00").containsEntry("unpaidAmount", "0.00"); // V319 ok=true = 整额登记
        assertThat(LocalDate.now().toString()).isEqualTo(row.get("costAt"));
        // 状态闸: 已支付成功再标 → STL-0002; 单号不存在 → STL-0001
        assertThat(code(post("/api/settle/bill-mark-result",
                Map.of("id", "SB-2607-S9101", "ok", true)))).isEqualTo("STL-0002");
        assertThat(code(post("/api/settle/bill-mark-result",
                Map.of("id", "SB-0000-404", "ok", false)))).isEqualTo("STL-0001");
    }

    @Test
    @SuppressWarnings("unchecked")
    void withdrawGuardsWindowAndOwnerThenReturnsDraft() {
        insertSup(9101, "单测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "单测项目");
        insertApply(9301, "SA-2607-901", 9101, "单测供应商", 9101, "2026-07", 1, 1, "镇江嘉创", 1, "100000");
        // 非发起人 → STL-0001 白名单方向 (历史行 created_by 空 + 发起人姓名 ≠ 会话人;
        // created_by 非空时认账号 id 优先, 只改姓名快照不再能伪造别人 —— 见 SettleMyAppliesTest)
        insertApply(9302, "SA-2607-902", 9101, "单测供应商", 9101, "2026-07", 1, 1, "镇江嘉创", 1, "1");
        jdbc.update("update settle_apply set initiator_name = '别人', created_by = null where id = 9302");
        assertThat(code(post("/api/settle/withdraw", Map.of("id", "SA-2607-902")))).isEqualTo("STL-0001");
        // 窗口: 仅「待商务审批」(status=1) 可撤
        assertThat(code(post("/api/settle/withdraw", Map.of("id", "SA-0000-404")))).isEqualTo("STL-0001");
        String out = post("/api/settle/withdraw", Map.of("id", "SA-2607-901"));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("state", "草稿");
        Map<String, Object> row = applyRow("SA-2607-901");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) row.get("steps");
        assertThat(steps.get(steps.size() - 1)).containsEntry("node", "PM 撤回")
                .containsEntry("who", SMOKE_NAME).containsEntry("note", "商务审批前撤回修改");
        // 已撤回 (status=0 草稿) 再撤 → STL-0002
        assertThat(code(post("/api/settle/withdraw", Map.of("id", "SA-2607-901")))).isEqualTo("STL-0002");
        // coef 越界 (create 链, L12/F79 契约文案)
        String bad = post("/api/settle/create", Map.of(
                "proj", "PRJ-Q1", "sup", "S-9101", "month", "2026-08", "payMonth", "2026-08",
                "payer", "镇江嘉创", "way", "月中全付",
                "lines", List.of(Map.of("type", "标注", "unit", "条", "qty", 10, "price", 1, "coef", 101))));
        assertThat(code(bad)).isEqualTo("STL-0011");
        assertThat(message(bad)).isEqualTo("「标注」的系数要在 0~100 之间");
    }

    /** 直插明细桩 (带 coef/list_price, 批2·2 列) */
    private void insertLineCoef(long applyId, String type, String unit, String qty, String price,
            String amount, String bonus, int coef, String listPrice) {
        jdbc.update("""
                insert into settle_apply_line (apply_id, data_type, unit, qty, price, amount, bonus, coef, list_price)
                values (?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?, ?::numeric)
                """, applyId, type, unit, qty, price, amount, bonus, coef, listPrice);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(String body) {
        return JsonPath.parse(body).read("$.data");
    }
}
