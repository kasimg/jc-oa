package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 人事流程与入口读面表头列白名单注册表 (employees / intents / transfers / on-leave /
 * recycle / hr-history / probations / careers)。
 */
@Component
@RequiredArgsConstructor
public class PersonnelFlowFilterRegistry {

    private static final String SORT_DEPT = "NULLIF(BTRIM(d.name), '')";
    private static final String SORT_POS = "NULLIF(BTRIM(p.name), '')";
    private static final String SORT_LEVEL = "NULLIF(BTRIM(jl.name), '')";
    private static final String EXPR_EMP_NAME = "e.emp_name";
    private static final String EXPR_DEPT_ID = "e.department_id";
    private static final String EXPR_POS_ID = "e.position_id";
    private static final String EXPR_HIRE_DATE = "e.hire_date";
    private static final String COL_EMP_NO = "empNo";
    private static final String COL_EMP_NAME = "empName";
    private static final String COL_MOBILE = "mobile";
    private static final String COL_DEPT = "departmentName";
    private static final String COL_DEP_NAME = "depName";
    private static final String COL_POS = "positionName";
    private static final String COL_HIRE_DATE = "hireDate";
    private static final String COL_STATUS = "status";
    private static final String COL_WORK_TYPE = "workTypeText";
    private static final String KEY_WORK_TYPE = "workType";
    private static final String COL_LEAVE_DATE = "leaveDate";
    private static final String COL_LEAVE_TYPE = "leaveTypeText";
    private static final String COL_ADD_DT = "addDt";
    private static final String COL_APPROVAL = "approval";
    private static final String COL_REMARK = "remark";

    private static final Map<Integer, String> TRANSFER_STATUS_LABELS = Map.of(
            PersonnelConstants.TRANSFER_PENDING, PersonnelConstants.TRANSFER_PENDING_TEXT,
            PersonnelConstants.TRANSFER_EFFECTIVE, PersonnelConstants.TRANSFER_EFFECTIVE_TEXT,
            PersonnelConstants.TRANSFER_CANCELLED, PersonnelConstants.TRANSFER_CANCELLED_TEXT);

    private static final Map<Integer, String> CAREER_TYPE_LABELS = Map.of(
            PersonnelConstants.CAREER_ENTRY, "入职",
            PersonnelConstants.CAREER_TRANSFER, "异动");

    private final PersonnelFilterDictSupport dicts;

