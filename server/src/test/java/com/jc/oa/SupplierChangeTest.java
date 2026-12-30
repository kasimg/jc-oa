package com.jc.oa;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import java.util.LinkedHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 变更双通道测试 (D-sup 契约 §2 /change-submit + /change-review) —— 提交不改主档、
 * 服务端算 fields diff、SUP-0007 无变更、confirm 回写+待完善置启用 (AGENTS 定稿修正 mock)、
 * reject 驳回留痕、已处理单复判 SUP-0014。
 */
public class SupplierChangeTest extends SupplierTestSupport {

    /** 建一个已完成初始 save 的启用档, 返回编号 */
    private String established(String name, long id) {
        insertSupplier(id, name, 0);
        post("/api/supplier/save", profileBody("S-0" + id, name));
        return "S-0" + id;
    }

    @Test
    void submitPersistsReqWithoutTouchingMainRecord() {
        String sid = established("变更档甲", 920);
        Map<String, Object> body = profileBody(sid, "变更档甲·供应商改");
        Map<String, Object> row = read(post("/api/supplier/change-submit", body), "$.data", Map.class);
        // 主档未被改动 (供应商视角提交即时不可见)
        assertThat(row).containsEntry("name", "变更档甲");
        // 审批单落库: code=SR+8 位 base36、state=待商务确认、fields diff 非空
        List<?> reqs = (List<?>) supplierRow(sid).get("changeReqs");
        assertThat(reqs).hasSize(1);
        Map<String, Object> req = (Map<String, Object>) reqs.get(0);
        assertThat((String) req.get("id")).matches("SR[0-9a-z]{8}");
        assertThat(req).containsEntry("state", "待商务确认").containsEntry("by", SMOKE_NAME);
        assertThat((List<?>) req.get("fields")).isNotEmpty();
        // 审批时间线两列: 未审批为空串 (F22 详情时间线读形状; reviewedByAcct 同列 V61)
        assertThat(req).containsEntry("reviewedBy", "").containsEntry("reviewedAt", "")
                .containsEntry("reviewedByAcct", "");
    }

    @Test
    void submitRejectsNoChangeWithSup0007() {
        String sid = established("变更档乙", 921);
        // 与主档完全相同的快照 → 无变更 (EP1 2026-10-16: 联系人全未动 = 逐字段零行, 纯空单口径不松动)
        assertThat(code(post("/api/supplier/change-submit", profileBody(sid, "变更档乙"))))
                .isEqualTo("SUP-0007");
    }

    /** 提交并回读首单 fields (EP1 联系人行形状用例共用) */
    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> submitFields(String sid, Map<String, Object> body) {
        Map<String, Object> row = read(post("/api/supplier/change-submit", body), "$.data", Map.class);
        return (List<Map<String, Object>>) ((Map<String, Object>) ((List<?>) row.get("changeReqs")).get(0))
                .get("fields");
    }

    /** profileBody 里 List.of 的不可变列表摘出来改 (泛型直断言一处收口) */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> cast(Object list) {
        return (List<Map<String, Object>>) list;
    }

    @Test
    void contactAdditionGetsSummaryRow() {
        String sid = established("变更档子", 980);
        Map<String, Object> body = profileBody(sid, "变更档子");
        List<Map<String, Object>> contacts = new ArrayList<>(cast(body.get("contacts")));
        contacts.add(Map.of("name", "联系人三", "phone", "13700000980", "role", "普通"));
        body.put("contacts", contacts);
        // 增一人 = 一行汇总: label「联系人 · 姓名」, from —, to「姓名 手机号 · 角色」
        assertThat(submitFields(sid, body)).containsExactlyInAnyOrder(
                Map.<String, Object>of("k", "contacts.13700000980", "label", "联系人 · 联系人三",
                        "from", "—", "to", "联系人三 13700000980 · 普通"));
    }

    @Test
    void contactRemovalGetsSummaryRow() {
        String sid = established("变更档丑", 981);
        insertContact(981, "联系人三", "1370000981", 3);
        // 删一人 = 同一汇总行反向: from 原内容串, to —
        assertThat(submitFields(sid, profileBody(sid, "变更档丑"))).containsExactlyInAnyOrder(
                Map.<String, Object>of("k", "contacts.1370000981", "label", "联系人 · 联系人三",
                        "from", "联系人三 1370000981 · 普通", "to", "—"));
    }

