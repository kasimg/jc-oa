package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingMonthlyExportRequest;
import com.jc.oa.hros.attendance.dto.AttendanceDayAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceDayShiftRequest;
import com.jc.oa.hros.attendance.dto.AttendanceExportView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthSealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthUnsealRequest;
import com.jc.oa.hros.attendance.dto.AttendanceGroupMonthView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceIdRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindResult;
import com.jc.oa.hros.attendance.dto.AttendanceMemberUnbindRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyAdjustRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyConfirmRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyGroupRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyRecalcView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.dto.AttendancePlanRunRequest;
import com.jc.oa.hros.attendance.dto.AttendanceSchedulePlanSaveRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleSetRequest;
import com.jc.oa.hros.attendance.service.AttendanceBaseOperatingQuery;
import com.jc.oa.hros.attendance.service.AttendanceBaseOperatingWriteService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营-考勤写服务（ticket 02）：
 * 按基地访问范围与目标记录归属鉴权后，委托考勤门面执行写入与导出。
 */
@Service
@RequiredArgsConstructor
public class BaseOperatingAttendanceWriteService {

    private final BaseAccessScopeService accessScope;
    private final AttendanceBaseOperatingQuery attQuery;
    private final AttendanceBaseOperatingWriteService attWrite;

