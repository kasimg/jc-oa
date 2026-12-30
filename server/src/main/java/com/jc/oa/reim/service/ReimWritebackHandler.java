package com.jc.oa.reim.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.event.ApprovalRejectedInput;
import com.jc.oa.hros.approval.event.ApprovalSubmittedInput;
import com.jc.oa.hros.approval.event.ApprovalUndoneInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import com.jc.oa.reim.ReimConstants;
import com.jc.oa.reim.ReimErrorCode;
import com.jc.oa.reim.entity.ReimbursementEntity;
import com.jc.oa.reim.enums.ReimLogAction;
import com.jc.oa.reim.mapper.ReimMapper;
import com.jc.oa.reim.mapper.ReimProjectRefMapper;
import com.jc.oa.reim.mapping.ReimMapping;
import com.jc.oa.project.enums.ProjectCustomerLockTypeEnum;
import com.jc.oa.project.service.ProjectCrossWriteService;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 报销回写 handler (刀3 迁审批引擎, V238): 自定义型 2100「报销」经引擎链审批, 五时点回写
 * reim 镜像 —— 提交建行 state=0 (审批中列表只读轨), 整单通过 0→2 (入 /ap 付款池, 谓词
 * reim.state∈{2,3} 不变), 驳回→4 携意见, 撤销→4 (reim 状态机无撤销终态, 撤销并入已驳回,
 * 取舍已登记主计划档)。supports() 空 (自定义型不在静态码位), supportsCustomType 兜底承接
 * + 行判型 (其它自定义型不归 reim)。BEFORE_COMMIT 同事务 (分发器形态), 承接失败整体回滚
 * 审批 —— 强一致照 payroll/transfer 先例。引擎链替代 /reim 财务+总经办两级 (原生六写端点
 * 已随切片②退役, /mark-paid 留); 重提 = 引擎新单 = 新镜像行, 旧行留在已驳回 (与引擎「驳回即终局」对齐)。
 *
 * <p>2100 报销与基地支出解耦 (ADR-0015 / ticket 10): 移除按申请人部门自动推断并回写基地归属的逻辑，
 * 新发起的 2100 报销单 {@code base_id} 恒留空，专注项目专项报销与总部报销。</p>
 */
@Slf4j
@Component
@Transactional
@RequiredArgsConstructor
public class ReimWritebackHandler implements ApprovalWritebackHandler {

    private final ReimMapper reimMapper;
    private final ReimLogWriter logs;
    private final ReimProjectRefMapper projectRefs;
    private final ReimAttributionValidator attribution;
    private final ProjectAccountingWriteService accounting;
    private final ProjectCrossWriteService projectWindow;

    @Override
    public Set<Integer> supports() {
        return Set.of();
    }

    @Override
    public boolean supportsCustomType() {
        return true;
    }

    @Override
    public void onSubmitted(ApprovalSubmittedInput event) {
        if (!isReim(event.formType())) {
            return;
        }
        ReimMapping.EngineFold fold = ReimMapping.foldEngineCtrls(event.ext());
        // 费用发生日期/归属月 (V382): 归属月默认取发生月份, 显式填报优先, 财务可事后调整
        LocalDate occurredOn = attribution.optionalOccurredOn(fold.occurredOn());
        String attributionMonth = attribution.resolveInherited(fold.attributionMonth(), occurredOn);
        // 缺 dictPick/文本不在值域 → 非项目费用兜底 (DDL fee_type default 2 同口径); 项目费用才折项目
        int feeType = fold.feeType() == null || fold.feeType() == ReimMapping.FEE_ILLEGAL
                ? 2 : fold.feeType();
        ProjectLink link = resolveProject(feeType, fold.projectCode());
        ReimbursementEntity row = new ReimbursementEntity();
        row.setCode(newCode());
        row.setApprovalFormId(event.formId());
        row.setUserId(ReimLogWriter.currentId());
        row.setPersonName(ReimLogWriter.currentName());
        row.setAmount(ReimErrorCode.FORM_INVALID.require(event.amount()));
        row.setReason(OaTexts.text(OaTexts.trim(event.reason())));
        row.setFeeType(feeType);
        row.setProjectId(link.id());
        row.setProjectName(link.name());
        row.setState(ReimConstants.STATE_CODE_FIN);
        row.setOccurredOn(occurredOn);
        row.setAttributionMonth(attributionMonth);
        row.setVer(1);
        row.setInvoiceCount(0);
        row.setInvFiles(ReimMapping.toJson(List.of()));
        // 2100 报销解耦 (ticket 10): 不再按申请人部门自动推断回写 base_id
        row.setBaseId(null);
        reimMapper.insert(row);
    }

