package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U07 · 结算申请「商务审批」节点的行级资格 (权限闸口 L2 / 甲方 0924-2#2「原先拥有商务权限即可批 →
 * 改为必须项目的商务负责人」+ 口头需求②后半「项目没设商务负责人也能审批，需要强校验」)。
 *
 * <p>本类钉的是 {@link com.jc.oa.settle.service.SettleBizApproveGate} 那一半：拥有
 * {@code settle.bizApprove} 功能点 (写得过写闸) 但不在项目商务负责人名单里的账号，在「待商务审批」
 * 这一格上<b>批不动</b>；名单为空 (U04 存量回填补不出人的默认形状，dev 库 2026-09-29
 * 实测 12 档非删项目全为空) 时整格拦死并出甲方那句指路文案。<b>驳回不在这道闸里</b> —— 驳回的语义是
 * 「退回发起人」不是「这一格我认了」；商务角色自 V328 起持 {@code settle.reject} 点，但驳回仍不纳入
 * 行级资格 (通行由写闸功能点判)：把驳回一并咬住，一张「没配商务」的单就变成除 admin 外既没人能批也没人能退。</p>
 *
 * <p>三条容易写歪的地方各钉一例：① <b>判定的来源各格不同</b> —— 商务格吃 L2 名单行级资格，其余三格吃
 * D2 节点身份闸 (2026-10-17 拍板：供应商格认 sup_contact.user_id 权威链、总经办/财务格收成唯一点)，
 * 不是「一处判完全链」；② <b>admin 豁免只豁免判定</b>，
 * 留痕记的还是管理员本人 (甲方要看的是「谁批的」，不是「谁有资格批」)；③ <b>请求体自报的 who
 * 不授予资格</b> —— 它是门户供应商节点的业务字段 (main 联系人)，拿它判这一格等于让调用方自报身份。</p>
 *
 * <p>纪律: 涉权限的 U 行验收固定真库链 (8083 + dev PG + 前端缺省实 API 轨)，mock 轨恒放行不参与验收 ——
 * 本类只是后端侧的机械回归，不替代浏览器真库链那一步。</p>
 */
public class SettleBizApproveU07Test extends SettleTestSupport {

    private static final String PW = "U07Approve123";
    private static final String ROLE = "u07_biz_approver";
    private static final String OUTSIDER = "u07_outsider";
    private static final String OUTSIDER_NAME = "别的项目的商务";
    private static final String SUP_CONTACT = "u07_sup_contact";
    private static final String SUP_CONTACT_NAME = "资格测联系人";
    private static final String OWNER_A = "林川";
    private static final String OWNER_B = "周颖";

    private long projectId;

    @BeforeEach
    void seedApproverRole() {
        insertSup(9101, "资格测供应商", "张三", "4402****9101");
        projectId = insertProject(9101, "PRJ-U07", "资格测项目");
        seedRole();
    }

    // ---------------------------------------------------------------- ① 名单外的人过不了这一格

    @Test
    @DisplayName("持 settle.bizApprove 但不在项目商务名单里 → 通过被拒且点名, 状态与留痕一动不动")
    void outsiderWithThePointIsNotTheBizOwner() {
        bizOwners("[\"" + OWNER_A + "\"]", OWNER_A);
        String outsider = login(OUTSIDER, OUTSIDER_NAME);
        String id = applyAtBizNode("SA-2609-U01");
        String out = postAs(outsider, "/api/settle/pass", Map.of("id", id));
        assertThat(code(out)).as("功能点只是「能不能点」, 名单才是「该不该他点」").isEqualTo("STL-0014");
        assertThat(message(out)).isEqualTo("商务审批只能由该项目的商务负责人操作（"
                + OUTSIDER_NAME + " 不在名单里：" + OWNER_A + "）");
        assertThat(applyStatus(id)).as("被拒的这次不许把单子推走").isEqualTo(1);
        assertThat(stepCount(id)).as("也不许多出一条假留痕").isZero();
    }

    @Test
    @DisplayName("自报 who 顶着商务负责人的名字照样拒 (who 是门户供应商节点的业务字段, 不授予资格)")
    void selfReportedWhoGrantsNoQualification() {
        bizOwners("[\"" + OWNER_A + "\"]", OWNER_A);
        String outsider = login(OUTSIDER, OUTSIDER_NAME);
        String id = applyAtBizNode("SA-2609-U02");
        assertThat(code(postAs(outsider, "/api/settle/pass", Map.of("id", id, "who", OWNER_A))))
                .isEqualTo("STL-0014");
        assertThat(applyStatus(id)).isEqualTo(1);
    }

