package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelLedgerTexts;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerChangeRow;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerEntryRow;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerFormalRow;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerLeaveRow;
import com.jc.oa.hros.personnel.entity.PersonnelEmpCareerEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFormalTaskEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.adminass.service.AdminAssetHolderQuery;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.TransferTaskTypeEnum;
import com.jc.oa.hros.personnel.mapping.PersonnelMapping;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentLeaderRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.EmployeeNameRow;
import com.jc.oa.hros.personnel.mapper.PersonnelUserRefMapper;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事异动台账行拼装 (entity → 具名行 view): 维名一次反查后 Java 拼列 (红线 D19)。
 * 「直属上级」由部门 leader_emp_id 派生 (零员工列); 「数据资产」经行政资产只读窗口
 * AdminAssetHolderQuery 在用计数 (2026-11-07 数据域清欠期② K 型收编, 只读联动不做写侧);
 * 「操作者」按单据 created_by 反查 sys_user 显示名。
 */
@Component
@RequiredArgsConstructor
public class PersonnelLedgerRowAssembler {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService employeeQueryService;
    private final PersonnelRefMapper refMapper;
    private final PersonnelUserRefMapper userRefMapper;
    private final AdminAssetHolderQuery assetHolderQuery;

    /** 入职记录行 (emp_career 入职段: 时点快照 + 操作者) */
    @Transactional(readOnly = true)
    public List<LedgerEntryRow> entryRows(List<PersonnelEmpCareerEntity> records) {
        Map<Long, String> employeeNames = employeeNamesByIds(records.stream()
                .map(PersonnelEmpCareerEntity::getEmployeeId).collect(Collectors.toSet()));
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, String> jobLevels = jobLevelNames();
        Map<Long, String> leaders = leaderNamesByDepartment();
        Map<Long, String> operators = operatorNames();
        return records.stream().map(c -> new LedgerEntryRow(c.getId(), c.getEmployeeId(),
                OaTexts.text(employeeNames.get(c.getEmployeeId())), dateText(c.getStartDt()),
                OaTexts.text(departments.get(c.getDepId())),
                OaTexts.text(positions.get(c.getPositionId())),
                OaTexts.text(jobLevels.get(c.getJobLevelId())),
                leaderName(leaders, c.getDepId()),
                OaTexts.text(operators.get(c.getCreatedBy())))).toList();
    }

    /** 转正记录行 (转正单已确认: 确认时快照 + 操作者) */
    @Transactional(readOnly = true)
    public List<LedgerFormalRow> formalRows(List<PersonnelEmpFormalTaskEntity> records) {
        Map<Long, String> employeeNames = employeeNamesByIds(records.stream()
                .map(PersonnelEmpFormalTaskEntity::getEmployeeId).collect(Collectors.toSet()));
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, String> jobLevels = jobLevelNames();
        Map<Long, String> leaders = leaderNamesByDepartment();
        Map<Long, String> operators = operatorNames();
        return records.stream().map(t -> new LedgerFormalRow(t.getId(), t.getEmployeeId(),
                OaTexts.text(employeeNames.get(t.getEmployeeId())), dateText(t.getFormalDate()),
                t.getProbationMonths(), OaTexts.text(departments.get(t.getDepartmentId())),
                OaTexts.text(positions.get(t.getPositionId())),
                OaTexts.text(jobLevels.get(t.getJobLevelId())),
                leaderName(leaders, t.getDepartmentId()),
                OaTexts.text(t.getNote()), OaTexts.text(operators.get(t.getCreatedBy())))).toList();
    }

    /** 调动记录行 (异动单已生效: old/new 成对快照 + 调动后上级) */
    @Transactional(readOnly = true)
    public List<LedgerChangeRow> changeRows(List<PersonnelTransferEntity> records) {
        Map<Long, String> employeeNames = employeeNamesByIds(records.stream()
                .map(PersonnelTransferEntity::getEmployeeId).collect(Collectors.toSet()));
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, String> jobLevels = jobLevelNames();
        Map<Long, String> leaders = leaderNamesByDepartment();
        return records.stream().map(t -> new LedgerChangeRow(t.getId(), t.getEmployeeId(),
                OaTexts.text(employeeNames.get(t.getEmployeeId())), t.getTaskType(),
                TransferTaskTypeEnum.textOf(t.getTaskType()), dateText(t.getEffectiveDate()),
                OaTexts.text(departments.get(t.getNewDepartmentId())),
                OaTexts.text(departments.get(t.getOldDepartmentId())),
                OaTexts.text(positions.get(t.getNewPositionId())),
                OaTexts.text(positions.get(t.getOldPositionId())),
                OaTexts.text(jobLevels.get(t.getNewJobLevelId())),
                OaTexts.text(jobLevels.get(t.getOldJobLevelId())),
                leaderName(leaders, t.getNewDepartmentId()))).toList();
    }

