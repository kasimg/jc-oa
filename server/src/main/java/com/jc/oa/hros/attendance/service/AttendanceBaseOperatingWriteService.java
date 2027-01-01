package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceAdjustConstants;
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
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.util.AttendanceExportFileStore;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地考勤写门面 (ticket 02): 仅供 baseoperating 域经鉴权后委托调用,
 * 复用现有考勤组、成员、排班、日/月改判、代确认、整组封账/解封与 xlsx 导出能力。
 */
@Service
@RequiredArgsConstructor
public class AttendanceBaseOperatingWriteService {

    private static final int EXPORT_PAGE_MAX = 500;

    private final AttendanceGroupWriteService groupWriteService;
    private final AttendanceMemberWriteService memberWriteService;
    private final AttendanceScheduleWriteService scheduleWriteService;
    private final AttendanceDayAdjustWriteService dayAdjustWriteService;
    private final AttendanceMonthlyWriteService monthlyWriteService;
    private final AttendanceGroupMonthWriteService groupMonthWriteService;
    private final AttendanceBaseOperatingQuery baseOperatingQuery;
    private final AttendanceBaseValidator baseValidator;
    private final AttendanceReportExportService exportService;
    private final AttendanceExportFileStore exportFileStore;
    private final AttendanceFactory factory;
    private final AttendanceImplicitGroupSupport implicitGroupSupport;

    @Transactional
    public AttendanceGroupDetailView saveGroup(long baseId, AttendanceGroupSaveRequest req) {
        AttendanceGroupSaveRequest scoped = new AttendanceGroupSaveRequest(
                req.id(), req.name(), req.shiftId(), req.attendanceType(),
                req.workdays(), req.workdays2(), req.biweekly(), req.enabled(),
                req.departmentIds(), req.employeeIds(), req.patchCardMonthlyLimit(),
                req.patchCardDays(), req.confirmDetach(), req.cardPointIds(),
                String.valueOf(baseId), req.selfShiftIds());
        return groupWriteService.save(scoped);
    }

    @Transactional
    public void deleteGroup(AttendanceIdRequest req) {
        groupWriteService.delete(req);
    }

    @Transactional
    public AttendanceMemberBindResult bindMembers(AttendanceMemberBindRequest req) {
        return memberWriteService.bind(req);
    }

    @Transactional
    public AttendanceGroupDetailView unbindMember(AttendanceMemberUnbindRequest req) {
        return memberWriteService.unbind(req);
    }

    @Transactional
    public int setSchedule(AttendanceScheduleSetRequest req) {
        return scheduleWriteService.setSchedule(req);
    }

    @Transactional
    public Long savePlan(AttendanceSchedulePlanSaveRequest req) {
        return scheduleWriteService.savePlan(req);
    }

    @Transactional
    public void deletePlan(AttendanceIdRequest req) {
        scheduleWriteService.deletePlan(req.id());
    }

    @Transactional
    public int runPlan(AttendancePlanRunRequest req) {
        return scheduleWriteService.runPlan(req);
    }

    @Transactional
    public void adjustDay(AttendanceDayAdjustRequest req) {
        AttendanceAdjustValueEnum value = baseValidator.validateAdjustDayValue(req.value());
        dayAdjustWriteService.adjustDay(OrgIdUtils.parseOrNull(req.employeeId()),
                baseValidator.parseRequiredDate(req.date()), value, req.reason(),
                AttendanceAdjustConstants.ADJUST_SOURCE_MANUAL);
    }

    @Transactional
    public void setDayShift(AttendanceDayShiftRequest req) {
        dayAdjustWriteService.setDayShift(OrgIdUtils.parseOrNull(req.employeeId()),
                baseValidator.parseRequiredDate(req.date()), OrgIdUtils.parseOrNull(req.shiftId()),
                AttendanceAdjustConstants.SOURCE_MANUAL);
    }

    @Transactional
    public AttendanceMonthlyRecalcView recalcEmployee(AttendanceMonthlyRecalcRequest req) {
        return monthlyWriteService.recalcEmployee(req);
    }

    @Transactional
    public AttendanceMonthlyRecalcView recalcGroup(AttendanceMonthlyGroupRecalcRequest req) {
        return monthlyWriteService.recalcGroup(req);
    }

    @Transactional
    public AttendanceMonthlyView confirmMonthly(AttendanceMonthlyConfirmRequest req) {
        return monthlyWriteService.confirm(req);
    }

    @Transactional
    public AttendanceMonthlyView cancelConfirmMonthly(AttendanceMonthlyConfirmRequest req) {
        return monthlyWriteService.cancelConfirm(req);
    }

    @Transactional
    public AttendanceMonthlyView adjustMonthly(AttendanceMonthlyAdjustRequest req) {
        return groupMonthWriteService.adjust(req);
    }

    @Transactional
    public AttendanceGroupMonthView sealGroupMonth(AttendanceGroupMonthSealRequest req) {
        return groupMonthWriteService.seal(req);
    }

    @Transactional
    public AttendanceGroupMonthView unsealGroupMonth(AttendanceGroupMonthUnsealRequest req) {
        return groupMonthWriteService.unseal(req);
    }

    @Transactional(readOnly = true)
    public AttendanceExportView exportMonthly(long baseId, String year, String month,
            Long groupId, Boolean hasException) throws Exception {
        YearMonth ym = YearMonth.of(factory.requireYear(year), factory.requireMonth(month));
        List<AttendanceMonthlyView> rows = baseOperatingQuery.monthlies(
                baseId, String.valueOf(ym.getYear()), String.valueOf(ym.getMonthValue()),
                groupId, hasException, 1, EXPORT_PAGE_MAX).rows();
        return exportService.exportMonthlies(ym, rows, baseId);
    }

    public ResponseEntity<Resource> downloadExport(long baseId, String path) throws Exception {
        return exportFileStore.downloadForBase(baseId, path);
    }

    @Transactional
    public long ensureImplicitGroup(long baseId, String baseName) {
        return implicitGroupSupport.ensureImplicitGroup(baseId, baseName);
    }

    @Transactional(readOnly = true)
    public boolean isImplicitMonthSealed(long baseId, YearMonth ym) {
        return implicitGroupSupport.isImplicitMonthSealed(baseId, ym);
    }

    @Transactional
    public void sealImplicitMonth(long baseId, String baseName, YearMonth ym) {
        implicitGroupSupport.sealImplicitMonth(baseId, baseName, ym);
    }

    @Transactional
    public boolean unsealImplicitMonth(long baseId, YearMonth ym, String reason) {
        return implicitGroupSupport.unsealImplicitMonth(baseId, ym, reason);
    }
}
