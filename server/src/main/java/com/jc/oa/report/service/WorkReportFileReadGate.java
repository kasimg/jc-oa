package com.jc.oa.report.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.file.FileBizReadGate;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.file.FileUploadOwnerMapper;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.factory.ReportFactory;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import com.jc.oa.report.mapper.WorkReportMapper;
import com.jc.oa.report.service.support.ReportDeptScopeSupport;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 工作汇报附件行级读闸 (ADR 0023 ticket 03): 实现 common SPI {@link FileBizReadGate},
 * 接管 report/... 的 download/preview (两端口同闸)。
 *
 * <p>判定序: ① 供应商门户会话恒拒; ② 管理员基线或 {@code report.viewAll} 放行;
 * ③ 已落单附件匹配 work_report JSONB {@code attachments}, 仅提交人/汇报对象/授权部门范围
 * 可见人员放行, 无关内部员工拒 (不回查上传归属表); ④ 未落单草稿态回查
 * {@code sys_file_upload_owner}, 仅上传人本人放行; 其余一律 fail-closed 拒绝。</p>
 */
@Component
@RequiredArgsConstructor
public class WorkReportFileReadGate implements FileBizReadGate {

    private final PointGate pointGate;
    private final RoleViewSource roleViews;
    private final WorkReportAdminValidator adminValidator;
    private final WorkReportMapper workReportMapper;
    private final ReportEmployeeRefMapper employeeRefMapper;
    private final FileUploadOwnerMapper ownerMapper;

    @Override
    public String biz() {
        return FileConstants.BIZ_REPORT;
    }

    @Override
    public boolean allows(String path) {
        if (path == null || path.isBlank()) {
            return false;
        }
        RoleView role = roleViews.current();
        if ((role != null && role.supplierSession()) || pointGate.supplierSession()) {
            return false;
        }
        if ((role != null && PermissionConstants.ADMIN.equals(role.base()))
                || adminValidator.viewAllAllowed()) {
            return true;
        }
        Long me = ActorUtils.idOrNull();
        if (me == null) {
            return false;
        }
        String probe = OaJsonb.write(List.of(Map.of(ReportConstants.KEY_PATH, path)));
        List<WorkReportEntity> reports = workReportMapper.selectByAttachmentPath(probe);
        if (!reports.isEmpty()) {
            return isRelatedToAny(reports, me, role);
        }
        return me.equals(ownerMapper.findUploaderId(path));
    }

    private boolean isRelatedToAny(List<WorkReportEntity> reports, Long me, RoleView role) {
        for (WorkReportEntity report : reports) {
            if (me.equals(report.getReporterUserId())) {
                return true;
            }
            if (ReportFactory.receiverUserIds(report.getReceivers()).contains(me)) {
                return true;
            }
        }
        if (adminValidator.viewDeptAllowed() && role != null) {
            Set<Long> roots = ReportDeptScopeSupport.parseRootIds(role.reportDeptIds());
            if (!roots.isEmpty()) {
                Set<Long> deptIds = ReportDeptScopeSupport.subtreeDeptIds(
                        employeeRefMapper.allDepartments(), roots);
                Set<Long> visibleReporters = ReportDeptScopeSupport.reporterUserIdsInDepts(
                        employeeRefMapper.reporterDepts(), deptIds);
                return reports.stream().anyMatch(r -> visibleReporters.contains(r.getReporterUserId()));
            }
        }
        return false;
    }
}
