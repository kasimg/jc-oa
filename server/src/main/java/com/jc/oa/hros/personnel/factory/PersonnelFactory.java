package com.jc.oa.hros.personnel.factory;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelProps;
import com.jc.oa.hros.personnel.dto.EmployeeSaveRequest;
import com.jc.oa.hros.personnel.dto.LeaveApplyRequest;
import com.jc.oa.hros.personnel.dto.TransferApplyRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldValueEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.EntrySourceEnum;
import com.jc.oa.hros.personnel.enums.LeaveReasonEnum;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.SexEnum;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.time.LocalDate;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 人事域写路径实体造行单源 (红线 E20: new + set 住 factory/)。
 * 值域闸 (姓名字符集/性别枚举码/试用期区间/离职与异动枚举) 全部在此收口,
 * 口径对齐写侧探测台账 (800014 姓名特殊符号 / 800015 枚举码 / 800016 必填);
 * 维表引用 (部门/岗位存在性) 与状态机编排留在 WriteService。
 * 返回实体不带 id / work_status, 更新场景由 WriteService 补。
 */
@Component
@RequiredArgsConstructor
public class PersonnelFactory {

    private static final Pattern EMP_NAME = Pattern.compile(PersonnelConstants.EMP_NAME_REGEX);

    private final PersonnelProps props;

    /** 员工主档实体 (新增/编辑共用; hireDate 允许未来 —— 待入职建档语义, 确认入职才拦) */
    public PersonnelEmployeeEntity employee(EmployeeSaveRequest req, Long departmentId, Long positionId) {
        String name = checkedName(req.empName());
        assertSex(req.sex());
        assertProbation(req.probationMonths(), false);
        assertWorkType(req.workType());
        PersonnelEmployeeEntity e = new PersonnelEmployeeEntity();
        e.setEmpNo(OaTexts.blankToNull(req.empNo()));
        e.setEmpName(name);
        e.setSex(req.sex());
        e.setMobile(OaTexts.blankToNull(req.mobile()));
        e.setEmail(OaTexts.blankToNull(req.email()));
        e.setDepartmentId(departmentId);
        e.setPositionId(positionId);
        e.setHireDate(optionalDate(req.hireDate()));
        e.setProbationMonths(req.probationMonths());
        e.setRemark(OaTexts.blankToNull(req.remark()));
        e.setAccount(OaTexts.blankToNull(req.account()));
        e.setSeatNo(OaTexts.blankToNull(req.seatNo()));
        e.setWorkType(req.workType() == null ? WorkTypeEnum.FULL_TIME.code() : req.workType());
        e.setEntrySource(EntrySourceEnum.MANUAL.code());
        return e;
    }

    /** 用工性质码闸 (空 = 未传, 建档按全职; 传了必须在 WorkTypeEnum 内) */
    public void assertWorkType(Integer workType) {
        if (workType != null && WorkTypeEnum.ofCode(workType) == null) {
            throw PersonnelErrorCode.WORK_TYPE_INVALID.of(workType);
        }
    }

    /** 离职单实体 (确认态由写服务置 0; applyDate = 服务端当天, 禁前端传) */
    public PersonnelLeaveEntity leave(LeaveApplyRequest req, Long employeeId, LocalDate leaveDate) {
        if (!LeaveTypeEnum.valid(req.leaveType())) {
            throw PersonnelErrorCode.LEAVE_TYPE_INVALID.of();
        }
        // 刀⑤ D31: 类别可空 (本人发起不记类别); 非空才校验合法
        if (req.leaveReason() != null && !LeaveReasonEnum.valid(req.leaveReason())) {
            throw PersonnelErrorCode.LEAVE_REASON_INVALID.of(OaTexts.text(req.leaveReason()));
        }
        PersonnelLeaveEntity l = new PersonnelLeaveEntity();
        l.setEmployeeId(employeeId);
        l.setLeaveType(req.leaveType());
        l.setLeaveReason(req.leaveReason());
        l.setLeaveReasonDesc(OaTexts.blankToNull(req.leaveReasonDesc()));
        l.setApplyDate(OaTime.today());
        l.setLeaveDate(leaveDate);
        l.setConfirmStatus(PersonnelConstants.LEAVE_PENDING);
        l.setRemark(OaTexts.blankToNull(req.remark()));
        return l;
    }

