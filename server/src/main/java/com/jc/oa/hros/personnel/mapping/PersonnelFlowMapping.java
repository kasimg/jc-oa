package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.CareerRowView;
import com.jc.oa.hros.personnel.dto.HistoryRowView;
import com.jc.oa.hros.personnel.dto.OnLeaveRowView;
import com.jc.oa.hros.personnel.dto.ProbationRowView;
import com.jc.oa.hros.personnel.dto.RecycleRowView;
import com.jc.oa.hros.personnel.dto.TransferRecordView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpCareerEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpHistoryEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpRecycleEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 人事流程读映射 (纯函数 entity→view; 维名参数化传入, 缺失折空串/「无」)。
 * 异动行 content 按原站中文句口径现拼 (old/new 成对, 原因后缀只在有值时出现)。
 */
public final class PersonnelFlowMapping {

    private PersonnelFlowMapping() {
    }

    /** 异动记录行 (taskStatus 出原站码 1待生效/2已生效/3已撤销, 内部码 +1)。 */
    public static TransferRecordView transferRecord(PersonnelTransferEntity t, String employeeName,
            Map<Long, String> departments, Map<Long, String> positions) {
        String oldDep = name(departments, t.getOldDepartmentId());
        String newDep = name(departments, t.getNewDepartmentId());
        String oldPos = name(positions, t.getOldPositionId());
        String newPos = name(positions, t.getNewPositionId());
        return new TransferRecordView(t.getId(), t.getEmployeeId(), OaTexts.text(employeeName),
                t.getTaskType(), TransferTaskTypeEnum.textOf(t.getTaskType()),
                date(t.getEffectiveDate()), t.getStatus() + 1,
                transferStatusText(t.getStatus()),
                t.getOldDepartmentId(), oldDep, t.getNewDepartmentId(), newDep,
                t.getOldPositionId(), oldPos, t.getNewPositionId(), newPos,
                OaTexts.text(t.getTaskNumber()),
                transferContent(t, employeeName, departments, positions),
                OaTexts.text(t.getChangeReason()), OaTexts.text(t.getCancelReason()));
    }

    /** 异动正文: 「张三于2026-11-05办理调岗，部门由A变更为B，异动原因：…」 */
    public static String transferContent(PersonnelTransferEntity t, String employeeName,
            Map<Long, String> departments, Map<Long, String> positions) {
        List<String> parts = new ArrayList<>();
        String oldDep = contentName(departments, t.getOldDepartmentId());
        String newDep = contentName(departments, t.getNewDepartmentId());
        if (!OaTexts.hasText(OaTexts.trim(newDep))
                || !OaTexts.trim(oldDep).equals(OaTexts.trim(newDep))) {
            parts.add(String.format(PersonnelFlowTexts.DEP_CHANGE,
                    contentName(departments, t.getOldDepartmentId()),
                    contentName(departments, t.getNewDepartmentId())));
        }
        String oldPos = contentName(positions, t.getOldPositionId());
        String newPos = contentName(positions, t.getNewPositionId());
        if (!OaTexts.hasText(OaTexts.trim(newPos))
                || !OaTexts.trim(oldPos).equals(OaTexts.trim(newPos))) {
            parts.add(String.format(PersonnelFlowTexts.POSITION_CHANGE,
                    contentName(positions, t.getOldPositionId()),
                    contentName(positions, t.getNewPositionId())));
        }
        String head = String.format(PersonnelFlowTexts.HISTORY_TRANSFER,
                OaTexts.text(employeeName), date(t.getEffectiveDate()),
                TransferTaskTypeEnum.textOf(t.getTaskType()),
                String.join(PersonnelFlowTexts.CHANGE_JOINER, parts));
        List<String> sentences = new ArrayList<>();
        sentences.add(head);
        if (OaTexts.hasText(t.getChangeReason())) {
            sentences.add(String.format(PersonnelFlowTexts.HISTORY_TRANSFER_REASON,
                    OaTexts.trim(t.getChangeReason())));
        }
        return String.join(OaConstants.EMPTY, sentences);
    }

    /** 人事动态行 (时间串按全局 DATE_TIME 口径)。 */
    public static HistoryRowView history(PersonnelEmpHistoryEntity h) {
        return new HistoryRowView(
                h.getAddDt() == null ? OaConstants.EMPTY : OaTime.DATE_TIME.format(h.getAddDt()),
                OaTexts.text(h.getContent()), OaTexts.text(h.getEmpDetailUrl()),
                OaTexts.text(h.getRemark()));
    }

