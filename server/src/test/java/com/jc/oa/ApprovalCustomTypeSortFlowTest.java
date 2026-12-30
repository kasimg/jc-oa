package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 模板列表手工排序端到端 (刀3 设计器 UX): 行拖拽全量 {formType, sort} 1..n 重排落库
 * (同事务) + 读序 sort 升 NULL 尾随 (尾段 form_type 升序, 新建模板 sort=NULL 排尾部)
 * + 幽灵行拒 (APR-1133)。列表壳/行拖拽交互归 web; 本测试只钉排序端点与读序契约。
 * 审批发起单源化刀起兼钉发起清单判据投影 (行 launchable) 与提交口停发拒因 (APR-1134)。
 */
class ApprovalCustomTypeSortFlowTest extends PersonnelFlowTestSupport {

    private static final String LIST_PATH = "/api/approval/customtype";
    private static final String SORT_PATH = "/api/approval/customtype/sort";

    @AfterEach
    void cleanSorts() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        // 同清 flow_def：物理删类型不留孤儿定义（V240 种子 2121 带发起范围 initiator，码位复用会先撞 APR-1094）
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
        jdbc.update("update hros_approval_custom_type set sort = null where sort is not null");
    }

    @Test
    @DisplayName("重排落库: 拖拽行 1..n 落库, 新建行 sort=NULL, 未传行 NULL 尾随按 form_type 升序")
    void reorderPersistsAndReadsBack() {
        // 新建模板: sort 落 NULL (排尾部)
        String created = post("/api/approval/customtype/save", Map.of("name", "排序冒烟"));
        assertThat(code(created)).isEqualTo("OK");
        int newType = Integer.parseInt(dataValue(created, "formType"));
        assertThat(jdbc.queryForObject(
                "select sort is null from hros_approval_custom_type where form_type = ? and deleted = false",
                Boolean.class, newType)).isTrue();

        // 拖拽: 新建行拖到最前, 内置 10 排第二, 其余行不传 (sort 保持 NULL)
        String sorted = post(SORT_PATH, Map.of("items", List.of(
                Map.of("formType", newType, "sort", 1),
                Map.of("formType", 10, "sort", 2))));
        assertThat(code(sorted)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select sort from hros_approval_custom_type where form_type = ? and deleted = false",
                Integer.class, newType)).isEqualTo(1);

        // 读序: 前 = sort 升; 尾 = NULL 行按 form_type 升序
        List<Map<String, Object>> rows = plainRows(get(LIST_PATH));
        List<Integer> order = rows.stream()
                .map(r -> ((Number) r.get("formType")).intValue()).toList();
        assertThat(order.subList(0, 2)).containsExactly(newType, 10);
        List<Integer> tail = order.subList(2, order.size());
        assertThat(tail).isEqualTo(tail.stream().sorted().toList());
    }

    @Test
    @DisplayName("发起清单投影 (V269): launchable = 自建型 enabled / 预设型 apply_hidden 取反; endRequired 单源类型枚举")
    void launchableAndEndRequiredProjection() {
        // 迁移置停发: 10 公出 + 薪酬三型 100/101/103 (夹具为多数用例放开了 10 号, 此处显式闭合)
        jdbc.update("update hros_approval_custom_type set apply_hidden = true where form_type = 10");
        assertThat(launchableOf(10)).as("公出停发").isFalse();
        assertThat(launchableOf(11)).as("出差可发起").isTrue();
        assertThat(launchableOf(100)).as("入职定薪停发 (入口在薪酬模块)").isFalse();
        assertThat(launchableOf(9)).as("请假可发起").isTrue();
        // 预设行 enabled 只作展示态, 不进 launchable 式: 停用 11 号后仍 launchable
        Integer presetId = jdbc.queryForObject("select id from hros_approval_custom_type "
                + "where form_type = 11 and deleted = false", Integer.class);
        jdbc.update("update hros_approval_custom_type set enabled = false where id = ?", presetId);
        assertThat(launchableOf(11)).as("预设行停用不改发起判据").isTrue();
        jdbc.update("update hros_approval_custom_type set enabled = true where id = ?", presetId);
        // 自建型 = 行 enabled 口径: 新建行 launchable true, 停用后 false
        String created = post("/api/approval/customtype/save", Map.of("name", "发起投影冒烟"));
        assertThat(code(created)).isEqualTo("OK");
        Integer newType = Integer.parseInt(dataValue(created, "formType"));
        assertThat(launchableOf(newType)).as("新建自建行可发起").isTrue();
        assertThat(endRequiredOf(newType)).as("自建型不自带止日").isFalse();
        assertThat(endRequiredOf(9)).as("请假要止日").isTrue();
        assertThat(endRequiredOf(11)).as("出差要止日").isTrue();
        assertThat(endRequiredOf(10)).as("公出止日可空").isFalse();
        jdbc.update("update hros_approval_custom_type set apply_hidden = false where form_type = 10");
    }

    @Test
    @DisplayName("提交口停发闸 (V269): apply_hidden=true 直投发起拒 APR-1134; 放开后照常发起")
    void hiddenTypeRejectsLaunch() {
        long approverId = idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
        jdbc.update("update hros_approval_custom_type set apply_hidden = true where form_type = 10");
        assertThat(code(post("/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "reason", "停发靶冒烟公出",
                "startDate", "2026-12-01"))))
                .as("停发类型直投提交口拒").isEqualTo("APR-1134");
        jdbc.update("update hros_approval_custom_type set apply_hidden = false where form_type = 10");
        assertThat(code(post("/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "reason", "放开停发后冒烟公出",
                "startDate", "2026-12-01"))))
                .as("放开停发闸后照常发起").isEqualTo("OK");
    }

    @Test
    @DisplayName("重提停发闸 (V269): 停发型历史驳回单重提拒 APR-1134; 放开后照常重提")
    void hiddenTypeRejectsResubmit() {
        long approverId = idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
        // 造一张 10 号驳回单 (夹具已放开停发闸, 故此处可正常发起再驳回)
        jdbc.update("update hros_approval_custom_type set apply_hidden = false where form_type = 10");
        String applied = post("/api/approval/form/apply", Map.of("formType", 10,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "reason", "重提靶冒烟公出", "startDate", "2026-12-01"));
        String oldId = dataValue(applied, "form.id");
        post("/api/approval/form/reject", Map.of("id", oldId, "comment", "驳回造靶"));
        // 停发后重提 → 拒
        jdbc.update("update hros_approval_custom_type set apply_hidden = true where form_type = 10");
        assertThat(code(post("/api/approval/form/resubmit", Map.of("id", oldId,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "reason", "停发后重提", "startDate", "2026-12-01"))))
                .as("停发型历史驳回单重提拒").isEqualTo("APR-1134");
        // 放开后重提 → 照常
        jdbc.update("update hros_approval_custom_type set apply_hidden = false where form_type = 10");
        assertThat(code(post("/api/approval/form/resubmit", Map.of("id", oldId,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "reason", "放开后重提", "startDate", "2026-12-01"))))
                .as("放开停发闸后照常重提").isEqualTo("OK");
    }

    /** 模板行 launchable 投影 (发起清单判据单源在服务端) */
    private boolean launchableOf(int formType) {
        return Boolean.TRUE.equals(rowOf(formType).get("launchable"));
    }

    /** 模板行 endRequired 投影 (ApprovalTypeEnum 单源) */
    private boolean endRequiredOf(int formType) {
        return Boolean.TRUE.equals(rowOf(formType).get("endRequired"));
    }

    private Map<String, Object> rowOf(int formType) {
        return plainRows(get(LIST_PATH)).stream()
                .filter(r -> String.valueOf(formType).equals(String.valueOf(r.get("formType"))))
                .findFirst().orElseThrow();
    }

    @Test
    @DisplayName("幽灵行拒: form_type 无未删行 APR-1133, 落库零副作用")
    void ghostRowRejected() {
        String rejected = post(SORT_PATH, Map.of("items", List.of(
                Map.of("formType", 1999999, "sort", 1))));
        assertThat(code(rejected)).isEqualTo("APR-1133");
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_approval_custom_type where sort is not null",
                Integer.class)).isZero();
    }
}
