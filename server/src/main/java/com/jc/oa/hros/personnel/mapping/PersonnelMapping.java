package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.EmployeeView;
import com.jc.oa.hros.personnel.dto.LeaveView;
import com.jc.oa.hros.personnel.dto.TransferView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.LeaveReasonEnum;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.SexEnum;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.time.LocalDate;

/**
 * 人事域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 维名 (部门/岗位/员工) 缺失一律折空串, 视图列恒 string 口径 (同 OrgMapping)。
 */
public final class PersonnelMapping {

    private PersonnelMapping() {
    }

    /** 员工行视图 (列表/写端点回读共用; 最近离职单可空, 供已离职行展示离职日/类型) */
    public static EmployeeView employeeView(PersonnelEmployeeEntity e, String departmentName,
            String positionName, PersonnelLeaveEntity latestLeave) {
        return new EmployeeView(e.getId(), OaTexts.text(e.getEmpNo()), OaTexts.text(e.getEmpName()),
                e.getSex(), SexEnum.textOf(e.getSex()), OaTexts.text(e.getMobile()),
                OaTexts.text(e.getEmail()), e.getDepartmentId(), OaTexts.text(departmentName),
                e.getPositionId(), OaTexts.text(positionName), e.getWorkType(),
                WorkTypeEnum.textOf(e.getWorkType()), e.getWorkStatus(),
                WorkStatusEnum.textOf(e.getWorkStatus()), date(e.getHireDate()),
                e.getProbationMonths(), date(e.getFormalDt()), date(e.getBirthday()),
                leaveDate(latestLeave), leaveTypeText(latestLeave), OaTexts.text(e.getRemark()));
    }

    private static String leaveDate(PersonnelLeaveEntity leave) {
        return leave == null ? OaConstants.EMPTY : date(leave.getLeaveDate());
    }

    private static String leaveTypeText(PersonnelLeaveEntity leave) {
        return leave == null ? OaConstants.EMPTY : LeaveTypeEnum.textOf(leave.getLeaveType());
    }

    /** 离职单行视图 (员工名参数化传入; 原因类别空 = 显示原因说明文字, 刀⑤ D31) */
    public static LeaveView leaveView(PersonnelLeaveEntity l, String employeeName) {
        return new LeaveView(l.getId(), l.getEmployeeId(), OaTexts.text(employeeName),
                l.getLeaveType(), LeaveTypeEnum.textOf(l.getLeaveType()), l.getLeaveReason(),
                leaveReasonText(l), OaTexts.text(l.getLeaveReasonDesc()),
                date(l.getApplyDate()), date(l.getLeaveDate()), l.getConfirmStatus(),
                confirmText(l.getConfirmStatus()), OaTexts.text(l.getRemark()));
    }

    /** 离职原因文本单源 (刀⑤ D31): 有类别显示类别名, 无类别显示原因说明文字 (列表/档案/台账共用) */
    public static String leaveReasonText(PersonnelLeaveEntity l) {
        String reason = LeaveReasonEnum.textOf(l.getLeaveReason());
        return reason.isEmpty() ? OaTexts.text(l.getLeaveReasonDesc()) : reason;
    }

    /** 异动单行视图 (员工名/新维名参数化传入) */
    public static TransferView transferView(PersonnelTransferEntity t, String employeeName,
            String newDepartmentName, String newPositionName) {
        return new TransferView(t.getId(), t.getEmployeeId(), OaTexts.text(employeeName),
                t.getTaskType(), TransferTaskTypeEnum.textOf(t.getTaskType()),
                t.getNewDepartmentId(), OaTexts.text(newDepartmentName),
                t.getNewPositionId(), OaTexts.text(newPositionName), date(t.getEffectiveDate()),
                OaTexts.text(t.getChangeReason()), t.getStatus(), transferStatusText(t.getStatus()));
    }

    /** 日期出 ISO 字符串 (null → 空串; 全局格式单源 OaTime, 红线 21a) */
    private static String date(LocalDate value) {
        return value == null ? OaConstants.EMPTY : value.format(OaTime.DATE);
    }

    private static String confirmText(Integer status) {
        if (status == null) {
            return OaConstants.EMPTY;
        }
        return status == PersonnelConstants.LEAVE_CONFIRMED
                ? PersonnelConstants.LEAVE_CONFIRMED_TEXT : PersonnelConstants.LEAVE_PENDING_TEXT;
    }

    private static String transferStatusText(Integer status) {
        if (status == null) {
            return OaConstants.EMPTY;
        }
        return status == PersonnelConstants.TRANSFER_EFFECTIVE
                ? PersonnelConstants.TRANSFER_EFFECTIVE_TEXT : PersonnelConstants.TRANSFER_PENDING_TEXT;
    }
}
