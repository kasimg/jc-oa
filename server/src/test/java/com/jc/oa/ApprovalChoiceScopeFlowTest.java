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
 * 申请人自选范围端到端 (v4 切片 D, D12/T8/T9 机检半边): applicant_choice 叶配 choiceScope 后
 * flowdef 读口下发 needsChoice/choiceUserIds, apply 队列按 kind 收窄 (越界 APR-1149 点名);
 * kind 0 = 不限零新拒; 保存口形状闸 (kind 越界 / 有型无值) 显式拒。
 */
@Tag("data-safety")
class ApprovalChoiceScopeFlowTest extends PersonnelFlowTestSupport {

    private static final String TYPE_NAME = "申请人自选范围冒烟";
    private static final String DEF_NAME = "申请人自选范围定义";
    private static final String CUSTOM_TYPE_SAVE = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String FLOW_DEF_READ = "/api/approval/flowdef?formType=";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    private int formType;

    @BeforeEach
    void seedType() {
        formType = Integer.parseInt(dataValue(post(CUSTOM_TYPE_SAVE, Map.of(
                "name", TYPE_NAME, "controls", List.of("amount"))), "formType"));
    }

    @AfterEach
    void clean() {
        String own = "select form_type from hros_approval_custom_type "
                + "where name = '" + TYPE_NAME + "'";
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type in (" + own + "))");
        jdbc.update("delete from hros_approval_form where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_flow_def where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_custom_type where form_type in (" + own + ")");
    }

    @Test
    @DisplayName("D1/D3 kind=3: 读口 needsChoice=true + choiceUserIds=[成员]; 范围内通过, 越界 APR-1149 点名")
    void memberScopeEndToEnd() {
        saveDef(choiceScopeTree(3, List.of(apr02())));
        Map<String, Object> rows = flowDefRows();
        assertThat(rows.get("needsChoice")).isEqualTo(true);
        assertThat(idsOf(rows.get("choiceUserIds"))).containsExactly(apr02());

        String ok = apply(List.of(apr02()));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(stepApprovers(formId(ok))).containsExactly(apr02());

        String bad = apply(List.of(apr03()));
        assertThat(code(bad)).isEqualTo("APR-1149");
        assertThat(message(bad)).contains("审批王五").contains("不在「申请人自选」允许范围内");
    }

    @Test
    @DisplayName("D2 kind=0: choiceUserIds=null 且任意队列可提交 (行为同改前)")
    void unlimitedScopeEndToEnd() {
        saveDef(choiceScopeTree(0, List.of()));
        Map<String, Object> rows = flowDefRows();
        assertThat(rows.get("needsChoice")).isEqualTo(true);
        assertThat(rows.get("choiceUserIds")).isNull();
        assertThat(code(apply(List.of(apr03())))).isEqualTo("OK");
    }

    @Test
    @DisplayName("D3 保存口形状闸: kind 4 越界 / kind 1 空值 显式拒")
    void saveGatesRejected() {
        assertThatThrownBy(() -> saveDef(choiceScopeTree(4, List.of(apr02()))))
                .hasMessageContaining("自选范围类型码值非法");
        assertThatThrownBy(() -> saveDef(choiceScopeTree(1, List.of())))
                .hasMessageContaining("自选范围选定类型后必须提供值集合");
    }

    // ──── 夹具 ────

    /** 单 applicant_choice 审批叶; kind 0 只写型不写值, 1/2/3 型值成对 */
    private String choiceScopeTree(Integer kind, List<Long> values) {
        if (kind == 0) {
            return "[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"applicant_choice\","
                    + "\"choiceScopeKind\":0}]";
        }
        String csv = values.stream().map(String::valueOf)
                .collect(Collectors.joining("\",\""));
        String payload = values.isEmpty() ? "[]" : "[\"" + csv + "\"]";
        return """
            [{"kind":"approver","mode":"any","source":"applicant_choice",
              "choiceScopeKind":%d,"choiceScopeValues":%s}]
            """.formatted(kind, payload);
    }

    private void saveDef(String tree) {
        ApprovalFlowDefEntity saved = flowDefWriteService.save(
                new ApprovalFlowDefSaveRequest(formType, DEF_NAME, tree, null, null, true));
        assertThat(saved.getId()).isNotNull();
    }

    private String apply(List<Long> approverIds) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("approverUserIds", approverIds.stream().map(String::valueOf).toList());
        body.put("ccUserIds", List.of());
        body.put("reason", "申请人自选范围冒烟");
        body.put("startDate", "2026-02-01");
        return post(APPLY_PATH, body);
    }

    private long formId(String resp) {
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    private List<Long> stepApprovers(long formId) {
        return jdbc.queryForList("select approver_user_id from hros_approval_step "
                + "where form_id = ? and node_kind = 1 order by seq, id", Long.class, formId);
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

    private long apr02() {
        return idOf("select id from sys_user where username = 'seed_apr02'");
    }

    private long apr03() {
        return idOf("select id from sys_user where username = 'seed_apr03'");
    }
}