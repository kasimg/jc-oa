package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.PersonnelDepartureStatsReadResult.DepartureStatsView;
import com.jc.oa.hros.personnel.dto.PersonnelProbationStatsReadResult.ProbationStatsView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelFlowMapping;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事流程计数读服务 (P2 从流程读服务拆出): 转正四计数卡 + 离职五计数卡。
 * 日期维度分别取应转正日 (probationDue 单源) 与待确认离职单 leave_date;
 * 「今日」与「30 日内」互斥计数, 缺日期行只计入总数。
 * 两组卡是转正/离职列表的页头卡, 与列表同账号数据范围 (governance §12.2): 员工 id 白名单
 * 取自同一 {@link OrgDataScopeService}, 员工行按 id、离职单按 employeeId 收窄, 空集短路全 0。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelFlowStatsQueryService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final OrgDataScopeService dataScope;

    /**
     * 转正管理四计数卡 (形态照目标站 p18: 全部待转正/超期未转正/今日待转正/30日内待转正)。
     */
    public ProbationStatsView probationStats() {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new ProbationStatsView(0, 0, 0, 0);
        }
        List<PersonnelEmployeeEntity> rows = employeeMapper.selectList(
                employeesOf(WorkStatusEnum.PROBATION.code(), visible));
        long overdue = 0;
        long dueToday = 0;
        long within30 = 0;
        LocalDate today = OaTime.today();
        for (PersonnelEmployeeEntity e : rows) {
            LocalDate due = PersonnelFlowMapping.probationDue(e);
            if (due == null) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(today, due);
            if (days < 0) {
                overdue++;
            } else if (days == 0) {
                dueToday++;
            } else if (days <= PersonnelConstants.FLOW_WINDOW_DAYS) {
                within30++;
            }
        }
        return new ProbationStatsView(rows.size(), overdue, dueToday, within30);
    }

    /**
     * 离职管理五计数卡 (形态照目标站 p20: 全部待离职/超期未离职/今日待离职/30日内待离职/已离职)。
     */
    public DepartureStatsView departureStats() {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new DepartureStatsView(0, 0, 0, 0, 0);
        }
        long pending = employeeMapper.selectCount(employeesOf(WorkStatusEnum.PRE_LEAVE.code(), visible));
        long left = employeeMapper.selectCount(employeesOf(WorkStatusEnum.LEFT.code(), visible));
        List<PersonnelLeaveEntity> slips = leaveMapper.selectList(
                Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .eq(PersonnelLeaveEntity::getConfirmStatus, PersonnelConstants.LEAVE_PENDING)
                        .in(visible != null, PersonnelLeaveEntity::getEmployeeId, visible));
        long overdue = 0;
        long dueToday = 0;
        long within30 = 0;
        LocalDate today = OaTime.today();
        for (PersonnelLeaveEntity slip : slips) {
            if (slip.getLeaveDate() == null) {
                continue;
            }
            long days = ChronoUnit.DAYS.between(today, slip.getLeaveDate());
            if (days < 0) {
                overdue++;
            } else if (days == 0) {
                dueToday++;
            } else if (days <= PersonnelConstants.FLOW_WINDOW_DAYS) {
                within30++;
            }
        }
        return new DepartureStatsView(pending, overdue, dueToday, within30, left);
    }

    /** 按在职状态取员工的条件 + 组织数据域闸 (与花名册/流程列表同一谓词: id ∈ 白名单, null = 不受限) */
    private static LambdaQueryWrapper<PersonnelEmployeeEntity> employeesOf(int workStatus,
            Set<Long> visible) {
        return Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                .eq(PersonnelEmployeeEntity::getWorkStatus, workStatus)
                .in(visible != null, PersonnelEmployeeEntity::getId, visible);
    }
}