    /** 任职记录行 (维名缺失折空串)。 */
    public static CareerRowView career(PersonnelEmpCareerEntity c, String employeeName, String empNo,
            Map<Long, String> departments, Map<Long, String> positions, Map<Long, String> levels) {
        return new CareerRowView(c.getId(), c.getEmployeeId(), OaTexts.text(employeeName),
                OaTexts.text(empNo), c.getRecordType(), date(c.getStartDt()), date(c.getEndDt()),
                c.getDepId(), name(departments, c.getDepId()),
                c.getPositionId(), name(positions, c.getPositionId()),
                c.getJobLevelId(), name(levels, c.getJobLevelId()),
                c.getWorkType(), OaTexts.text(c.getCareerRemark()), date(c.getCareerDt()));
    }

    /** 待离职行 (司龄按入职日到当天自然日)。 */
    public static OnLeaveRowView onLeave(PersonnelEmployeeEntity e, PersonnelLeaveEntity leave,
            String departmentName, String positionName, Integer approvalStatus) {
        return new OnLeaveRowView(e.getId(), OaTexts.text(e.getEmpName()),
                OaTexts.text(e.getEmpNo()), e.getDepartmentId(), OaTexts.text(departmentName),
                OaTexts.text(positionName), date(e.getHireDate()), workAge(e.getHireDate()),
                date(leave.getLeaveDate()), date(leave.getApplyDate()),
                leave.getLeaveType(), LeaveTypeEnum.textOf(leave.getLeaveType()),
                leave.getLeaveReason(), PersonnelMapping.leaveReasonText(leave),
                OaTexts.text(leave.getLeaveReasonDesc()), leave.getId(),
                OaTexts.text(leave.getRemark()), approvalStatus);
    }

    /** 回收站行 (deleteDt 毫秒时间戳)。 */
    public static RecycleRowView recycle(PersonnelEmpRecycleEntity r) {
        return new RecycleRowView(r.getId(), r.getEmployeeId(), OaTexts.text(r.getEmpName()),
                OaTexts.text(r.getMobile()), OaTexts.text(r.getEmail()), r.getDepId(),
                OaTexts.text(r.getDepName()), OaTexts.text(r.getJobTitleName()),
                date(r.getHireDate()), r.getWorkStatus(), r.getWorkType(),
                r.getDeleteDt() == null ? 0L
                        : r.getDeleteDt().atZone(OaTime.ZONE).toInstant().toEpochMilli(),
                r.getOpenUserId(), OaTexts.text(r.getOpenid()), OaTexts.text(r.getWeworkUserId()));
    }

    /** 试用到期提醒行。 */
    public static ProbationRowView probation(PersonnelEmployeeEntity e, String departmentName,
            String positionName, Integer pendingApprovalStatus) {
        LocalDate due = probationDue(e);
        long daysLeft = due == null ? 0L : ChronoUnit.DAYS.between(OaTime.today(), due);
        return new ProbationRowView(e.getId(), OaTexts.text(e.getEmpName()),
                OaTexts.text(e.getEmpNo()), OaTexts.text(departmentName),
                OaTexts.text(positionName), date(e.getHireDate()), e.getProbationMonths(),
                date(due), daysLeft, pendingApprovalStatus);
    }

    /** 试用到期日 = 入职日 + 试用月数 (缺任一项 = null)。 */
    public static LocalDate probationDue(PersonnelEmployeeEntity e) {
        if (e.getHireDate() == null || e.getProbationMonths() == null
                || e.getProbationMonths() <= 0) {
            return null;
        }
        return e.getHireDate().plusMonths(e.getProbationMonths());
    }

    /** 司龄文案「N天」(入职日空 → 空串)。 */
    private static String workAge(LocalDate hireDate) {
        if (hireDate == null) {
            return OaConstants.EMPTY;
        }
        long days = Math.max(ChronoUnit.DAYS.between(hireDate, OaTime.today()), 0L);
        return String.format(PersonnelFlowTexts.WORK_AGE_TEMPLATE, days);
    }

    private static String transferStatusText(Integer status) {
        if (status == null) {
            return OaConstants.EMPTY;
        }
        if (status == PersonnelConstants.TRANSFER_EFFECTIVE) {
            return PersonnelConstants.TRANSFER_EFFECTIVE_TEXT;
        }
        return status == PersonnelConstants.TRANSFER_CANCELLED
                ? PersonnelConstants.TRANSFER_CANCELLED_TEXT : PersonnelConstants.TRANSFER_PENDING_TEXT;
    }

    private static String name(Map<Long, String> names, Long id) {
        return id == null ? OaConstants.EMPTY : OaTexts.text(names.get(id));
    }

    private static String contentName(Map<Long, String> names, Long id) {
        String value = name(names, id);
        return OaTexts.hasText(value) ? value : PersonnelFlowTexts.EMPTY_NAME;
    }

    private static String date(LocalDate value) {
        return value == null ? OaConstants.EMPTY : OaTime.DATE.format(value);
    }
}