    @Transactional
    public AttendanceGroupDetailView saveGroup(Long baseId, AttendanceGroupSaveRequest req) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        long verified = accessScope.requireSingleBaseAccess(baseId, OrgIdUtils.parseOrNull(req.baseId()));
        Long editId = OrgIdUtils.parseOrNull(req.id());
        if (editId != null) {
            accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(editId));
        }
        return attWrite.saveGroup(verified, req);
    }

    @Transactional
    public void deleteGroup(Long baseId, AttendanceIdRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(OrgIdUtils.parseOrNull(req.id())));
        attWrite.deleteGroup(req);
    }

    @Transactional
    public AttendanceMemberBindResult bindMembers(Long baseId, AttendanceMemberBindRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(OrgIdUtils.parseOrNull(req.groupId())));
        return attWrite.bindMembers(req);
    }

    @Transactional
    public AttendanceGroupDetailView unbindMember(Long baseId, AttendanceMemberUnbindRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(OrgIdUtils.parseOrNull(req.groupId())));
        return attWrite.unbindMember(req);
    }

    @Transactional
    public int setSchedule(Long baseId, AttendanceScheduleSetRequest req) {
        long verified = requireWriteBase(baseId);
        Long empId = OrgIdUtils.parseOrNull(req.employeeId());
        accessScope.requireSameBase(verified, attQuery.resolveEmployeeCurrentGroupBaseId(empId));
        return attWrite.setSchedule(req);
    }

    @Transactional
    public Long savePlan(Long baseId, AttendanceSchedulePlanSaveRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(OrgIdUtils.parseOrNull(req.groupId())));
        Long planId = OrgIdUtils.parseOrNull(req.id());
        if (planId != null) {
            accessScope.requireSameBase(verified, attQuery.resolvePlanBaseId(planId));
        }
        return attWrite.savePlan(req);
    }

    @Transactional
    public void deletePlan(Long baseId, AttendanceIdRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolvePlanBaseId(OrgIdUtils.parseOrNull(req.id())));
        attWrite.deletePlan(req);
    }

    @Transactional
    public int runPlan(Long baseId, AttendancePlanRunRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolvePlanBaseId(OrgIdUtils.parseOrNull(req.id())));
        return attWrite.runPlan(req);
    }

    @Transactional
    public void adjustDay(Long baseId, AttendanceDayAdjustRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified,
                attQuery.resolveEmployeeCurrentGroupBaseId(OrgIdUtils.parseOrNull(req.employeeId())));
        attWrite.adjustDay(req);
    }

    @Transactional
    public void setDayShift(Long baseId, AttendanceDayShiftRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified,
                attQuery.resolveEmployeeCurrentGroupBaseId(OrgIdUtils.parseOrNull(req.employeeId())));
        attWrite.setDayShift(req);
    }

    @Transactional
    public AttendanceMonthlyRecalcView recalcEmployee(Long baseId, AttendanceMonthlyRecalcRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified,
                attQuery.resolveEmployeeCurrentGroupBaseId(OrgIdUtils.parseOrNull(req.employeeId())));
        return attWrite.recalcEmployee(req);
    }

    @Transactional
    public AttendanceMonthlyRecalcView recalcGroup(Long baseId, AttendanceMonthlyGroupRecalcRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(OrgIdUtils.parseOrNull(req.groupId())));
        return attWrite.recalcGroup(req);
    }

    @Transactional
    public AttendanceMonthlyView confirmMonthly(Long baseId, AttendanceMonthlyConfirmRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified,
                attQuery.resolveEmployeeCurrentGroupBaseId(OrgIdUtils.parseOrNull(req.employeeId())));
        return attWrite.confirmMonthly(req);
    }

    @Transactional
    public AttendanceMonthlyView cancelConfirmMonthly(Long baseId, AttendanceMonthlyConfirmRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified,
                attQuery.resolveEmployeeCurrentGroupBaseId(OrgIdUtils.parseOrNull(req.employeeId())));
        return attWrite.cancelConfirmMonthly(req);
    }

    @Transactional
    public AttendanceMonthlyView adjustMonthly(Long baseId, AttendanceMonthlyAdjustRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified,
                attQuery.resolveEmployeeCurrentGroupBaseId(OrgIdUtils.parseOrNull(req.employeeId())));
        return attWrite.adjustMonthly(req);
    }

    @Transactional
    public AttendanceGroupMonthView sealGroupMonth(Long baseId, AttendanceGroupMonthSealRequest req) {
        long verified = requireWriteBase(baseId);
        accessScope.requireSameBase(verified, attQuery.resolveGroupBaseId(OrgIdUtils.parseOrNull(req.groupId())));
        return attWrite.sealGroupMonth(req);
    }

    @Transactional
    public AttendanceGroupMonthView unsealGroupMonth(Long baseId, AttendanceGroupMonthUnsealRequest req) {
        long verified = requireWriteBase(baseId);
        Long groupId = OrgIdUtils.parseOrNull(req.groupId());
        int y = Integer.parseInt(req.year().trim());
        int m = Integer.parseInt(req.month().trim());
        accessScope.requireSameBase(verified, attQuery.resolveGroupMonthOrGroupBaseId(groupId, y, m));
        return attWrite.unsealGroupMonth(req);
    }

    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthly(Long queryBaseId, BaseOperatingMonthlyExportRequest req)
            throws Exception {
        accessScope.requireAnyPoint(BaseOperatingConstants.ATT_VIEW_POINTS);
        long verified = accessScope.requireSingleBaseAccess(queryBaseId, req.baseId());
        Long groupId = OrgIdUtils.parseOrNull(req.groupId());
        if (groupId != null) {
            int y = Integer.parseInt(req.year().trim());
            int m = Integer.parseInt(req.month().trim());
            accessScope.requireSameBase(verified, attQuery.resolveGroupMonthOrGroupBaseId(groupId, y, m));
        }
        return attWrite.exportMonthly(verified, req.year(), req.month(), groupId, req.hasException());
    }

    public ResponseEntity<Resource> downloadExport(Long baseId, String path) throws Exception {
        accessScope.requireAnyPoint(BaseOperatingConstants.ATT_VIEW_POINTS);
        long verified = accessScope.requireSingleBaseAccess(baseId, null);
        accessScope.assertBaseScopedExportPath(verified, path);
        return attWrite.downloadExport(verified, path);
    }

    private long requireWriteBase(Long baseId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_PAYROLL);
        return accessScope.requireBaseAccess(baseId);
    }
}