    /** 项目费用折项目并记永久锁定事实 (非项目费用/未选项目不锁) */
    private ProjectLink resolveProject(int feeType, String projectCode) {
        if (feeType != 1 || projectCode == null) {
            return new ProjectLink(null, null);
        }
        ReimProjectRefMapper.PrjRef project = ReimErrorCode.FORM_INVALID.require(
                projectRefs.byCode(projectCode));
        projectWindow.recordFinanceFact(project.pid(),
                ProjectCustomerLockTypeEnum.REIMBURSEMENT, "reim_submit");
        return new ProjectLink(project.pid(), OaTexts.text(project.pname()));
    }

    private record ProjectLink(Long id, String name) {
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        if (!isReim(event.formType())) {
            return;
        }
        ReimbursementEntity row = requireRow(event.formId());
        // 0→2 (原 gmApprove 落点语义等价替换, 引擎链已替代 财务+总经办 两级)
        reimMapper.update(null, new LambdaUpdateWrapper<ReimbursementEntity>()
                .eq(ReimbursementEntity::getId, row.getId())
                .set(ReimbursementEntity::getState, ReimConstants.STATE_CODE_UNPAID)
                .set(ReimbursementEntity::getUpdatedAt, OaTime.now()));
        logs.add(row.getId(), ReimLogAction.APPROVAL);
        if (row.getProjectId() != null) {
            accounting.recompute(row.getProjectId(),
                    ProjectAccountingConstants.TRIGGER_REIM_APPROVED);
        }
    }

    @Override
    public void onRejected(ApprovalRejectedInput event) {
        if (!isReim(event.formType())) {
            return;
        }
        rejectTo(event.formId(), OaTexts.text(OaTexts.trim(event.comment())));
    }

    @Override
    public void onUndone(ApprovalUndoneInput event) {
        if (!isReim(event.formType())) {
            return;
        }
        rejectTo(event.formId(), ReimConstants.ENGINE_UNDO_NOTE);
    }

    /** 终局落已驳回 (驳回携意见 / 撤销携落库词), state→4 (原 reject 落点语义等价替换) */
    private void rejectTo(long formId, String note) {
        ReimbursementEntity row = requireRow(formId);
        reimMapper.update(null, new LambdaUpdateWrapper<ReimbursementEntity>()
                .eq(ReimbursementEntity::getId, row.getId())
                .set(ReimbursementEntity::getState, ReimConstants.STATE_CODE_REJECTED)
                .set(ReimbursementEntity::getRejectNote, note)
                .set(ReimbursementEntity::getUpdatedAt, OaTime.now()));
        logs.add(row.getId(), ReimLogAction.APPROVAL_REJECT, note);
        boolean wasApproved = Integer.valueOf(ReimConstants.STATE_CODE_UNPAID).equals(row.getState())
                || Integer.valueOf(ReimConstants.STATE_CODE_PAID).equals(row.getState());
        if (wasApproved && row.getProjectId() != null) {
            accounting.recompute(row.getProjectId(),
                    ProjectAccountingConstants.TRIGGER_REIM_REJECT);
        }
    }

    private ReimbursementEntity requireRow(long formId) {
        return ReimErrorCode.NOT_FOUND.require(reimMapper.selectOne(
                Wrappers.<ReimbursementEntity>lambdaQuery()
                        .eq(ReimbursementEntity::getApprovalFormId, formId)
                        .last(OaConstants.SQL_LIMIT_ONE)));
    }

    private boolean isReim(Integer formType) {
        return formType != null && formType == ReimConstants.REIM_FORM_TYPE;
    }

    /** 单号发号: BXM+8 位查重重试 (原 ReimFlowService.newCode 已随写轨退役, 此处为唯一实现 ——
     *  第二份出现时收敛) */
    private String newCode() {
        for (int i = 0; i < 32; i++) {
            String code = ReimMapping.genCode();
            if (reimMapper.selectCount(Wrappers.<ReimbursementEntity>lambdaQuery()
                    .eq(ReimbursementEntity::getCode, code)) == 0) {
                return code;
            }
        }
        throw ReimErrorCode.CODE_RETRY_EXHAUSTED.of();
    }
}