    // ---------------------------------------------------------------- ② 名单内的人放行且记本人

    @Test
    @DisplayName("名单里任一位通过 → 推进到下一格, 留痕 who 就是他本人的显示名、节点是商务审批")
    @SuppressWarnings("unchecked")
    void listedBizOwnerPassesAndIsTheRecordedApprover() {
        bizOwners("[\"" + OWNER_A + "\",\"" + OWNER_B + "\"]", OWNER_A);
        String ownerB = login("u07_owner_b", OWNER_B);
        String id = applyAtBizNode("SA-2609-U03");
        assertThat(code(postAs(ownerB, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        assertThat(applyStatus(id)).as(OWNER_B + " 批完走一格").isEqualTo(2);
        List<Map<String, Object>> steps = steps(id);
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0)).containsEntry("node", "商务审批").containsEntry("who", OWNER_B);
    }

    @Test
    @DisplayName("名单缺审批人时拒、配上之后同一账号即放行 (证明拦的是数据缺口, 不是那个账号本身; V178 后缺口=人不在名单)")
    void fillingTheListOpensTheNode() {
        String owner = login("u07_owner_a", OWNER_A);
        String id = applyAtBizNode("SA-2609-U06");
        bizOwners("[\"" + OWNER_B + "\"]", OWNER_B);
        assertThat(code(postAs(owner, "/api/settle/pass", Map.of("id", id)))).isEqualTo("STL-0014");
        bizOwners("[\"" + OWNER_A + "\"]", OWNER_A);
        assertThat(code(postAs(owner, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
    }

    // ---------------------------------------------------------------- ③ 装死: 别家供应商探测

    @Test
    @DisplayName("P2 装死 (2026-11-01): 乙供应商联系人探测甲供应商的单打 /pass → STL-0001 不揭示存在性")
    void foreignSupplierProbeGetsNotFound() {
        bizOwners("[\"" + OWNER_A + "\"]", OWNER_A);
        // 乙供应商桩: insertSup 的联系人手机号写死 13800000000 (本类 BeforeEach 已占唯一键) ——
        // 直插带独立手机号的最小桩, 探测只吃 sup_contact.user_id 权威链
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, person_id_type, person_id_no, person_id_expiry,
                    status, created_at)
                OVERRIDING SYSTEM VALUE
                values (9161, '资格测供应商乙', 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, '身份证', '110000000000000000', DATE '2030-01-01', 0, now())
                """);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (9161, 9161, '乙联系人', '13900000916', 1, true, now())
                """);
        String contactB = login("u07_sup_contact_b", "资格测联系人乙");
        jdbc.update("update sup_contact set user_id = (select id from sys_user where username = ?) "
                + "where supplier_id = ?", "u07_sup_contact_b", 9161);
        String id = applyAtBizNode("SA-2609-U09");
        assertThat(code(postAs(contactB, "/api/settle/pass", Map.of("id", id))))
                .as("资格闸先判归属: 不再落 STL-0014 点名商务负责人 (单号存在性预言机)").isEqualTo("STL-0001");
        assertThat(applyStatus(id)).as("装死不揭示, 单子一动不动").isEqualTo(1);
        assertThat(stepCount(id)).as("也不许多出一条假留痕").isZero();
    }

    // ---------------------------------------------------------------- ④ 边界: admin 豁免 + 只管这一格

    @Test
    @DisplayName("admin 基线豁免拦截, 但留痕记的还是管理员本人 (不是商务名也不是角色名)")
    @SuppressWarnings("unchecked")
    void adminExemptButStepStillRecordsTheRealApprover() {
        bizOwners("[\"" + OWNER_B + "\"]", OWNER_B);
        String id = applyAtBizNode("SA-2609-U07");
        assertThat(code(post("/api/settle/pass", Map.of("id", id))))
                .as("admin 会话 (父类默认 cookie) 不许被数据缺口关在门外").isEqualTo("OK");
        List<Map<String, Object>> steps = steps(id);
        assertThat(steps.get(0)).containsEntry("who", SMOKE_NAME)
                .as("豁免只放开判定, 不改写操作人").doesNotContainEntry("who", OWNER_A);
    }

    @Test
    @DisplayName("D2 一格一身份: 供应商格 (status=2) 只认该单供应商联系人 —— 名单外商务持点也拦 STL-0019, 联系人本人过且推到总经办格")
    void supplierNodeGateDemandsTheSupplierContact() {
        bizOwners("[\"" + OWNER_A + "\"]", OWNER_A);
        String owner = login("u07_owner_a", OWNER_A);
        String id = applyAtBizNode("SA-2609-U08");
        assertThat(code(postAs(owner, "/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        // outsider 与联系人同持 act:settle.confirm, 差别只在 sup_contact.user_id 权威链 → 钉死身份闸判的不是点
        String outsider = login(OUTSIDER, OUTSIDER_NAME);
        assertThat(code(postAs(outsider, "/api/settle/pass", Map.of("id", id))))
                .as("供应商格身份闸 (D2 2d11224a): 联系人权威链之外, 功能点救不了").isEqualTo("STL-0019");
        assertThat(applyStatus(id)).as("被拦的推进不许把单子推走").isEqualTo(2);
        String contact = login(SUP_CONTACT, SUP_CONTACT_NAME);
        jdbc.update("update sup_contact set user_id = (select id from sys_user where username = ?) "
                + "where supplier_id = ?", SUP_CONTACT, 9101);
        assertThat(code(postAs(contact, "/api/settle/pass", Map.of("id", id))))
                .as("该单供应商联系人本人 = 供应商格的正当身份 (who 缺省回落会话名)").isEqualTo("OK");
        assertThat(applyStatus(id)).as("供应商格过后进总经办格").isEqualTo(3);
    }

    // ---------------------------------------------------------------- 夹具

    /** 挂 L2 判定用的项目商务名单 (数组列 + 单值兼容格) */
    private void bizOwners(String ownersJson, String single) {
        jdbc.update("update prj_project set biz_owners = ?::jsonb, biz_owner = ? where id = ?",
                ownersJson, single, projectId);
    }

    /** 直插一条停在「待商务审批」的申请 */
    private String applyAtBizNode(String code) {
        insertApply(9301, code, 9101, "资格测供应商", projectId, "2026-09", 1, 1, "镇江嘉创", 3, "100");
        insertLine(9301, "内容审核", "条", "100", "1", "100", "0");
        return code;
    }

    /** 对照角色: 基线 business + 载体带两个审批点 (写得过写闸, 只剩行级资格可判) */
    private void seedRole() {
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", ROLE);
        jdbc.update("delete from sys_role where role_key = ?", ROLE);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('商务审批资格测', ?, 998, 1, 0, false)", ROLE);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "'{\"base\":\"business\",\"points\":[\"menu:settle\",\"page:settle\","
                + "\"act:settle.bizApprove\",\"act:settle.confirm\",\"act:settle.reject\"]}'::jsonb "
                + "from sys_role r where r.role_key = ?", ROLE);
    }

    /** 建/复用账号并登录, 返回会话 Cookie (显示名即 L2 判定读的昵称) */
    private String login(String username, String nickname) {
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username = ?)", username);
        jdbc.update("delete from sys_user where username = ?", username);
        jdbc.update("insert into sys_user (username, nickname, password, user_type, status) "
                + "values (?, ?, ?, 0, 0)", username, nickname, passwordEncoder.encode(PW));
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?", Long.class, ROLE);
        jdbc.update("insert into sys_user_role (user_id, role_id) select id, ? from sys_user "
                + "where username = ?", roleId, username);
        return loginSession(username, PW);
    }

    /** 带指定会话的 POST (业务失败恒 200, 判码交给 envelope) */
    private String postAs(String session, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, session);
        headers.add(HttpHeaders.CONTENT_TYPE, "application/json");
        var resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private int applyStatus(String code) {
        Integer status = jdbc.queryForObject("select status from settle_apply where code = ?",
                Integer.class, code);
        return status == null ? -1 : status;
    }

    private long stepCount(String code) {
        return jdbc.queryForObject("select count(*) from settle_apply_step s "
                + "join settle_apply a on a.id = s.apply_id where a.code = ?", Long.class, code)
                .longValue();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> steps(String code) {
        return (List<Map<String, Object>>) applyRow(code).get("steps");
    }
}
