package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 异动台账四页签表头列白名单注册表 (entry / formal / change / leave)。
 */
@Component
@RequiredArgsConstructor
public class PersonnelLedgerFilterRegistry {

    private static final String COL_EMP_NAME = "employeeName";
    private static final String EXPR_EMP_NAME = "e.emp_name";
    private static final String COL_DEPT = "departmentName";
    private static final String COL_POS = "positionName";
    private static final String COL_LEVEL = "jobLevelName";
    private static final String COL_LEADER = "leaderName";
    private static final String COL_OP = "operatorName";
    private static final String SORT_DEPT = "NULLIF(BTRIM(d.name), '')";
    private static final String SORT_POS = "NULLIF(BTRIM(p.name), '')";
    private static final String SORT_LEVEL = "NULLIF(BTRIM(jl.name), '')";

    private final PersonnelFilterDictSupport dicts;

    /** 按页签返回对应列白名单 (tab 非法时返回 null, 由服务层折 PER-1108)。 */
    public TableFilterRegistry registryFor(String tab) {
        return switch (tab) {
            case PersonnelConstants.LEDGER_TAB_ENTRY -> entryRegistry();
            case PersonnelConstants.LEDGER_TAB_FORMAL -> formalRegistry();
            case PersonnelConstants.LEDGER_TAB_CHANGE -> changeRegistry();
            case PersonnelConstants.LEDGER_TAB_LEAVE -> leaveRegistry();
            default -> null;
        };
    }

    private TableFilterRegistry entryRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        Map<String, String> levelLabels = dicts.jobLevelLabels();
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .dateCol("entryDate", "c.start_dt", Set.of("entryDate"))
                .longDictCol(COL_DEPT, "c.dep_id", SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT))
                .longDictCol(COL_POS, "c.position_id", SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .longDictCol(COL_LEVEL, "c.job_level_id", SORT_LEVEL,
                        levelLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(levelLabels, kw),
                        Set.of(COL_LEVEL))
                .textCol(COL_LEADER, "ld.emp_name", Set.of(COL_LEADER))
                .textCol(COL_OP, "COALESCE(NULLIF(BTRIM(u.nickname), ''), u.username)",
                        Set.of(COL_OP))
                .build();
    }

    private TableFilterRegistry formalRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        Map<String, String> levelLabels = dicts.jobLevelLabels();
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .dateCol("formalDate", "ft.formal_date", Set.of("formalDate"))
                .numberCol("probation", "ft.probation_months",
                        Set.of("probation", "probationMonths"))
                .longDictCol(COL_DEPT, "ft.department_id", SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT))
                .longDictCol(COL_POS, "ft.position_id", SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .longDictCol(COL_LEVEL, "ft.job_level_id", SORT_LEVEL,
                        levelLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(levelLabels, kw),
                        Set.of(COL_LEVEL))
                .textCol(COL_LEADER, "ld.emp_name", Set.of(COL_LEADER))
                .textCol("note", "ft.note", Set.of("note"))
                .textCol(COL_OP, "COALESCE(NULLIF(BTRIM(u.nickname), ''), u.username)",
                        Set.of(COL_OP))
                .build();
    }

    private TableFilterRegistry changeRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        Map<String, String> levelLabels = dicts.jobLevelLabels();
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .intDictCol("taskTypeText", "t.task_type",
                        raw -> TableFilterLabelSupport.intLabel(raw, TransferTaskTypeEnum::textOf),
                        kw -> TableFilterLabelSupport.matchIntEnum(TransferTaskTypeEnum.values(),
                                TransferTaskTypeEnum::code, TransferTaskTypeEnum::text, kw),
                        Set.of("taskTypeText", "taskType"))
                .dateCol("effectiveDate", "t.effective_date", Set.of("effectiveDate"))
                .longDictCol("newDepartmentName", "t.new_department_id",
                        "NULLIF(BTRIM(nd.name), '')", deptLabels::get,
                        kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("newDepartmentName"))
                .longDictCol("oldDepartmentName", "t.old_department_id",
                        "NULLIF(BTRIM(od.name), '')", deptLabels::get,
                        kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of("oldDepartmentName"))
                .longDictCol("newPositionName", "t.new_position_id",
                        "NULLIF(BTRIM(np.name), '')", posLabels::get,
                        kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of("newPositionName"))
                .longDictCol("oldPositionName", "t.old_position_id",
                        "NULLIF(BTRIM(op.name), '')", posLabels::get,
                        kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of("oldPositionName"))
                .longDictCol("newJobLevelName", "t.new_job_level_id",
                        "NULLIF(BTRIM(njl.name), '')", levelLabels::get,
                        kw -> TableFilterLabelSupport.matchMapKeys(levelLabels, kw),
                        Set.of("newJobLevelName"))
                .longDictCol("oldJobLevelName", "t.old_job_level_id",
                        "NULLIF(BTRIM(ojl.name), '')", levelLabels::get,
                        kw -> TableFilterLabelSupport.matchMapKeys(levelLabels, kw),
                        Set.of("oldJobLevelName"))
                .textCol("newLeaderName", "nld.emp_name", Set.of("newLeaderName"))
                .build();
    }

    private TableFilterRegistry leaveRegistry() {
        Map<String, String> deptLabels = dicts.deptLabels();
        Map<String, String> posLabels = dicts.posLabels();
        Map<String, String> levelLabels = dicts.jobLevelLabels();
        return TableFilterRegistry.builder()
                .textCol(COL_EMP_NAME, EXPR_EMP_NAME, Set.of(COL_EMP_NAME))
                .dateCol("leaveDate", "s.leave_date", Set.of("leaveDate"))
                .column(PersonnelFilterDictSupport.leaveTypeCol(
                        "leaveTypeText", "s.leave_type", Set.of("leaveTypeText", "leaveType")))
                .column(PersonnelFilterDictSupport.leaveReasonCol(
                        "leaveReasonText", "s.leave_reason", Set.of("leaveReasonText")))
                .textCol("remark", "s.remark", Set.of("remark"))
                .longDictCol(COL_DEPT, "e.department_id", SORT_DEPT,
                        deptLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(deptLabels, kw),
                        Set.of(COL_DEPT))
                .longDictCol(COL_POS, "e.position_id", SORT_POS,
                        posLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(posLabels, kw),
                        Set.of(COL_POS))
                .longDictCol(COL_LEVEL, "e.job_level_id", SORT_LEVEL,
                        levelLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(levelLabels, kw),
                        Set.of(COL_LEVEL))
                .textCol(COL_LEADER, "ld.emp_name", Set.of(COL_LEADER))
                .build();
    }
}
