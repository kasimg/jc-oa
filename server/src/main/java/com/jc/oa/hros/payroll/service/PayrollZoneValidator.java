package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.enums.PayrollZoneEnum;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 薪酬区归属校验器 (V333/V463, 红线 I-24 校验外置):
 * 员工当前部门归属与操作区一致 / 考勤组自动判区等于当前区且非混合 / 考勤组在区可见。
 */
@Component
@RequiredArgsConstructor
public class PayrollZoneValidator {

    private final PayrollZoneService zoneService;

    /** 写口员工归属: 管理区拒保密区(SAL-1138)与已启用基地(SAL-1141); 保密区拒非保密区(SAL-1137); 基地拒非本基地(SAL-1142) */
    public void assertEmployeeInCurrentZone(Long employeeId) {
        if (employeeId == null || PayrollZoneHolder.cross()) {
            return;
        }
        boolean confidential = zoneService.isConfidentialEmployee(employeeId);
        if (PayrollZoneHolder.confidential()) {
            assertConfidentialEmployee(confidential);
        } else if (PayrollZoneHolder.isBase()) {
            assertBaseEmployee(confidential, zoneService.baseIdOfEmployee(employeeId));
        } else {
            assertManagementEmployee(confidential, zoneService.baseIdOfEmployee(employeeId));
        }
    }

    private static void assertConfidentialEmployee(boolean confidential) {
        if (!confidential) {
            throw PayrollErrorCode.EMPLOYEE_NOT_CONFIDENTIAL.of();
        }
    }

    private static void assertBaseEmployee(boolean confidential, Long empBaseId) {
        if (confidential || !Objects.equals(PayrollZoneHolder.requireBaseId(), empBaseId)) {
            throw PayrollErrorCode.EMPLOYEE_NOT_IN_BASE.of();
        }
    }

    private static void assertManagementEmployee(boolean confidential, Long empBaseId) {
        if (confidential) {
            throw PayrollErrorCode.EMPLOYEE_IN_CONFIDENTIAL.of();
        }
        if (empBaseId != null) {
            throw PayrollErrorCode.EMPLOYEE_IN_BASE_OPERATING.of();
        }
    }

    /** 薪资配置写/算薪闸: 考勤组自动判区须等于当前区且非混合 (SAL-1139/1140) */
    public void assertAttendanceGroupInCurrentZone(Long attGroupId) {
        if (attGroupId == null) {
            return;
        }
        PayrollZoneService.GroupZoneInfo info = zoneService.zoneInfoOfGroup(attGroupId);
        if (info.zone() == PayrollZoneService.AttendanceGroupZone.MIXED) {
            throw PayrollErrorCode.GROUP_ZONE_MIXED.of(attGroupName(attGroupId));
        }
        if (!zoneService.groupMatchesCurrentZone(info)) {
            throw PayrollErrorCode.GROUP_ZONE_MISMATCH.of(attGroupName(attGroupId));
        }
    }

    /** 考勤组自动判区是否匹配当前区 (读面布尔判定) */
    public boolean groupVisibleInCurrentZone(PayrollGroupEntity group) {
        return zoneService.groupMatchesCurrentZone(zoneService.zoneInfoOfGroup(group.getAttGroupId()));
    }

    /** 考勤组读面: 自动判区不匹配当前区 → 同查无 SAL-1020 (不泄露组存在性) */
    public void requireGroupVisibleInCurrentZone(PayrollGroupEntity group, String errorArg) {
        if (!zoneService.groupMatchesCurrentZone(zoneService.zoneInfoOfGroup(group.getAttGroupId()))) {
            throw PayrollErrorCode.GROUP_NOT_FOUND.of(errorArg);
        }
    }

    /** 考勤组成员混组闸: 最终成员集混有镇江保密区/已启用基地与普通部门人员 → ATT-1117 */
    public void assertNotMixed(Collection<Long> employeeIds) {
        if (zoneService.zoneOfMembersWith(employeeIds, null)
                == PayrollZoneService.AttendanceGroupZone.MIXED) {
            throw AttendanceErrorCode.GROUP_ZONE_MIXED.of();
        }
    }

    /** 员工是否属于当前薪酬区 (管理区排除保密区与已启用基地; 基地仅限本基地) */
    public boolean employeeVisibleInCurrentZone(Long employeeId) {
        boolean confidentialEmployee = zoneService.isConfidentialEmployee(employeeId);
        if (PayrollZoneHolder.current() == PayrollZoneEnum.CONFIDENTIAL) {
            return confidentialEmployee;
        }
        Long empBaseId = zoneService.baseIdOfEmployee(employeeId);
        if (PayrollZoneHolder.isBase()) {
            return !confidentialEmployee && Objects.equals(PayrollZoneHolder.requireBaseId(), empBaseId);
        }
        return !confidentialEmployee && empBaseId == null;
    }

    /** 档案详情范围校验 (非基地按 dataScope 拦未授权员工 → SAL-1030) */
    public void requireDetailScopeVisible(long employeeId, Set<Long> visible) {
        if (visible != null && !visible.contains(employeeId)) {
            throw PayrollErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
    }

    /** 基地档案详情隔离校验 (非本基地且本基地无历史版本的员工 → SAL-1030) */
    public void requireBaseDetailVisible(long employeeId, boolean noVersions) {
        if (PayrollZoneHolder.isBase() && noVersions && !employeeVisibleInCurrentZone(employeeId)) {
            throw PayrollErrorCode.EMPLOYEE_NOT_FOUND.of(OaTexts.text(employeeId));
        }
    }

    public String attGroupDisplayName(Long attGroupId) {
        return zoneService.attGroupDisplayName(attGroupId);
    }

    private String attGroupName(Long attGroupId) {
        return OaTexts.text(zoneService.attGroupDisplayName(attGroupId));
    }
}
