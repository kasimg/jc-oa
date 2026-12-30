package com.jc.oa.hros.approval.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalAttendanceRuleTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefView;
import com.jc.oa.hros.approval.dto.ApprovalFormView;
import com.jc.oa.hros.approval.dto.ApprovalRouteView;
import com.jc.oa.hros.approval.dto.ApprovalHandledRowView;
import com.jc.oa.hros.approval.dto.ApprovalStepView;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalRouteEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.enums.ApprovalActionEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 审批域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 人名 (申请人/审批人) 由调用方从 ApprovalUserRefMapper 全量映射带入, 缺失折空串
 * (同 OrgMapping/PersonnelMapping 口径: 视图列恒 string, 账号被硬删不炸列表)。
 */
public final class ApprovalMapping {

    private ApprovalMapping() {
    }

    /** 单据行视图 (待我审批/我发起/详情/写端点回读共用; V145 扩抄送/时长/路由留痕)。
     *  formTypeText 本刀起对自定义型 (2000+) 动态取 customNames (缺折空串不炸展示) */
    public static ApprovalFormView formView(ApprovalFormEntity f, String applicantName) {
        return formView(f, applicantName, Map.of());
    }

    /** 带 customNames 的单据行视图 (QueryService 统一传自定义类型名映射) */
    public static ApprovalFormView formView(ApprovalFormEntity f, String applicantName,
            Map<Integer, String> customNames) {
        String typeText = typeTextOf(f.getFormType(), customNames);
        return new ApprovalFormView(f.getId(), f.getFormType(), typeText, f.getStatus(),
                ApprovalStatusEnum.textOf(f.getStatus()), f.getApplicantUserId(),
                OaTexts.text(applicantName), OaTexts.text(f.getReason()),
                date(f.getStartDate()), date(f.getEndDate()), f.getLeaveType(),
                f.getStartSlot(), f.getEndSlot(), OaTexts.text(f.getUndoReason()),
                dateTime(f.getCreatedAt()), idList(f.getCcUserIds()),
                OaTexts.text(f.getExt()), OaTexts.text(f.getAttachments()),
                f.getAmount(), f.getDurationHours(), f.getRouteId(),
                f.getResubmitFromId(), f.getCurrentSeq(),
                extTime(f.getExt(), ApprovalAttendanceRuleTexts.EXT_KEY_START_TIME),
                extTime(f.getExt(), ApprovalAttendanceRuleTexts.EXT_KEY_END_TIME));
    }

    /**
     * 类型名解析唯一口 (D6 名称全局单源): 内置型 (formType < 2000) 恒读枚举词面 (V278 起库行
     * 同名同步, 预设行名锁死); 自建型 (2000+) 读库行 name, 缺行折空串不炸展示。
     */
    public static String typeTextOf(Integer formType, Map<Integer, String> customNames) {
        return formType != null && formType >= ApprovalConstants.CUSTOM_TYPE_BASE
                ? customNames.getOrDefault(formType, OaConstants.EMPTY)
                : ApprovalTypeEnum.textOf(formType);
    }

    /** ext 内时刻词面 (HH:mm 原样; 无键/无 ext 折 null —— 加班/外出 (及事假小时制) 单据带时刻出口) */
    private static String extTime(String ext, String key) {
        if (!OaTexts.hasText(ext)) {
            return null;
        }
        Object raw = OaJsonb.readMap(ext).get(key);
        return raw == null ? null : String.valueOf(raw);
    }

    /** 链节点视图 (详情轨迹行; action null 出「未处理」词; V145 出节点种类/签批方式文案) */
    public static ApprovalStepView stepView(ApprovalStepEntity s, String approverName) {
        return new ApprovalStepView(s.getId(), s.getSeq(), s.getApproverUserId(),
                OaTexts.text(approverName), s.getAction(),
                ApprovalActionEnum.textOf(s.getAction()), OaTexts.text(s.getComment()),
                dateTime(s.getActedAt()), s.getNodeKind(),
                s.getSignMode() == null ? null
                        : Objects.toString(
                                ApprovalSignModeEnum.ofCode(s.getSignMode()) == null
                                        ? null : ApprovalSignModeEnum.ofCode(s.getSignMode()).text(),
                                OaConstants.EMPTY));
    }

    /** 已处理行 = 单据行 + 我在该单的节点动作留痕 */
    public static ApprovalHandledRowView handledRow(ApprovalFormView form, ApprovalStepEntity step) {
        return new ApprovalHandledRowView(form, step.getAction(),
                ApprovalActionEnum.textOf(step.getAction()), OaTexts.text(step.getComment()),
                dateTime(step.getActedAt()));
    }

    /**
     * 路由规则行视图 (V145): 条件三族 + 节点链 JSON 原文 (前端解析展示);
     * 时间段词面由前端折算, 后端只存算子码与边界值。
     */
    /** 流程定义视图 (V163; 刀2 变体体系与发起范围双退役: 树原文透传, scope 两列已 DROP
     *  不回; defKind 列留库恒 1; 发起单源化刀去 canApply —— 发起全员不读树) */
    public static ApprovalFlowDefView flowDefView(ApprovalFlowDefEntity e) {
        return new ApprovalFlowDefView(e.getId(), e.getFormType(),
                e.getDefKind() == null ? ApprovalConstants.DEF_KIND_DEFAULT : e.getDefKind(),
                e.getName(), e.getTree(),
                e.getDedupMode(), e.getEmptyNodeMode(), e.getEnabled());
    }

    /** 路由规则行视图 (类型名同吃 {@link #typeTextOf} 单源, 自建型不再落空) */
    public static ApprovalRouteView routeView(ApprovalRouteEntity r,
            Map<Integer, String> customNames) {
        return new ApprovalRouteView(r.getId(), r.getFormType(),
                typeTextOf(r.getFormType(), customNames),
                OaTexts.text(r.getName()), r.getPriority(), idList(r.getDeptIds()),
                r.getDurationOp(), r.getDurationHours(), r.getDurationHours2(),
                leaveTypes(r.getLeaveTypes()),
                r.getAmountOp(), r.getAmount(), r.getAmount2(), r.getDedupMode(),
                r.getEmptyNodeMode(),
                OaTexts.text(r.getNodes()),
                Boolean.TRUE.equals(r.getIsDefault()), Boolean.TRUE.equals(r.getEnabled()),
                dateTime(r.getCreatedAt()));
    }

    /** JSONB id 快照 → 数值列表 (抄送人展示/部门条件回显共用; 脏值跳过) */
    private static List<Long> idList(String json) {
        List<Long> ids = new ArrayList<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(json))) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id != null) {
                ids.add(id);
            }
        }
        return ids;
    }

    /** JSONB 假种快照 → 数值列表 (假种条件回显) */
    private static List<Integer> leaveTypes(String json) {
        List<Integer> types = new ArrayList<>();
        for (String raw : OaJsonb.readStrList(OaTexts.text(json))) {
            Integer type = OaTexts.intOr(OaTexts.trim(raw), null);
            if (type != null) {
                types.add(type);
            }
        }
        return types;
    }

    /** 日期出 ISO 字符串 (null → 空串; 全局格式单源 OaTime, 红线 21a) */
    private static String date(LocalDate value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE);
    }

    /** 日期时间出 yyyy-MM-dd HH:mm:ss (未处理节点 acted_at 空 → 空串) */
    private static String dateTime(LocalDateTime value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE_TIME);
    }
}
