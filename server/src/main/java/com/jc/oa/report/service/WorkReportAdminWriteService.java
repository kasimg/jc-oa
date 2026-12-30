package com.jc.oa.report.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.report.dto.WorkReportWhitelistAddRequest;
import com.jc.oa.report.dto.WorkReportWhitelistRemoveRequest;
import com.jc.oa.report.entity.WorkReportWhitelistEntity;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import com.jc.oa.report.mapper.WorkReportWhitelistMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作汇报管理面写服务: 白名单加入/移出。
 * 业务例外判定全在 {@link WorkReportAdminValidator} (含动态权限点与目标资格), 本类只落行与留痕;
 * 静态写闸在控制器 @RequiresPoint; 移出走逻辑删并留移出操作人与时刻 (历史行保留)。
 */
@Service
@RequiredArgsConstructor
public class WorkReportAdminWriteService {

    private final WorkReportAdminValidator validator;
    private final WorkReportWhitelistMapper whitelistMapper;

    /** 加入白名单 (员工在职; 同员工重复加入拒 REPORT-1024) */
    @Transactional
    public void addWhitelist(WorkReportWhitelistAddRequest req) {
        validator.assertWhitelistAllowed();
        long employeeId = validator.requireEmployeeId(req.employeeId());
        ReportEmployeeRefMapper.WhitelistTargetRow target = validator.requireWhitelistTarget(employeeId);
        validator.assertNotWhitelisted(employeeId);
        WorkReportWhitelistEntity entity = new WorkReportWhitelistEntity();
        entity.setEmployeeId(employeeId);
        entity.setEmployeeName(target.empName());
        entity.setReason(OaTexts.blankToNull(req.reason()));
        entity.setOperatorName(operatorName());
        whitelistMapper.insert(entity);
    }

    /** 移出白名单 (逻辑删, 记移出操作人/时刻) */
    @Transactional
    public void removeWhitelist(WorkReportWhitelistRemoveRequest req) {
        validator.assertWhitelistAllowed();
        long employeeId = validator.requireEmployeeId(req.employeeId());
        WorkReportWhitelistEntity existing = validator.requireActiveWhitelist(employeeId);
        WorkReportWhitelistEntity patch = new WorkReportWhitelistEntity();
        patch.setRemovedOperatorName(operatorName());
        patch.setRemovedAt(OaTime.now());
        whitelistMapper.update(patch, Wrappers.<WorkReportWhitelistEntity>lambdaUpdate()
                .eq(WorkReportWhitelistEntity::getId, existing.getId())
                .set(WorkReportWhitelistEntity::getDeleted, Boolean.TRUE));
    }

    /** 操作人显示名快照 (nickname 空折用户名) */
    private static String operatorName() {
        LoginPrincipal actor = ActorUtils.require();
        return OaTexts.text(OaTexts.firstNonBlank(actor.nickname(), actor.username()));
    }
}