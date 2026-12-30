package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 自选追加范围端到端 (任务计划-审批自选追加范围 §3.1/§3.2): 树上 allowAppend 节点配
 * appendScopeKind/appendScopeValues 后, apply 的 approverUserIds/ccUserIds 按各自队列
 * 范围并集校验 (越界 APR-1135/1136 点名); 范围内通过; 多节点并集; 任一未配 = 队列不限;
 * 存量无键树零新拒; flowdef 读口下发后端展开后的允许集 (null = 不限)。
 */
@Tag("data-safety")
class ApprovalAppendScopeFlowTest extends PersonnelFlowTestSupport {

    private static final String TYPE_NAME = "自选追加范围冒烟";
    private static final String DEF_NAME = "自选追加范围定义";
    private static final String CUSTOM_TYPE_SAVE = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String FLOW_DEF_READ = "/api/approval/flowdef?formType=";
    private static final String LABEL_NAME = "自选追加范围测试标签";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    private int formType;
    private long labelId;
    private long outUserId;

    @BeforeEach
    void seedTypeAndFixtures() {
        formType = Integer.parseInt(dataValue(post(CUSTOM_TYPE_SAVE, Map.of(
                "name", TYPE_NAME, "controls", List.of("amount"))), "formType"));
        outUserId = ensureUser("append_scope_out", "范围外测试员", SMOKE_PASSWORD);
        Long existing = jdbc.queryForObject("select coalesce((select id from hros_employee_label "
                + "where label_name = ? and deleted = false), 0)", Long.class, LABEL_NAME);
        labelId = existing == 0 ? insertLabel() : existing;
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_emp_label_rel where label_id = ?", labelId);
        jdbc.update("delete from hros_employee_label where id = ?", labelId);
        String own = "select form_type from hros_approval_custom_type "
                + "where name = '" + TYPE_NAME + "'";
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type in (" + own + "))");
        jdbc.update("delete from hros_approval_form where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_flow_def where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_custom_type where form_type in (" + own + ")");
    }

    @Test
    @DisplayName("AS01 审批范围 kind=3: 范围内通过; 越界 APR-1135 且点名 (按请求序)")
    void approverMemberScope() {
        saveDef(membersScopeTree(apr01(), 3, List.of(apr02())));
        String ok = apply(List.of(apr02()), List.of());
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(approverIds(formId(ok))).containsExactly(apr01(), apr02());

        String bad = apply(List.of(outUserId, apr03()), List.of());
        assertThat(code(bad)).isEqualTo("APR-1135");
        assertThat(message(bad)).as("越界人名全点名, 按请求队列序顿号连")
                .contains("范围外测试员、审批王五").contains("不在允许范围内");
    }

    @Test
    @DisplayName("AS02 抄送范围 kind=3: 范围内通过 (配置∪自选留痕); 越界 APR-1136")
    void ccMemberScope() {
        saveDef("""
            [{"kind":"approver","mode":"any","source":"members","userIds":["%d"]},
             {"kind":"cc","source":"members","userIds":["%d"],"allowAppend":true,
              "appendScopeKind":3,"appendScopeValues":["%d"]}]
            """.formatted(apr01(), apr02(), apr03()));
        String ok = apply(List.of(), List.of(apr03()));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(stepApprovers(formId(ok), 2)).containsExactly(apr02(), apr03());

        String bad = apply(List.of(), List.of(outUserId));
        assertThat(code(bad)).isEqualTo("APR-1136");
        assertThat(message(bad)).contains("范围外测试员");
    }

    @Test
    @DisplayName("AS03 多节点并集: {甲}∪{乙} 两值均过")
    void multiNodeUnion() {
        saveDef("""
            [{"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true,"appendScopeKind":3,"appendScopeValues":["%d"]},
             {"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true,"appendScopeKind":3,"appendScopeValues":["%d"]}]
            """.formatted(apr01(), apr02(), apr01(), apr03()));
        assertThat(code(apply(List.of(apr02(), apr03()), List.of()))).isEqualTo("OK");
    }

    @Test
    @DisplayName("AS04 同类节点任一未配范围 = 该队列不限 (零新拒)")
    void unconfiguredNodeMeansUnlimited() {
        saveDef("""
            [{"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true},
             {"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true,"appendScopeKind":3,"appendScopeValues":["%d"]}]
            """.formatted(apr01(), apr02(), apr03()));
        assertThat(code(apply(List.of(apr02()), List.of()))).as("配置节点范围外也放行")
                .isEqualTo("OK");
    }

    @Test
    @DisplayName("AS05 存量树无 appendScope 键: apply 零新拒 (审批/抄送队列全放行)")
    void legacyTreeNoNewReject() {
        saveDef(membersScopeTree(apr01(), null, List.of()));
        String resp = apply(List.of(apr02()), List.of(apr03()));
        assertThat(code(resp)).isEqualTo("OK");
        assertThat(approverIds(formId(resp))).containsExactly(apr01(), apr02());
    }

    @Test
    @DisplayName("AS06 审批范围 kind=1 部门含下级: 子树成员过, 子树外 APR-1135")
    void deptSubtreeScope() {
        saveDef(membersScopeTree(apr01(), 1, List.of(deptTech)));
        assertThat(code(apply(List.of(apr02()), List.of()))).as("李四在技术部子树内")
                .isEqualTo("OK");
        assertThat(code(apply(List.of(outUserId), List.of()))).as("无部门用户不在子树")
                .isEqualTo("APR-1135");
    }

    @Test
    @DisplayName("AS07 审批范围 kind=2 标签: 绑标签成员过, 未绑 APR-1135")
    void tagScope() {
        bindLabel(apr01());
        saveDef(membersScopeTree(apr01(), 2, List.of(labelId)));
        assertThat(code(apply(List.of(apr01()), List.of()))).isEqualTo("OK");
        assertThat(code(apply(List.of(apr02()), List.of()))).as("李四未绑标签").isEqualTo("APR-1135");
    }

    @Test
    @DisplayName("AS08 flowdef 读口: 成员/标签范围各展开到位")
    void flowDefReadExposesExpandedScope() {
        bindLabel(apr01());
        saveDef("""
            [{"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true,"appendScopeKind":3,"appendScopeValues":["%d"]},
             {"kind":"cc","source":"members","userIds":["%d"],"allowAppend":true,
              "appendScopeKind":2,"appendScopeValues":["%d"]}]
            """.formatted(apr01(), apr02(), apr01(), labelId));
        Map<String, Object> rows = flowDefRows();
        assertThat(rows).containsKeys("def", "approverUserIds", "ccUserIds");
        assertThat(idsOf(rows.get("approverUserIds"))).containsExactly(apr02());
        assertThat(idsOf(rows.get("ccUserIds"))).as("标签范围展开为绑标签成员")
                .containsExactly(apr01());
    }

    @Test
    @DisplayName("AS09 flowdef 读口 kind=1 部门展开 + 未配范围两键为 null")
    void flowDefReadDeptExpansionAndNullScope() {
        saveDef(membersScopeTree(apr01(), 1, List.of(deptTech)));
        List<Long> deptIds = idsOf(flowDefRows().get("approverUserIds"));
        assertThat(deptIds).contains(apr01(), apr02()).doesNotContain(outUserId);

        saveDef(membersScopeTree(apr01(), null, List.of()));
        Map<String, Object> rows = flowDefRows();
        assertThat(rows).containsKeys("approverUserIds", "ccUserIds");
        assertThat(rows.get("approverUserIds")).as("未配范围 = 不限").isNull();
        assertThat(rows.get("ccUserIds")).as("无抄送 allowAppend 节点 = 不限").isNull();
    }

    @Test
    @DisplayName("AS10 保存口闸: 非法码 9 / 有型无值 显式拒")
    void saveGatesRejected() {
        assertThatThrownBy(() -> saveDef(membersScopeTree(apr01(), 9, List.of(apr02()))))
                .hasMessageContaining("追加范围类型码值非法");
        assertThatThrownBy(() -> saveDef("""
            [{"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true,"appendScopeKind":1,"appendScopeValues":[]}]
            """.formatted(apr01())))
                .hasMessageContaining("必须提供值集合");
    }

    // ──── 夹具 ────

    /** 单审批节点树; scopeKind 非 null 时写范围载荷 (values id 串) */
    private String membersScopeTree(long approverId, Integer scopeKind, List<Long> values) {
        if (scopeKind == null) {
            return """
                [{"kind":"approver","mode":"any","source":"members","userIds":["%d"],
                  "allowAppend":true}]
                """.formatted(approverId);
        }
        String csv = values.stream().map(String::valueOf)
                .collect(Collectors.joining("\",\""));
        return """
            [{"kind":"approver","mode":"any","source":"members","userIds":["%d"],
              "allowAppend":true,"appendScopeKind":%d,"appendScopeValues":["%s"]}]
            """.formatted(approverId, scopeKind, csv);
    }

    private void saveDef(String tree) {
        ApprovalFlowDefEntity saved = flowDefWriteService.save(
                new ApprovalFlowDefSaveRequest(formType, DEF_NAME, tree, null, null, true));
        assertThat(saved.getId()).isNotNull();
    }

    private String apply(List<Long> approverIds, List<Long> ccIds) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("approverUserIds", approverIds.stream().map(String::valueOf).toList());
        body.put("ccUserIds", ccIds.stream().map(String::valueOf).toList());
        body.put("reason", "自选追加范围冒烟");
        body.put("startDate", "2026-02-01");
        return post(APPLY_PATH, body);
    }

    private long formId(String resp) {
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    private List<Long> approverIds(long formId) {
        return stepApprovers(formId, 1);
    }

    /** 指定 node_kind (1 审批 / 2 抄送) 的 step 审批人 id (按 seq 序) */
    private List<Long> stepApprovers(long formId, int nodeKind) {
        return jdbc.queryForList("select approver_user_id from hros_approval_step "
                + "where form_id = ? and node_kind = ? order by seq, id", Long.class,
                formId, nodeKind);
    }

    private Map<String, Object> flowDefRows() {
        String body = get(FLOW_DEF_READ + formType);
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.rows", Map.class);
    }

    /** JSON 数字数组 → Long 列表 (null 折空) */
    private static List<Long> idsOf(Object raw) {
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().map(v -> Long.valueOf(String.valueOf(v))).toList();
    }

    private static String message(String json) {
        return JsonPath.parse(json).read("$.message", String.class);
    }

    private long insertLabel() {
        jdbc.update("insert into hros_employee_label (label_name, disabled, employee_number) "
                + "values (?, false, 0)", LABEL_NAME);
        return idOf("select id from hros_employee_label where label_name = '" + LABEL_NAME
                + "' and deleted = false");
    }

    private void bindLabel(long sysUserId) {
        jdbc.update("insert into hros_emp_label_rel (label_id, employee_id) "
                + "select ?, id from hros_employee where sys_user_id = ? and deleted = false",
                labelId, sysUserId);
    }

    private long apr01() {
        return idOf("select id from sys_user where username = 'seed_apr01'");
    }

    private long apr02() {
        return idOf("select id from sys_user where username = 'seed_apr02'");
    }

    private long apr03() {
        return idOf("select id from sys_user where username = 'seed_apr03'");
    }
}