package com.jc.oa.hros.approval.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalProps;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.entity.ApprovalFormEntity;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import com.jc.oa.hros.approval.service.ApprovalCustomTypeWriteService;
import com.jc.oa.hros.approval.service.support.ApprovalCtrlBindingGate;
import com.jc.oa.hros.approval.service.support.ApprovalCustomAttachGate;
import com.jc.oa.hros.approval.service.support.ApprovalBuiltinCtrlSupport;
import com.jc.oa.hros.approval.service.support.ApprovalComponentFieldGate;
import com.jc.oa.hros.approval.service.support.ApprovalCustomCtrlSupport;
import com.jc.oa.hros.approval.service.support.ApprovalAssetIssueCtrlSupport;
import com.jc.oa.hros.approval.service.support.ApprovalExtRequiredSupport;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.enums.ApprovalLeaveSlotEnum;
import com.jc.oa.hros.approval.enums.ApprovalNodeKindEnum;
import com.jc.oa.hros.approval.enums.ApprovalSignModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批域写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 值域闸 (类型枚举/日期格式与必填/链长) 在此收口; 审批人存在性 (sys_user 反查) 与
 * 当前节点指针编排在 WriteService (维表引用口径同 PersonnelEmployeeWriteService)。
 * 日期必填二分由 ApprovalTypeEnum.endDateRequired 驱动: 请假/加班要起止, 公出止日可空 = 单日。
 */
@Component
@RequiredArgsConstructor
public class ApprovalFactory {

    /** 自定义类型启停闸 (本刀: 2000+ 发起须类型存在且启用) */
    private final ApprovalCustomTypeWriteService customTypeWriteService;

    /** 绑定三控件存在性闸 (控件化刀1: member/dept/leaveType 值闸, 经 CtrlSupport 消费) */
    private final ApprovalCtrlBindingGate ctrlBindingGate;

    /** 附件落地闸 (段 B 拆件: 内置全局闸 / 自定义型控件驱动闸) */
    private final ApprovalCustomAttachGate attachGate;

    /** 结构上限 (附件数/链长; oa.approval.*) */
    private final ApprovalProps approvalProps;

    /** 单据实体 (状态置审批中; 当前节点指针由 WriteService 建链后回填; duration_days 预留不计算)。
     *  类型闸本刀分叉: 内置码走枚举; 2000+ 走自定义类型表 (须存在且启用, 停用 APR-1095)。
     *  自定义型全去预设 (2026-11-12): 起止日期/申请事由都是内置型的自带字段, 自定义型不认它们
     *  (单上要什么由模板控件决定), 两者可空, 由前端按模板收集。 */
    public ApprovalFormEntity form(ApprovalApplyRequest req, Long applicantUserId) {
        ApprovalTypeEnum type = ApprovalTypeEnum.ofCode(req.formType());
        if (type == null) {
            checkCustomType(req);
        }
        LocalDate start = type == null ? optionalDate(req.startDate()) : requireDate(req.startDate());
        LocalDate end = optionalDate(req.endDate());
        if (type != null) {
            // 内置型的起止/事由必填闸 (原 @NotBlank 注解, 自定义型去预设后按类型分叉落到这里)
            if (!OaTexts.hasText(req.reason())) {
                throw ApprovalErrorCode.REASON_REQUIRED.of();
            }
            if (start == null) {
                throw ApprovalErrorCode.START_DATE_REQUIRED.of();
            }
            if (type.endDateRequired() && end == null) {
                throw ApprovalErrorCode.DATE_REQUIRED.of(type.text());
            }
        }
        if (end != null && start != null && end.isBefore(start)) {
            throw ApprovalErrorCode.DATE_RANGE_INVALID.of(end, start);
        }
        ApprovalFormEntity f = new ApprovalFormEntity();
        f.setFormType(req.formType());
        f.setStatus(ApprovalStatusEnum.RUNNING.code());
        f.setApplicantUserId(applicantUserId);
        f.setReason(OaTexts.text(OaTexts.trim(req.reason())));
        f.setStartDate(start);
        f.setEndDate(end);
        applyLeaveExtension(f, req, start, end == null ? start : end);
        ApprovalExtRequiredSupport.require(f, req);
        if (type == null) {
            applyCustomForm(f, req);
        } else if (type == ApprovalTypeEnum.ASSET_ISSUE) {
            applyAssetIssueForm(f, req);
        } else {
            applyBuiltinForm(f, req);
        }
        return f;
    }

