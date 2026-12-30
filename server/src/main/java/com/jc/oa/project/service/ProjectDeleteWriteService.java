package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.service.ApprovalApplyWriteService;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectDeleteApplyRequest;
import com.jc.oa.project.dto.ProjectDeleteApplyResult;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.project.mapper.DailyReportMapper;
import com.jc.oa.project.mapper.PrjCustomerPricingMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapper.ProjectDeleteMapper;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目删除申请与执行写服务:
 * ① applyDelete: 按项目编号定位 → 校验 (在途/已终止/原因/引用闸) → 经审批发起窄门面建 2130 单;
 * ② executeDelete: 审批通过回调同事务 → 重校 → 逻辑删 prj_pricing / prj_pricing_line /
 *    daily_report + 遗留表清理 + prj_change_log(DELETE) 留痕 + 逻辑删主档。
 */
@Service
@RequiredArgsConstructor
public class ProjectDeleteWriteService {

    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjCustomerPricingMapper customerPricingMapper;
    private final PrjPricingLineMapper lineMapper;
    private final DailyReportMapper dailyMapper;
    private final ProjectDeleteMapper deleteMapper;
    private final ProjectDeleteValidator deleteValidator;
    private final ProjectLogWriter logs;
    private final ApprovalApplyWriteService approvalApplyWriteService;

    @Transactional
    public ProjectDeleteApplyResult applyDelete(ProjectDeleteApplyRequest req) {
        PrjProjectEntity current = ProjectPricingSupport.require(projectMapper, req.id());
        String reason = OaTexts.trim(OaTexts.text(req.reason()));
        deleteValidator.assertApply(current, reason);
        ApprovalDetailView detail = approvalApplyWriteService.apply(new ApprovalApplyRequest(
                MasterDeleteSupport.FORM_TYPE, null, null, reason, null, null, null, null, null,
                null, MasterDeleteSupport.rawExt(MasterDeleteSupport.TARGET_PROJECT,
                        String.valueOf(current.getId()), displayName(current), reason),
                null, null, null, null, null));
        return new ProjectDeleteApplyResult(String.valueOf(detail.form().id()));
    }

    /** 审批通过执行: 重校可删性 → 子表/遗留表随删 + 删除留痕 + 主档逻辑删 (同事务) */
    @Transactional
    public void executeDelete(long projectId, String rawReason) {
        PrjProjectEntity current = ProjectErrorCode.NOT_FOUND.require(projectMapper.selectById(projectId));
        String reason = OaTexts.trim(OaTexts.text(rawReason));
        deleteValidator.assertDeletable(current, reason);
        pricingMapper.delete(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId));
        lineMapper.delete(Wrappers.<PrjPricingLineEntity>lambdaQuery()
                .eq(PrjPricingLineEntity::getProjectId, projectId));
        customerPricingMapper.delete(Wrappers.<PrjCustomerPricingEntity>lambdaQuery()
                .eq(PrjCustomerPricingEntity::getProjectId, projectId));
        dailyMapper.delete(Wrappers.<DailyReportEntity>lambdaQuery()
                .eq(DailyReportEntity::getProjectId, projectId));
        deleteMapper.deleteRdNonDev(projectId);
        deleteMapper.clearKbDocProject(projectId);
        logs.change(projectId, ProjectLogActionEnum.DELETE, null, null, null, reason);
        projectMapper.deleteById(projectId);
    }

    private static String displayName(PrjProjectEntity p) {
        return String.format("%s（%s）", OaTexts.text(p.getCode()), OaTexts.text(p.getName()));
    }
}