    /** /api/personnel/employees 列白名单。 */
    public TableFilterRegistry employeesRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NO, "e.emp_no", Set.of(COL_EMP_NO))
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .textCol(COL_MOBILE, "e.mobile", Set.of(COL_MOBILE))
                .longDictCol(COL_DEPT, EXPR_DEPT_ID, SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT, "departmentId", "department"))
                .longDictCol(COL_POS, EXPR_POS_ID, SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS, "positionId"))
                .column(PersonnelFilterDictSupport.workTypeCol(
                        COL_WORK_TYPE, "e.work_type", Set.of(COL_WORK_TYPE, KEY_WORK_TYPE)))
                .column(PersonnelFilterDictSupport.workStatusCol(
                        COL_STATUS, "e.work_status", Set.of(COL_STATUS, "workStatus")))
                .dateCol(COL_HIRE_DATE, EXPR_HIRE_DATE, Set.of(COL_HIRE_DATE))
                .dateCol("formalDate", "e.formal_dt", Set.of("formalDate"))
                .dateCol(COL_LEAVE_DATE, "ll.leave_date", Set.of(COL_LEAVE_DATE))
                .column(PersonnelFilterDictSupport.leaveTypeCol(
                        COL_LEAVE_TYPE, "ll.leave_type", Set.of(COL_LEAVE_TYPE)))
                .build();
    }

    /** /api/personnel/intent/list 与 /give-up-list 列白名单。 */
    public TableFilterRegistry intentsRegistry(boolean giveUp) {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .textCol(COL_MOBILE, "e.mobile", Set.of(COL_MOBILE))
                .dateCol(COL_HIRE_DATE, EXPR_HIRE_DATE, Set.of(COL_HIRE_DATE))
                .column(PersonnelFilterDictSupport.workTypeCol(
                        COL_WORK_TYPE, "e.work_type", Set.of(COL_WORK_TYPE, KEY_WORK_TYPE)))
                .numberCol("probation", "e.probation_months",
                        Set.of("probation", "probationMonths"))
                .longDictCol(COL_DEPT, EXPR_DEPT_ID, SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT, "department", "departmentId"))
                .longDictCol(COL_POS, EXPR_POS_ID, SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS, "positionId"))
                .column(PersonnelFilterDictSupport.workStatusCol(
                        COL_STATUS, "e.work_status", Set.of(COL_STATUS)));
        if (giveUp) {
            builder.dateCol("giveUpDt", "timezone('Asia/Shanghai', e.give_up_dt)",
                    Set.of("giveUpDt"));
        } else {
            builder.dateCol(COL_ADD_DT, "timezone('Asia/Shanghai', e.created_at)",
                    Set.of(COL_ADD_DT));
        }
        return builder.build();
    }

    /** /api/personnel/transfer/records 列白名单。 */
    public TableFilterRegistry transfersRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        return TableFilterRegistry.builder()
                .textCol("employeeName", EXPR_EMP_NAME, Set.of("employeeName"))
                .intDictCol("taskTypeName", "t.task_type",
                        raw -> TableFilterLabelSupport.intLabel(raw, TransferTaskTypeEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(TransferTaskTypeEnum.values(),
                                TransferTaskTypeEnum::code, TransferTaskTypeEnum::text, kw),
                        Set.of("taskTypeName", "taskType"))
                .dateCol("effectiveDate", "t.effective_date", Set.of("effectiveDate"))
                .intDictCol("taskStatusName", "t.status",
                        raw -> mapLabel(TRANSFER_STATUS_LABELS, raw),
                        kw -> matchMapEnum(TRANSFER_STATUS_LABELS, kw),
                        Set.of("taskStatusName", "taskStatus"))
                .longDictCol("oldDepName", "t.old_department_id", "NULLIF(BTRIM(od.name), '')",
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("oldDepName"))
                .longDictCol("newDepName", "t.new_department_id", "NULLIF(BTRIM(nd.name), '')",
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("newDepName"))
                .longDictCol("oldPositionName", "t.old_position_id", "NULLIF(BTRIM(op.name), '')",
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of("oldPositionName"))
                .longDictCol("newPositionName", "t.new_position_id", "NULLIF(BTRIM(np.name), '')",
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of("newPositionName"))
                .textCol("taskNumber", "t.task_number", Set.of("taskNumber"))
                .build();
    }

    /** /api/personnel/leave/on-leave-list 列白名单。 */
    public TableFilterRegistry onLeaveRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .textCol(COL_EMP_NO, "e.emp_no", Set.of(COL_EMP_NO))
                .longDictCol(COL_DEPT, EXPR_DEPT_ID, SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT, "depId", COL_DEP_NAME))
                .longDictCol(COL_POS, EXPR_POS_ID, SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .dateCol(COL_HIRE_DATE, EXPR_HIRE_DATE, Set.of(COL_HIRE_DATE))
                .dateCol(COL_LEAVE_DATE, "l.leave_date", Set.of(COL_LEAVE_DATE))
                .column(PersonnelFilterDictSupport.leaveTypeCol(
                        COL_LEAVE_TYPE, "l.leave_type", Set.of(COL_LEAVE_TYPE, "leaveType")))
                .column(PersonnelFilterDictSupport.leaveReasonCol(
                        "leaveReason", "l.leave_reason", Set.of("leaveReason", "leaveReasonText")))
                .textCol(COL_REMARK, "l.remark", Set.of(COL_REMARK))
                .column(PersonnelFilterDictSupport.approvalCol(
                        COL_APPROVAL, "af.status", Set.of(COL_APPROVAL, "approvalStatus")))
                .build();
    }

    /** /api/personnel/recycle 列白名单。 */
    public TableFilterRegistry recycleRegistry() {
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, "r.emp_name", Set.of(COL_EMP_NAME))
                .textCol(COL_MOBILE, "r.mobile", Set.of(COL_MOBILE))
                .textCol("email", "r.email", Set.of("email"))
                .textCol(COL_DEP_NAME, "r.dep_name", Set.of(COL_DEP_NAME))
                .textCol("jobTitleName", "r.job_title_name", Set.of("jobTitleName"))
                .dateCol(COL_HIRE_DATE, "r.hire_date", Set.of(COL_HIRE_DATE))
                .column(PersonnelFilterDictSupport.workStatusCol(
                        "workStatus", "r.work_status", Set.of("workStatus")))
                .column(PersonnelFilterDictSupport.workTypeCol(
                        KEY_WORK_TYPE, "r.work_type", Set.of(KEY_WORK_TYPE)))
                .dateCol("deleteDt", "timezone('Asia/Shanghai', r.delete_dt)", Set.of("deleteDt"))
                .build();
    }

    /** /api/personnel/employee/hr-history 列白名单。 */
    public TableFilterRegistry historyRegistry() {
        return TableFilterRegistry.builder()
                .dateCol(COL_ADD_DT, "timezone('Asia/Shanghai', h.add_dt)", Set.of(COL_ADD_DT))
                .textCol("content", "h.content", Set.of("content"))
                .textCol(COL_REMARK, "h.remark", Set.of(COL_REMARK))
                .build();
    }

    /** /api/personnel/employee/probations 列白名单。 */
    public TableFilterRegistry probationsRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        String dueExpr = "CAST(e.hire_date + (e.probation_months * interval '1 month') AS DATE)";
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .textCol(COL_EMP_NO, "e.emp_no", Set.of(COL_EMP_NO))
                .longDictCol(COL_DEP_NAME, EXPR_DEPT_ID, SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEP_NAME, COL_DEPT))
                .longDictCol(COL_POS, EXPR_POS_ID, SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .dateCol(COL_HIRE_DATE, EXPR_HIRE_DATE, Set.of(COL_HIRE_DATE))
                .numberCol("probationMonths", "e.probation_months", Set.of("probationMonths"))
                .dateCol("dueDate", dueExpr, Set.of("dueDate"))
                .numberCol("daysLeft", "(" + dueExpr
                        + " - CAST(timezone('Asia/Shanghai', now()) AS DATE))",
                        Set.of("daysLeft"))
                .column(PersonnelFilterDictSupport.approvalCol(
                        COL_APPROVAL, "af.status", Set.of(COL_APPROVAL, "pendingApprovalStatus")))
                .build();
    }

    /** /api/personnel/employee/careers 列白名单。 */
    public TableFilterRegistry careersRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        Map<String, String> levelLabels = dicts.jobLevelLabels();
        return TableFilterRegistry.builder()
                .intDictCol("recordType", "c.record_type",
                        raw -> mapLabel(CAREER_TYPE_LABELS, raw),
                        kw -> matchMapEnum(CAREER_TYPE_LABELS, kw),
                        Set.of("recordType"))
                .dateCol("startDt", "c.start_dt", Set.of("startDt"))
                .dateCol("endDt", "c.end_dt", Set.of("endDt"))
                .longDictCol(COL_DEP_NAME, "c.dep_id", SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEP_NAME, "depId"))
                .longDictCol(COL_POS, "c.position_id", SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS, "positionId"))
                .longDictCol("jobLevelName", "c.job_level_id", SORT_LEVEL,
                        levelLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(levelLabels, kw),
                        Set.of("jobLevelName", "jobLevelId"))
                .column(PersonnelFilterDictSupport.workTypeCol(
                        KEY_WORK_TYPE, "c.work_type", Set.of(KEY_WORK_TYPE)))
                .textCol("careerRemark", "c.career_remark", Set.of("careerRemark"))
                .dateCol("careerDt", "c.career_dt", Set.of("careerDt"))
                .build();
    }

    private static String mapLabel(Map<Integer, String> map, String raw) {
        Integer code = OaTexts.intOr(raw, null);
        return code == null ? raw : map.getOrDefault(code, raw);
    }

    private static List<String> matchMapEnum(Map<Integer, String> map, String kw) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        return map.entrySet().stream()
                .filter(e -> e.getValue().toLowerCase(Locale.ROOT).contains(lower))
                .map(e -> String.valueOf(e.getKey()))
                .toList();
    }
}