    /** 自定义型类型/金额闸 (2000+ 须存在且启用; 未启用金额控件而提交带金额显式拒,
     *  段 B: 明细金额列放行 —— req.amount 由 lines 合计权威覆盖) */
    private void checkCustomType(ApprovalApplyRequest req) {
        if (req.formType() == null
                || req.formType() < ApprovalConstants.CUSTOM_TYPE_BASE
                || !customTypeWriteService.enabledExists(req.formType())) {
            throw ApprovalErrorCode.TYPE_INVALID.of();
        }
        if (req.amount() != null && !customTypeWriteService.amountEnabled(req.formType())
                && !customTypeWriteService.linesAmountOn(req.formType())) {
            throw ApprovalErrorCode.CUSTOM_AMOUNT_OFF.of();
        }
    }

    /** 自定义型落 ext + 金额 (段 B: 明细金额列合计服务端权威落 amount 列, 金额条件维度自动生效) */
    private void applyCustomForm(ApprovalFormEntity f, ApprovalApplyRequest req) {
        applyCustomControls(f, req);
        BigDecimal linesTotal = ApprovalCustomCtrlSupport.linesAmountTotal(f.getExt());
        f.setAmount(linesTotal != null ? linesTotal : req.amount());
    }

    /** 内置型 ext (模板行控件合并式权威化, 未配透传; 落 ext 后过组件描述字段必填闸; 金额/附件闸不变) */
    private void applyBuiltinForm(ApprovalFormEntity f, ApprovalApplyRequest req) {
        var row = customTypeWriteService.byType(req.formType());
        f.setExt(ApprovalBuiltinCtrlSupport.builtinExt(row, req.formType(), req.ext(), ctrlBindingGate));
        ApprovalComponentFieldGate.check(row, req.formType(), req, f.getExt());
        f.setAmount(req.amount());
        attachGate.applyBuiltin(f, req.attachments());
    }
    /**
     * 领用型 (40) 落 ext (刀5 表单改版): 内置字段族退役, ext 全权 = 模板 lines 明细行
     * (asset 子件 + number 数量列) + 追加自定义控件, 与自定义型同链权威化; 行闸在
     * {@link ApprovalAssetIssueCtrlSupport} 单源。附件照内置全局闸; 金额恒空。
     */
    private void applyAssetIssueForm(ApprovalFormEntity f, ApprovalApplyRequest req) {
        f.setExt(ApprovalAssetIssueCtrlSupport.writeExt(
                customTypeWriteService.byType(req.formType()), req.ext(), ctrlBindingGate));
        attachGate.applyBuiltin(f, req.attachments());
    }

    /**
     * 自定义型通用控件闸 (刀3, 仅 2000+ 消费): ext 全权交 ApprovalCustomCtrlSupport (顶层仅许
     * ctrls、必填/长度/格式闸、快照重写, APR-1099 族); 顶层金额勾必填 = 发起须带 amount (明细
     * 金额列场景跳过, amount 由行合计回填)。
     */
    private void applyCustomControls(ApprovalFormEntity f, ApprovalApplyRequest req) {
        var typeEntity = customTypeWriteService.byType(req.formType());
        List<String> controls = new ArrayList<>(
                ApprovalCustomTypeMapping.controlsOf(typeEntity.getExt()));
        ApprovalComponentEnum component = ApprovalComponentEnum.ofKey(typeEntity.getComponent());
        Map<String, ApprovalCtrlProps> meta = new LinkedHashMap<>();
        if (component != null) {
            meta.putAll(ApprovalCustomTypeMapping.componentMetaOf(typeEntity.getExt(), component));
            if (component == ApprovalComponentEnum.LEAVE
                    && !controls.contains(ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE)) {
                controls.add(ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE);
            }
        }
        meta.putAll(ApprovalCustomTypeMapping.metaOf(typeEntity.getExt(), controls));
        ApprovalCustomCtrlSupport.requireAmount(req.amount(), controls, meta,
                customTypeWriteService.linesAmountOn(req.formType()));
        f.setExt(ApprovalCustomCtrlSupport.writeInstanceExt(req.ext(), controls, meta,
                ctrlBindingGate));
        attachGate.applyCustom(f, controls, meta, req.attachments());
    }

