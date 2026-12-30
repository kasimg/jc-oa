package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.factory.ApprovalFactory;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.HashMap;

/**
 * 审批控件化重构端到端 (统一模板载体): V174 预设组件行读口注入 (19 行 + 字段能力表枚举
 * 单源) + 刀2 预设行表单闸 (白名单字段改名 / 通用控件增删放行, 组件身份与删除恒锁
 * APR-1102 / APR-1101) + 组件绑定生命周期 (新建即绑 / 解绑重绑 / 拒换 / 未知键拒) +
 * 存量自建行原位不受影响 + 绑定三控件 (member/dept/leaveType) 发起值闸 (存在性投影,
 * APR-1099 带控件名)。
 */
class ApprovalComponentPresetFlowTest extends PersonnelFlowTestSupport {

    private static final String LIST_PATH = "/api/approval/customtype";
    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String TOGGLE_PATH = "/api/approval/customtype/toggle";
    private static final String DELETE_PATH = "/api/approval/customtype/delete";
    private static final String APPLY_PATH = "/api/approval/form/apply";

    @Autowired
    private ApprovalFactory factory;

    /** V174 预设行: 内置 19 码各一 (名字/启停/表单会被用例改, 行集与 component 键不随测试变)。
     *  V247 的 2100 报销行同为预设, 但它归 reim 域的测试自播种断言 (本类清 2000+ 会带走它) */
    private static final List<Integer> PRESET_TYPES = List.of(
            1, 2, 3, 4, 9, 10, 11, 12, 13, 30, 32, 40, 41, 42, 43, 44, 100, 101, 103);

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        // 同清 flow_def：物理删类型不留孤儿定义（V240 种子 2121 带发起范围 initiator，码位复用会先撞 APR-1094）
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
        // 预设行用例复位：本类仅改写 leave 预设行，不可误清 V267 资产领用 (form_type=40, assetIssue) 的 lines 种子控件
        jdbc.update("update hros_approval_custom_type set enabled = true, "
                + "ext = '{\"controls\":[],\"meta\":{}}'::jsonb "
                + "where preset = true and component = 'leave'");
    }

    @Test
    @DisplayName("补卡字段能力表: 卡类型/班段只读自动带出 (input=false), 名称/必填锁死语义照旧")
    @SuppressWarnings("unchecked")
    void patchCardFieldsReadonly() {
        Map<String, Object> patch = byComponent(plainRows(get(LIST_PATH)), "patchCard");
        List<Map<String, Object>> fields = (List<Map<String, Object>>) patch.get("fields");
        assertThat(fields).hasSize(4);
        assertThat(fieldOf(fields, "workDate"))
                .containsEntry("name", "补卡日期").containsEntry("input", true);
        assertThat(fieldOf(fields, "punchedAt"))
                .containsEntry("name", "补卡时刻").containsEntry("input", true);
        assertThat(fieldOf(fields, "punchType"))
                .as("卡类型由服务端就近推导, 发起页只读带出")
                .containsEntry("name", "卡类型").containsEntry("renameable", false)
                .containsEntry("requiredLocked", true).containsEntry("input", false);
        assertThat(fieldOf(fields, "stageNo"))
                .as("班段按当日班次只读展示 (必填可勾语义照旧)")
                .containsEntry("name", "班段").containsEntry("renameable", false)
                .containsEntry("requiredLocked", false).containsEntry("input", false);
    }

    private Map<String, Object> fieldOf(List<Map<String, Object>> fields, String key) {
        return fields.stream().filter((f) -> key.equals(f.get("key"))).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("读口注入: 19 预设行 + 请假字段能力表 (请假类型可改名, 起止/时长锁死) + 自建行不受影响")
    void presetRowsInjected() {
        List<Map<String, Object>> rows = plainRows(get(LIST_PATH));
        // 只断言组件预设行 (component 非空): V247 的 2100 报销行同为预设但无组件,
        // 且本类 @AfterEach 清 2000+ 段 (行在不在取决于执行顺序), 不能进这条名单
        List<Long> presetTypes = rows.stream()
                .filter((r) -> Boolean.parseBoolean(String.valueOf(r.get("preset")))
                        && r.get("component") != null)
                .map((r) -> Long.parseLong(String.valueOf(r.get("formType"))))
                .sorted()
                .toList();
        assertThat(presetTypes).containsExactlyElementsOf(
                PRESET_TYPES.stream().map(Integer::longValue).sorted().toList());

        Map<String, Object> leave = byComponent(rows, "leave");
        assertThat(leave.get("controls")).as("未编辑预设行通用控件为空").isEqualTo(List.of());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fields = (List<Map<String, Object>>) leave.get("fields");
        assertThat(fields.stream().map((f) -> f.get("key") + "=" + f.get("name")).toList())
                .as("半天档退出字段表 (载荷键 startSlot/endSlot 照旧)")
                .containsExactly("leaveType=请假类型", "startDate=开始时间", "endDate=结束时间",
                        "duration=请假时长");
        assertThat(fields.get(0)).containsEntry("renameable", true);
        assertThat(fields.stream().filter((f) -> "leaveType".equals(f.get("key")))
                .allMatch((f) -> Boolean.parseBoolean(String.valueOf(f.get("renameable")))))
                .as("请假组件仅请假类型可改名 (用户精修拍板)").isTrue();
        assertThat(fields.stream().filter((f) -> !"leaveType".equals(f.get("key")))
                .noneMatch((f) -> Boolean.parseBoolean(String.valueOf(f.get("renameable")))))
                .as("其余字段名锁死").isTrue();
        assertThat(fieldOf(fields, "duration")).as("时长为折算展示字段").containsEntry("input", false);

        // 自建行原位: component/preset 缺省, 读口照旧
        String saved = post(SAVE_PATH, Map.of("name", "自建对照", "controls", List.of("amount")));
        assertThat(code(saved)).isEqualTo("OK");
        List<Map<String, Object>> after = plainRows(get(LIST_PATH));
        Map<String, Object> custom = after.stream()
                .filter((r) -> "自建对照".equals(r.get("name")))
                .findFirst().orElseThrow();
        assertThat(custom.get("component")).isNull();
        assertThat(Boolean.parseBoolean(String.valueOf(custom.get("preset")))).isFalse();
    }

    @Test
    @DisplayName("预设行表单闸: 白名单改名与通用控件放行 / 锁名拒 / 类型名锁死 APR-1148 (备注仍可改)")
    void presetFormEditable() {
        long presetId = presetLeaveId();

        String edited = post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId),
                "name", "请假",
                "controls", List.of("text"),
                "meta", Map.of(
                        "text", Map.of("name", "合同编号"),
                        "leaveType", Map.of("name", "事由类型"))));
        assertThat(code(edited)).as("预设行表单编辑放行 (刀2 开闸)").isEqualTo("OK");
        assertLeaveForm("text", "合同编号", "事由类型", "开始时间");

        assertThat(post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId), "name", "请假",
                "controls", List.of("text"),
                "meta", Map.of("startDate", Map.of("name", "开始时间")))))
                .as("锁名字段提交改名拒").contains("名称不可修改");

        assertThat(post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId), "name", "请假（含年假）", "remark", "改备注")))
                .as("v4 D6: 预设行类型名锁死 (名称以代码枚举为准)").contains("预设流程的类型名称不可修改");
        assertThat(code(post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId), "name", "请假", "remark", "改备注"))))
                .as("同名重存 (只改备注) 照旧放行").isEqualTo("OK");

        String off = post(TOGGLE_PATH, Map.of("id", String.valueOf(presetId), "enabled", false));
        assertThat(code(off)).isEqualTo("OK");
        // 停用预设行不接发起闸 (内置型分叉在 type==null 才查 custom_type 表): Factory 直调
        // 钉行为 —— 请假 9 类型闸零影响 (不抛 TYPE_INVALID / CUSTOM_TYPE_INVALID)
        var req = new ApprovalApplyRequest(9,
                List.of(String.valueOf(selfId())), null, "停用预设行不拦内置发起",
                "2026-02-01", "2026-02-02", null, null, null, List.of(), null, null, List.of(), null, null, null);
        var form = factory.form(req, selfId());
        assertThat(form.getFormType()).isEqualTo(9);
    }

    /** 列表读回断言请假预设行表单: 通用控件清单 / 白名单字段改名 / 锁名字段折枚举默认名 */
    @SuppressWarnings("unchecked")
    private void assertLeaveForm(String control, String controlName,
            String renamed, String lockedDefault) {
        Map<String, Object> leave = byComponent(plainRows(get(LIST_PATH)), "leave");
        assertThat(leave.get("controls")).isEqualTo(List.of(control));
        Map<String, Object> meta = (Map<String, Object>) leave.get("meta");
        assertThat((Map<String, Object>) meta.get("leaveType"))
                .as("白名单字段改名生效").containsEntry("name", renamed);
        assertThat((Map<String, Object>) meta.get("startDate"))
                .as("锁名字段折枚举默认名").containsEntry("name", lockedDefault);
        assertThat((Map<String, Object>) meta.get(control))
                .as("通用控件设置并存").containsEntry("name", controlName);
    }

    @Test
    @DisplayName("预设行组件身份与删除恒锁: 同键重复添加拒 / 换绑解绑拒 APR-1102 / 删除拒 APR-1101")
    void presetComponentIdentityLocked() {
        long presetId = presetLeaveId();

        assertThat(post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId), "name", "请假",
                "controls", List.of("leaveType"))))
                .as("组件自带字段键不可重复添加为通用控件").contains("已随业务组件自带");
        assertThat(post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId), "name", "请假", "component", "outing")))
                .as("预设组件不可换绑").contains("业务组件绑定不可更换");
        assertThat(post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId), "name", "请假", "component", "")))
                .as("预设组件不可解绑").contains("业务组件绑定不可更换");
        assertThat(post(DELETE_PATH, Map.of("id", String.valueOf(presetId))))
                .contains("系统预设组件不可删除");
    }

    @Test
    @DisplayName("组件绑定生命周期: 新建即绑 / 拒换 / 解绑重绑 / 未知键拒")
    void componentBindingLifecycle() {
        String saved = post(SAVE_PATH, Map.of("name", "请假外勤版", "component", "leave"));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        assertThat(formType).as("用户行仍 2000+ 发号").isGreaterThanOrEqualTo(2000);

        List<Map<String, Object>> rows = plainRows(get(LIST_PATH));
        Map<String, Object> bound = rows.stream()
                .filter((r) -> "请假外勤版".equals(r.get("name")))
                .findFirst().orElseThrow();
        assertThat(bound.get("component")).isEqualTo("leave");
        assertThat(Boolean.parseBoolean(String.valueOf(bound.get("preset")))).isFalse();
        assertThat(bound.get("fields")).as("自定义行绑组件同样注入字段能力表").isNotNull();

        String id = String.valueOf(idOf(
                "select id from hros_approval_custom_type where form_type = " + formType));
        assertThat(post(SAVE_PATH, Map.of("id", id, "name", "请假外勤版", "component", "outing")))
                .contains("业务组件绑定不可更换");
        assertThat(post(SAVE_PATH, Map.of("id", id, "name", "请假外勤版", "component", "nope")))
                .contains("未知业务组件");

        assertThat(code(post(SAVE_PATH, Map.of("id", id, "name", "请假外勤版", "component", ""))))
                .as("组整体可移除: 解绑放行").isEqualTo("OK");
        assertThat(byName(plainRows(get(LIST_PATH)), "请假外勤版").get("component")).isNull();
        assertThat(code(post(SAVE_PATH, Map.of("id", id, "name", "请假外勤版", "component", "leave"))))
                .as("解绑后可重绑").isEqualTo("OK");
    }

    @Test
    @DisplayName("绑定三控件发起值闸: 存在过 / 不存在 APR-1099 带控件名")
    void boundControlValueGate() {
        String saved = post(SAVE_PATH, Map.of(
                "name", "绑定三控件冒烟",
                "controls", List.of("member", "dept", "leaveType")));
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        long memberId = selfId();
        long deptId = deptTech;

        String okExt = String.format(
                "{\"ctrls\":[{\"k\":\"member\",\"v\":\"%d\"},{\"k\":\"dept\",\"v\":\"%d\"},"
                        + "{\"k\":\"leaveType\",\"v\":\"1\"}]}",
                memberId, deptId);
        assertThat(code(post(APPLY_PATH, withExt(base(formType), okExt)))).isEqualTo("OK");

        rejectContains(formType,
                String.format("{\"ctrls\":[{\"k\":\"member\",\"v\":\"%d\"}]}", memberId + 9_000_000),
                "选择的成员不存在");
        rejectContains(formType,
                String.format("{\"ctrls\":[{\"k\":\"dept\",\"v\":\"%d\"}]}", deptId + 9_000_000),
                "选择的部门不存在");
        rejectContains(formType,
                "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"99\"}]}", "选择的假期类型不存在");
        rejectContains(formType,
                "{\"ctrls\":[{\"k\":\"dept\",\"v\":\"not-a-number\"}]}", "选择的部门不存在");
    }

    private long presetLeaveId() {
        return idOf("select id from hros_approval_custom_type "
                + "where component = 'leave' and preset = true and deleted = false");
    }

    private Map<String, Object> byComponent(List<Map<String, Object>> rows, String key) {
        return rows.stream().filter((r) -> key.equals(r.get("component"))).findFirst().orElseThrow();
    }

    private Map<String, Object> byName(List<Map<String, Object>> rows, String name) {
        return rows.stream().filter((r) -> name.equals(r.get("name"))).findFirst().orElseThrow();
    }

    /** 基础发起载荷 (自审链绕无路由 APR-1072) */
    private Map<String, Object> base(int formType) {
        return Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "绑定控件冒烟",
                "startDate", "2026-02-01");
    }

    private void rejectContains(int formType, String ext, String expected) {
        assertThat(post(APPLY_PATH, withExt(base(formType), ext))).contains(expected);
    }

    private Map<String, Object> withExt(Map<String, Object> base, String ext) {
        Map<String, Object> body = new HashMap<>(base);
        body.put("ext", ext);
        return body;
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