    @Test
    void contactEmailOnlyChangeIsNotSup0007() {
        // 只改联系人邮箱 (条数不变): 旧口径 SUP-0007 拒, EP1 起逐字段行放行 —— 本任务的目的所在
        String sid = established("变更档寅", 982);
        Map<String, Object> body = profileBody(sid, "变更档寅");
        ((Map<String, Object>) ((List<?>) body.get("contacts")).get(0)).put("email", "yi@jc.dev");
        assertThat(submitFields(sid, body)).containsExactly(
                Map.<String, Object>of("k", "contacts.13800000982.email", "label", "联系人 · 联系人一 · 邮箱",
                        "from", "—", "to", "yi@jc.dev"));
    }

    @Test
    void contactPhoneSwapIsRemovePlusAdd() {
        // 换手机号 = 删旧号 + 增新号两行 (phone 是身份键, 不做内容 diff)
        String sid = established("变更档卯", 983);
        Map<String, Object> body = profileBody(sid, "变更档卯");
        ((Map<String, Object>) ((List<?>) body.get("contacts")).get(1)).put("phone", "13700000983");
        assertThat(submitFields(sid, body)).containsExactly(
                Map.<String, Object>of("k", "contacts.13700000983", "label", "联系人 · 联系人二", "from", "—",
                        "to", "联系人二 13700000983 · 普通"),
                Map.<String, Object>of("k", "contacts.13900000983", "label", "联系人 · 联系人二",
                        "from", "联系人二 13900000983 · 普通", "to", "—"));
    }

    @Test
    void shellSubmitWithNoBusinessFieldIsSup0007() {
        // BP1 (2026-10-16): 壳档空单防线 —— 标量全缺省(键缺省=不改动)+contacts 与库中逐字段一致
        // (EP1 2026-10-16 起联系人按 phone 对位逐字段比, 角色也归一后比较) 时 diff 只剩壳档恒定追加的
        // 状态行, API 直发建不出只有状态行的空单, 拒 SUP-0007 且库里不落行。
        // 空 profile(不带 contacts)到不了这一层, 会被 ≥2 联系人规则先拦
        Map<String, Object> invited = invite("变更档壬邀约");
        String sid = (String) invited.get("id");
        // 序无关取数字段: invite 序顶过 999 后 code 是 S-9xxx (生产 %04d 不补零), replace("S-0","") 空转
        long pk = Long.parseLong(sid.substring(sid.indexOf('-') + 1));
        String phone1 = "138" + String.format("%08d", pk);
        String phone2 = "139" + String.format("%08d", pk);
        insertContact(pk, "联系人一", phone1, 1);
        insertContact(pk, "联系人二", phone2, 2);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", sid);
        body.put("contacts", List.of(
                Map.of("name", "联系人一", "phone", phone1, "role", "主对接人"),
                Map.of("name", "联系人二", "phone", phone2, "role", "备用对接人")));
        assertThat(code(post("/api/supplier/change-submit", body))).isEqualTo("SUP-0007");
        // 拦下来 = sup_change_req 不落行
        assertThat((List<?>) supplierRow(sid).get("changeReqs")).isEmpty();
    }