    /** 异动单实体 (状态由写服务置待生效) */
    public PersonnelTransferEntity transfer(TransferApplyRequest req, Long employeeId,
            Long newDepartmentId, Long newPositionId, LocalDate effectiveDate) {
        if (!TransferTaskTypeEnum.valid(req.taskType())) {
            throw PersonnelErrorCode.TRANSFER_TYPE_INVALID.of();
        }
        if (newDepartmentId == null && newPositionId == null) {
            throw PersonnelErrorCode.TRANSFER_TARGET_EMPTY.of();
        }
        PersonnelTransferEntity t = new PersonnelTransferEntity();
        t.setEmployeeId(employeeId);
        t.setTaskType(req.taskType());
        t.setNewDepartmentId(newDepartmentId);
        t.setNewPositionId(newPositionId);
        t.setEffectiveDate(effectiveDate);
        t.setChangeReason(OaTexts.blankToNull(req.changeReason()));
        t.setStatus(PersonnelConstants.TRANSFER_PENDING);
        return t;
    }

    /** 试用期区间闸 (confirmRequired = 确认入职场景必填; 建档场景允许未填) */
    public void assertProbation(Integer months, boolean required) {
        if (months == null) {
            if (required) {
                throw PersonnelErrorCode.EMP_PROBATION_INVALID.of();
            }
            return;
        }
        if (months < 0 || months > props.probationMaxMonths()) {
            throw PersonnelErrorCode.EMP_PROBATION_INVALID.of();
        }
    }

    /** 姓名字符集闸 (全量编辑复用; 返回去空白后的姓名) */
    public String checkedName(String raw) {
        String name = OaTexts.text(OaTexts.trim(raw));
        if (!EMP_NAME.matcher(name).matches()) {
            throw PersonnelErrorCode.EMP_NAME_INVALID.of();
        }
        return name;
    }

    /** 性别枚举码闸 (全量编辑复用) */
    public void assertSex(Integer sex) {
        if (!SexEnum.valid(sex)) {
            throw PersonnelErrorCode.EMP_SEX_INVALID.of();
        }
    }

    /**
     * 全量编辑的审计填充载体: 业务列全部走 Wrapper 显式 set (含清空),
     * 该空行只用于触发 MetaObjectHandler 回填 updated_at/updated_by。
     */
    public PersonnelEmployeeEntity auditRow() {
        return new PersonnelEmployeeEntity();
    }

    /** 自定义字段值行 (员工 × 字段唯一, 值恒文本) */
    public PersonnelEmpFieldValueEntity customValue(Long employeeId, String fieldKey, String value) {
        PersonnelEmpFieldValueEntity entity = new PersonnelEmpFieldValueEntity();
        entity.setEmployeeId(employeeId);
        entity.setFieldKey(fieldKey);
        entity.setFieldValue(value);
        return entity;
    }

    /** yyyy-MM-dd 解析闸: 传了值但解析不出 = PER-1007 (空 = 未传, 出 null) */
    public LocalDate optionalDate(String raw) {
        if (!OaTexts.hasText(raw)) {
            return null;
        }
        return requireDate(raw);
    }

    /** 必填日期闸 (解析失败带原值出 PER-1007) */
    public LocalDate requireDate(String raw) {
        LocalDate date = OaTime.parseDate(raw);
        if (date == null) {
            throw PersonnelErrorCode.DATE_INVALID.of(OaTexts.text(OaTexts.trim(raw)));
        }
        return date;
    }
}
