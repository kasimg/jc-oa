package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.service.support.ApprovalComponentFieldGate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 内置型组件描述字段必填闸 (审批表单与流程整理 v5 切片 C, D6 范围收敛): 设计器给白名单
 * 描述字段勾必填 (行 ext.meta.required) 时, 发起口按控件必填同句 APR-1099「请填写「字段名」」
 * 拦空值, 改名上屏; 未勾 = 行为照旧; 离职 leaveType 等白名单外字段不被误伤。
 * <p>预设行 meta 注入走设计器同一保存口 (customtype/save 预设行可改字段名/必填), 例前存
 * ext 原文、例后原样还原 —— 可重复跑且不影响同 fork 兄弟用例。请假通过用例需真员工
 * (考勤组 + 部门负责人链), 夹具复用 AttendanceTestSupport (其本身继承 PersonnelFlowTestSupport)。
 */
class ApprovalComponentFieldRequiredFlowTest extends AttendanceTestSupport {

    private static final int LEAVE_FORM_TYPE = 9;
    private static final int RESIGN_FORM_TYPE = 3;
    private static final int ASSET_RETURN_FORM_TYPE = 42;
    private static final int ASSET_REPAIR_FORM_TYPE = 43;
    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String REASON_PREFIX = "组件字段必填冒烟";
    private static final String NOTE_NAME = "备注";
    private static final String LEAVE_START = "2026-03-02";

    /** 预设行 ext 原文 (例前存, 例后还原) */
    private final Map<Integer, String> presetExt = new LinkedHashMap<>();

    /** 资产两型流程定义树原文 (V168 种子 = dept_leader, 测试库无员工桥解析不出人;
     *  照 AssetApprovalWriteBackFlowTest 画布保存语义例内指自选人, 例后还原) */
    private final Map<Integer, String> flowTree = new LinkedHashMap<>();

    @BeforeEach
    void rememberPresetExtAndPointAssetDefs() {
        for (int formType : List.of(LEAVE_FORM_TYPE, ASSET_RETURN_FORM_TYPE,
                ASSET_REPAIR_FORM_TYPE)) {
            presetExt.put(formType, jdbc.queryForObject(
                    "select ext::text from hros_approval_custom_type where form_type = ? "
                            + "and deleted = false", String.class, formType));
        }
        String tree = "[{\"kind\":\"approver\",\"mode\":\"sequence\",\"source\":\"members\","
                + "\"userIds\":[" + selfId() + "]}]";
        for (int formType : List.of(ASSET_RETURN_FORM_TYPE, ASSET_REPAIR_FORM_TYPE)) {
            flowTree.put(formType, jdbc.queryForObject(
                    "select tree::text from hros_approval_flow_def where form_type = ? "
                            + "and deleted = false", String.class, formType));
            jdbc.update("update hros_approval_flow_def set tree = ?::jsonb "
                    + "where form_type = ? and deleted = false", tree, formType);
        }
    }

    @AfterEach
    void restorePresetExtAndForms() {
        presetExt.forEach((formType, ext) -> jdbc.update(
                "update hros_approval_custom_type set ext = ?::jsonb where form_type = ?",
                ext, formType));
        flowTree.forEach((formType, tree) -> jdbc.update(
                "update hros_approval_flow_def set tree = ?::jsonb "
                        + "where form_type = ? and deleted = false", tree, formType));
        String scope = "select id from hros_approval_form where reason like '"
                + REASON_PREFIX + "%'";
        jdbc.update("delete from hros_approval_step where form_id in (" + scope + ")");
        jdbc.update("delete from hros_approval_form where reason like ?", REASON_PREFIX + "%");
    }

    @Test
    @DisplayName("资产归还「归还说明」改名「备注」勾必填: 空提交拒 (APR-1099 请填写「备注」), 填 note 过")
    void assetReturnNoteRequired() {
        savePresetMeta(ASSET_RETURN_FORM_TYPE,
                Map.of("note", Map.of("name", NOTE_NAME, "required", true)));
        assertThat(post(APPLY_PATH, appliedBody(ASSET_RETURN_FORM_TYPE, null)))
                .as("必填未填 = 控件必填同句, 改名上屏")
                .contains("APR-1099")
                .contains("请填写「" + NOTE_NAME + "」");
        String applied = post(APPLY_PATH,
                appliedBody(ASSET_RETURN_FORM_TYPE, "{\"note\":\"已清点归还\"}"));
        assertThat(code(applied)).as(applied).isEqualTo("OK");
        assertThat(formExt(Long.parseLong(dataValue(applied, "form.id"))))
                .contains("\"note\":\"已清点归还\"");
    }

    @Test
    @DisplayName("请假「请假类型」勾必填: 空 (null) 拒 APR-1099, 填 1 真载荷过")
    void leaveTypeRequired() {
        savePresetMeta(LEAVE_FORM_TYPE, Map.of("leaveType", Map.of("required", true)));
        long leaderEmp = employee(null);
        account(leaderEmp);
        long deptId = deptLedBy(leaderEmp);
        long emp = employee(fixedGroup());
        moveTo(emp, deptId);
        String applicantSession = account(emp);
        assertThat(postAs(applicantSession, APPLY_PATH, leaveBody(null)))
                .as("请假类型未填 = 本闸拒, 不进考勤规则")
                .contains("APR-1099")
                .contains("请填写「请假类型」");
        String applied = postAs(applicantSession, APPLY_PATH, leaveBody(1));
        assertThat(code(applied)).as(applied).isEqualTo("OK");
    }