    @Test
    void confirmWritesBackAndActivatesPendingSupplier() {
        // 邀约空壳 (待完善) → 门户语义的初始完善快照提交 → 商务确认 → 置启用
        Map<String, Object> invited = invite("变更档丙邀约");
        String sid = (String) invited.get("id");
        Map<String, Object> body = profileBody(sid, "变更档丙邀约");
        Map<String, Object> submitted = read(post("/api/supplier/change-submit", body), "$.data", Map.class);
        assertThat(submitted).containsEntry("status", "待供应商完善");
        // BP1 (2026-10-16) 钉: 摘状态行只用于空单判定、不是删数据 —— 放行首填单 fields 仍含开闸状态行
        List<?> fields = (List<?>) ((Map<String, Object>) ((List<?>) submitted.get("changeReqs")).get(0)).get("fields");
        assertThat(fields.stream().anyMatch(f -> "status".equals(((Map<?, ?>) f).get("k"))))
                .as("壳档首填单 fields 应含状态行 待供应商完善→启用").isTrue();
        String reqCode = (String) ((Map<String, Object>) ((List<?>) submitted.get("changeReqs")).get(0)).get("id");
        Map<String, Object> reviewed = read(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm")), "$.data", Map.class);
        // AGENTS 定稿: 初始完善确认后即启用 (修正 mock 缺陷) + 主档生效 + 留痕
        assertThat(reviewed).containsEntry("status", "启用").containsEntry("name", "变更档丙邀约");
        List<?> logs = (List<?>) supplierRow(sid).get("logs");
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("field", "信息变更申请");
        assertThat(logs.stream().anyMatch(l -> {
            Map<String, Object> m = (Map<String, Object>) l;
            return "状态".equals(m.get("field")) && "待供应商完善".equals(m.get("from"))
                    && "启用".equals(m.get("to"));
        })).as("待完善→启用应有状态留痕").isTrue();
        // 审批单 → 已生效 + 审批人/时间回填 (详情时间线用); reviewedByAcct = reviewer_id 反查账号 (V61)
        Map<String, Object> req = (Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0);
        assertThat(req).containsEntry("state", "已生效");
        assertThat((String) req.get("reviewedBy")).isNotBlank();
        assertThat((String) req.get("reviewedAt")).isNotBlank();
        assertThat((String) req.get("reviewedByAcct")).isNotBlank();
    }

    @Test
    void rejectKeepsMainRecordAndLogsRejection() {
        String sid = established("变更档丁", 923);
        Map<String, Object> body = profileBody(sid, "变更档丁·供应商改");
        post("/api/supplier/change-submit", body);
        String reqCode = (String) ((Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0)).get("id");
        Map<String, Object> reviewed = read(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "reject", "reason", "营业执照已过期")), "$.data", Map.class);
        // 主档不动 + req→已驳回 + 留痕「变更申请 → 已驳回 (SRxx) · 原因：xxx」
        assertThat(reviewed).containsEntry("name", "变更档丁");
        Map<String, Object> req = (Map<String, Object>) ((List<?>) reviewed.get("changeReqs")).get(0);
        assertThat(req).containsEntry("state", "已驳回");
        assertThat((String) req.get("reviewedBy")).isNotBlank();
        assertThat((String) req.get("reviewedAt")).isNotBlank();
        assertThat((String) req.get("reviewedByAcct")).isNotBlank();
        // F106: 驳回原因随申请单下发 (供应商在「信息变更」页签看这一格知道该改什么)
        assertThat(req).containsEntry("rejectNote", "营业执照已过期");
        List<?> logs = (List<?>) reviewed.get("logs");
        assertThat((Map<String, Object>) logs.get(0)).containsEntry("field", "变更申请")
                .containsEntry("to", "已驳回 (" + reqCode + ") · 原因：营业执照已过期");
    }

    @Test
    void rejectWithoutReasonIsSup0010() {
        String sid = established("变更档己", 926);
        post("/api/supplier/change-submit", profileBody(sid, "变更档己·供应商改"));
        String reqCode = (String) ((Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0)).get("id");
        // 空白 reason (含纯空格) 与不带 reason 两向都拦: 只在前端弹窗判 = 绕过 UI 就能驳得无声无息
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "reject")))).isEqualTo("SUP-0010");
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "reject", "reason", "   ")))).isEqualTo("SUP-0010");
        // 拦下来 = 什么都没发生: 申请单仍在待商务确认、主档未动、库里没有这一行留痕
        Map<String, Object> req = (Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0);
        assertThat(req).containsEntry("state", "待商务确认").containsEntry("rejectNote", "");
        assertThat((String) supplierRow(sid).get("name")).isEqualTo("变更档己");
        // 补上原因即放行 (同一张单没有被前一次失败作废)
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "reject", "reason", "号码少一位")))).isEqualTo("OK");
    }

    @Test
    void confirmDoesNotRequireOrWriteReason() {
        String sid = established("变更档庚", 927);
        post("/api/supplier/change-submit", profileBody(sid, "变更档庚·供应商改"));
        String reqCode = (String) ((Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0)).get("id");
        Map<String, Object> reviewed = read(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm", "reason", "确认时带原因也不该落库")),
                "$.data", Map.class);
        Map<String, Object> req = (Map<String, Object>) ((List<?>) reviewed.get("changeReqs")).get(0);
        // confirm 忽略 reason: 申请单读回空串, 且 MP NOT_NULL 不会把已有 note 改写成空
        assertThat(req).containsEntry("state", "已生效").containsEntry("rejectNote", "");
    }

    @Test
    void reReviewingHandledReqIsSup0002() {
        String sid = established("变更档戊", 924);
        post("/api/supplier/change-submit", profileBody(sid, "变更档戊·供应商改"));
        String reqCode = (String) ((Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0)).get("id");
        post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "reject", "reason", "先驳一次"));
        String again = post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm"));
        assertThat(code(again)).isEqualTo("SUP-0014");
    }

    @Test
    void fileItemsCarryUploadPathThroughConfirm() {
        // L11 [批2·1]: /file/upload 落盘后的 path 随 change-submit files 进快照,
        // confirm 走 rewriteFiles 落 sup_file.path; 不带 path 的历史行落 NULL、读侧归一空串
        String sid = established("变更档辛", 928);
        Map<String, Object> body = profileBody(sid, "变更档辛·供应商改");
        body.put("licenseFiles", List.of(
                Map.of("name", "执照.pdf", "size", 64000, "path", "supplier/202610/aaaaaaaaaaaa_执照.pdf"),
                Map.of("name", "历史件.jpg", "size", 1)));
        post("/api/supplier/change-submit", body);
        String reqCode = (String) ((Map<String, Object>)
                ((List<?>) supplierRow(sid).get("changeReqs")).get(0)).get("id");
        read(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm")), "$.code", String.class);
        List<?> files = (List<?>) supplierRow(sid).get("licenseFiles");
        assertThat(files).isEqualTo(List.of(
                Map.of("name", "执照.pdf", "size", 64000, "path", "supplier/202610/aaaaaaaaaaaa_执照.pdf"),
                Map.of("name", "历史件.jpg", "size", 1, "path", "")));
        assertThat(jdbc.queryForObject(
                "select coalesce(path, '<null>') from sup_file where name = '历史件.jpg'", String.class))
                .isEqualTo("<null>");
    }

    @Test
    void longBaseFileNamesSurviveChangeConfirm() {
        // V290: 留痕值改 text —— V9 的 VARCHAR(500) 撞 20 个附件名顿号串 (~590 字) 时确认事务整体回滚
        String sid = established("变更档癸", 929);
        Map<String, Object> body = profileBody(sid, "变更档癸·供应商改");
        List<Map<String, Object>> bases = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            bases.add(Map.of("name", "基地展示附件-现场照片-" + i + "-加盖公章的清晰扫描件.jpg", "size", 1));
        }
        body.put("bases", bases);
        String submitted = post("/api/supplier/change-submit", body);
        assertThat(code(submitted)).isEqualTo("OK");
        Map<String, Object> req = (Map<String, Object>) ((List<?>) supplierRow(sid).get("changeReqs")).get(0);
        Map<String, Object> baseField = ((List<Map<String, Object>>) req.get("fields")).stream()
                .filter(f -> "基地展示（附件）".equals(f.get("label"))).findFirst().orElseThrow();
        // diff 侧不截断: to 是 20 个文件名的顿号串
        assertThat(((String) baseField.get("to")).length()).isGreaterThan(500);
        String confirmed = post("/api/supplier/change-review",
                Map.of("id", sid, "req", req.get("id"), "action", "confirm"));
        assertThat(code(confirmed)).isEqualTo("OK");
        Map<String, Object> reviewed = read(confirmed, "$.data", Map.class);
        assertThat((Map<String, Object>) ((List<?>) reviewed.get("changeReqs")).get(0))
                .containsEntry("state", "已生效");
        assertThat((List<?>) reviewed.get("bases")).hasSize(20);
        // 留痕落库不截断 (改造前这里 varchar(500) 抛错 → 确认事务回滚)
        assertThat(jdbc.queryForObject("select length(new_value) from sup_change_log"
                + " where supplier_id = ? and field_key = '基地展示（附件）' order by id desc limit 1",
                Integer.class, 929L)).isGreaterThan(500);
    }
}