    /** 离职记录行 (离职单已确认: 离职时点维名 + 数据资产计数文案) */
    @Transactional(readOnly = true)
    public List<LedgerLeaveRow> leaveRows(List<PersonnelLeaveEntity> records) {
        Map<Long, String> employeeNames = employeeNamesByIds(records.stream()
                .map(PersonnelLeaveEntity::getEmployeeId).collect(Collectors.toSet()));
        Map<Long, PersonnelEmployeeEntity> employees = employeesByIds(records.stream()
                .map(PersonnelLeaveEntity::getEmployeeId).collect(Collectors.toSet()));
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, String> jobLevels = jobLevelNames();
        Map<Long, String> leaders = leaderNamesByDepartment();
        Map<Long, Long> assetCounts = assetCountsByHolder();
        return records.stream().map(s -> {
            PersonnelEmployeeEntity employee = employees.get(s.getEmployeeId());
            Long departmentId = employee == null ? null : employee.getDepartmentId();
            return new LedgerLeaveRow(s.getId(), s.getEmployeeId(),
                    OaTexts.text(employeeNames.get(s.getEmployeeId())), dateText(s.getLeaveDate()),
                    s.getLeaveType(), LeaveTypeEnum.textOf(s.getLeaveType()),
                    PersonnelMapping.leaveReasonText(s), OaTexts.text(s.getRemark()),
                    OaTexts.text(departments.get(departmentId)),
                    OaTexts.text(positions.get(employee == null ? null : employee.getPositionId())),
                    OaTexts.text(jobLevels.get(employee == null ? null : employee.getJobLevelId())),
                    leaderName(leaders, departmentId),
                    assetText(assetCounts, s.getEmployeeId()));
        }).toList();
    }

    // ==== 维名/派生映射 ====

    private Map<Long, String> employeeNamesByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employeeMapper.selectBatchIds(ids).stream().collect(Collectors.toMap(
                PersonnelEmployeeEntity::getId, e -> OaTexts.text(e.getEmpName()), (a, b) -> a));
    }

    private Map<Long, PersonnelEmployeeEntity> employeesByIds(Set<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employeeMapper.selectBatchIds(ids).stream().collect(Collectors.toMap(
                PersonnelEmployeeEntity::getId, e -> e, (a, b) -> a));
    }

    private Map<Long, String> jobLevelNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        refMapper.jobLevels().forEach(row -> out.put(row.id(), OaTexts.text(row.name())));
        return out;
    }

    /** 部门 id → 负责人员工名 (leader_emp_id 派生, 无负责人缺空) */
    private Map<Long, String> leaderNamesByDepartment() {
        Map<Long, Long> leaderIds = new LinkedHashMap<>();
        for (DepartmentLeaderRow row : refMapper.departmentLeaders()) {
            leaderIds.put(row.id(), row.leaderEmpId());
        }
        if (leaderIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> employeeNames = new LinkedHashMap<>();
        for (EmployeeNameRow row : refMapper.employees()) {
            employeeNames.put(row.id(), OaTexts.text(row.empName()));
        }
        Map<Long, String> out = new LinkedHashMap<>();
        leaderIds.forEach((deptId, leaderEmpId) -> out.put(deptId,
                OaTexts.text(employeeNames.get(leaderEmpId))));
        return out;
    }

    /** 单据 created_by → 显示名 (sys_user 反查, 照回收站 hrName 先例) */
    private Map<Long, String> operatorNames() {
        Map<Long, String> out = new LinkedHashMap<>();
        userRefMapper.activeUsers()
                .forEach(row -> out.put(row.userId(), OaTexts.text(row.nickname())));
        return out;
    }

    private Map<Long, Long> assetCountsByHolder() {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (AdminAssetHolderQuery.HolderCountRow row : assetHolderQuery.countsByHolder()) {
            out.put(row.employeeId(), row.cnt());
        }
        return out;
    }

    // ==== 单元格折算 ====

    /** 直属上级名: 部门 id → 负责人员工名 (无负责人折空, 前端显「—」) */
    private static String leaderName(Map<Long, String> leaders, Long departmentId) {
        return departmentId == null ? OaConstants.EMPTY : OaTexts.text(leaders.get(departmentId));
    }

    private static String assetText(Map<Long, Long> counts, Long employeeId) {
        long cnt = employeeId == null ? 0 : counts.getOrDefault(employeeId, 0L);
        return cnt > 0 ? String.format(PersonnelLedgerTexts.ASSET_COUNT_FMT, cnt)
                : PersonnelLedgerTexts.ASSET_NONE;
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : OaTime.DATE.format(date);
    }
}