    @Test
    @DisplayName("资产归还未勾必填: 空提交照旧过 (存量行为不回归)")
    void assetReturnOptionalEmptyPasses() {
        assertThat(code(post(APPLY_PATH, appliedBody(ASSET_RETURN_FORM_TYPE, null))))
                .isEqualTo("OK");
    }

    @Test
    @DisplayName("物品维修「送修厂商」勾必填: 空提交拒, 填 vendor 过 (vendor/fee 至少一条必填)")
    void assetRepairVendorRequired() {
        savePresetMeta(ASSET_REPAIR_FORM_TYPE, Map.of("vendor", Map.of("required", true)));
        assertThat(post(APPLY_PATH, appliedBody(ASSET_REPAIR_FORM_TYPE, null)))
                .contains("APR-1099")
                .contains("请填写「送修厂商」");
        String applied = post(APPLY_PATH,
                appliedBody(ASSET_REPAIR_FORM_TYPE, "{\"vendor\":\"华强维修\"}"));
        assertThat(code(applied)).as(applied).isEqualTo("OK");
    }

    @Test
    @DisplayName("请假类型 0 哨兵在闸内视为未填 (直测; 集成口 0 先被既有假种值域闸拒 APR-1070)")
    void gateTreatsZeroLeaveTypeAsMissing() {
        ApprovalCustomTypeEntity row = rowWithMeta(
                "{\"meta\":{\"leaveType\":{\"required\":true}}}");
        assertThatThrownBy(() -> ApprovalComponentFieldGate.check(row, LEAVE_FORM_TYPE,
                applyRequest(LEAVE_FORM_TYPE, 0), null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("请填写「请假类型」");
        ApprovalComponentFieldGate.check(row, LEAVE_FORM_TYPE,
                applyRequest(LEAVE_FORM_TYPE, 1), null);
    }

    @Test
    @DisplayName("离职「离职类型」勾必填不被本闸拦 (白名单外; 同形状 9 型仍拒)")
    void resignLeaveTypeOutsideWhitelist() {
        ApprovalCustomTypeEntity row = rowWithMeta(
                "{\"meta\":{\"leaveType\":{\"name\":\"离职类型\",\"required\":true}}}");
        ApprovalComponentFieldGate.check(row, RESIGN_FORM_TYPE,
                applyRequest(RESIGN_FORM_TYPE, null), null);
        assertThatThrownBy(() -> ApprovalComponentFieldGate.check(row, LEAVE_FORM_TYPE,
                applyRequest(LEAVE_FORM_TYPE, null), null))
                .isInstanceOf(BizException.class)
                .hasMessageContaining("请填写「离职类型」");
    }

    private static ApprovalCustomTypeEntity rowWithMeta(String ext) {
        ApprovalCustomTypeEntity row = new ApprovalCustomTypeEntity();
        row.setExt(ext);
        return row;
    }

    private static ApprovalApplyRequest applyRequest(int formType, Integer leaveType) {
        return new ApprovalApplyRequest(formType, null, null, "组件字段闸直测", null, null,
                leaveType, null, null, null, null, null, null, null, null, null);
    }

    /** 预设行 meta 保存 (id + 当前名 + 空控件清单 + meta; 与设计器同口; 名称锁死不传新名) */
    private void savePresetMeta(int formType, Map<String, Object> meta) {
        String saved = post(SAVE_PATH, Map.of(
                "id", String.valueOf(presetId(formType)),
                "name", presetName(formType),
                "controls", List.of(),
                "meta", meta));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
    }

    /** 42/43 发起载荷 (内置型起日必填 + 自选链兜底绕路由; ext 可空) */
    private Map<String, Object> appliedBody(int formType, String ext) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("reason", REASON_PREFIX + "内置组件字段");
        body.put("startDate", "2026-02-02");
        body.put("approverUserIds", List.of(String.valueOf(selfId())));
        if (ext != null) {
            body.put("ext", ext);
        }
        return body;
    }

    /** 真请假载荷 (单工作日; 事假按小时制须带 ext.hours; 路由存在 = 链由流程定义物化) */
    private Map<String, Object> leaveBody(Integer leaveType) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", LEAVE_FORM_TYPE);
        body.put("reason", REASON_PREFIX + "请假类型");
        body.put("startDate", LEAVE_START);
        body.put("endDate", LEAVE_START);
        if (leaveType != null) {
            body.put("leaveType", leaveType);
            body.put("ext", "{\"hours\":2}");
        }
        body.put("approverUserIds", List.of());
        return body;
    }

    private String formExt(long formId) {
        return jdbc.queryForObject("select ext::text from hros_approval_form where id = ?",
                String.class, formId).replace(" ", "");
    }

    private long presetId(int formType) {
        return idOf("select id from hros_approval_custom_type where form_type = " + formType
                + " and deleted = false");
    }

    private String presetName(int formType) {
        return jdbc.queryForObject("select name from hros_approval_custom_type "
                + "where form_type = ? and deleted = false", String.class, formType);
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}