    /**
     * 请假扩展列落地 (V117〔自研定案〕, 仅 form_type=9 消费; 非请假类型忽略这三列 = null):
     * 假种值域 1~4 (APR-1070)、半日档 1~2 (APR-1071)、同日「下午起 + 上午止」空区间拒 (APR-1071)。
     * 两半日档皆空 = 全天, 旧整天载荷向后兼容。
     */
    private void applyLeaveExtension(ApprovalFormEntity f, ApprovalApplyRequest req,
            LocalDate start, LocalDate end) {
        if (ApprovalTypeEnum.ofCode(f.getFormType()) != ApprovalTypeEnum.LEAVE) {
            return;
        }
        Integer leaveType = req.leaveType();
        if (leaveType != null && (leaveType < ApprovalConstants.LEAVE_TYPE_MIN
                || leaveType > ApprovalConstants.LEAVE_TYPE_MAX)) {
            throw ApprovalErrorCode.LEAVE_TYPE_INVALID.of();
        }
        ApprovalLeaveSlotEnum startSlot = requireSlot(req.startSlot());
        ApprovalLeaveSlotEnum endSlot = requireSlot(req.endSlot());
        if (start.equals(end) && startSlot == ApprovalLeaveSlotEnum.PM
                && endSlot == ApprovalLeaveSlotEnum.AM) {
            throw ApprovalErrorCode.SLOT_INVALID.of();
        }
        f.setLeaveType(leaveType);
        f.setStartSlot(startSlot == null ? null : startSlot.code());
        f.setEndSlot(endSlot == null ? null : endSlot.code());
    }

    /** 半日档可空闸 (空 = 全天出 null; 传了非法码 = APR-1071; require 不适用可空语义故单列) */
    private ApprovalLeaveSlotEnum requireSlot(Integer code) {
        if (code == null) {
            return null;
        }
        return ApprovalErrorCode.SLOT_INVALID.require(ApprovalLeaveSlotEnum.ofCode(code));
    }

    /**
     * 审批链实体序列 (seq 1..N; ids 已由 WriteService 解析为真存在的 sys_user id,
     * 链上允许同一人重复出现 —— 顺序单签逐级各表一次态, 原站「去重策略」一期不做)。
     */
    public List<ApprovalStepEntity> steps(List<Long> approverUserIds, Long formId) {
        List<ApprovalStepEntity> chain = new ArrayList<>();
        for (int i = 0; i < approverUserIds.size(); i++) {
            ApprovalStepEntity s = new ApprovalStepEntity();
            s.setFormId(formId);
            s.setSeq(i + 1);
            s.setApproverUserId(approverUserIds.get(i));
            s.setSignMode(ApprovalSignModeEnum.SEQUENCE.code());
            s.setNodeKind(ApprovalNodeKindEnum.APPROVER.code());
            chain.add(s);
        }
        return chain;
    }

    /** 节点行 (V145: 签批方式 + 节点种类显式传, 路由物化用) */
    public ApprovalStepEntity step(Long formId, int seq, Long approverUserId, int signMode,
            int nodeKind) {
        ApprovalStepEntity s = new ApprovalStepEntity();
        s.setFormId(formId);
        s.setSeq(seq);
        s.setApproverUserId(approverUserId);
        s.setSignMode(signMode);
        s.setNodeKind(nodeKind);
        return s;
    }

    /**
     * 审批人 id 解析闸: 空链由 DTO @NotEmpty 挡 (VALIDATION_FAILED), 此处管超链长与
     * 「字符串 id 非数字 / 不在可用账号集 (未删 + 启用)」→ 对应业务码。
     * 一期显式指定口径 (发起人传 user id 列表), 主管自动解析/流程设计器后置 (approval.md 回填)。
     */
    public List<Long> resolveApprovers(List<String> rawIds, Set<Long> activeUserIds) {
        if (rawIds.size() > approvalProps.chainMaxSize()) {
            throw ApprovalErrorCode.APPROVER_EMPTY.of(approvalProps.chainMaxSize());
        }
        List<Long> ids = new ArrayList<>();
        for (String raw : rawIds) {
            Long id = OrgIdUtils.parseOrNull(raw);
            if (id == null || !activeUserIds.contains(id)) {
                throw ApprovalErrorCode.APPROVER_NOT_FOUND.of(OaTexts.text(OaTexts.trim(raw)));
            }
            ids.add(id);
        }
        return ids;
    }

    /** yyyy-MM-dd 解析闸: 传了值但解析不出 = APR-1003 (空 = 未传, 出 null) */
    public LocalDate optionalDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return requireDate(raw);
    }

    /** 必填日期闸 (解析失败带原值出 APR-1003; 同 PersonnelFactory 形, 分叉再收敛) */
    public LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw ApprovalErrorCode.DATE_INVALID.of(OaTexts.text(OaTexts.trim(raw)));
        }
        return date;
    }
}
