package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceLogView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceLogsView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceLeaveMapping;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 余额流水读服务 (V146): 按年度/员工/假种筛选, id 倒序; 分页不做
 * (变动笔数演示量级全量行)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceLeaveBalanceLogQueryService {

    private final AttendanceLeaveBalanceLogMapper logMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceQueryService queryService;
    private final OrgDataScopeService dataScope;

    /** 假种词面 (表字典优先, 枚举兜底; 缺折空串) */
    private String leaveTypeTextOf(Integer code, Map<Integer, String> typeTexts) {
        String text = typeTexts.get(code);
        return text != null ? text
                : (code == null ? OaConstants.EMPTY : AttendanceLeaveTypeEnum.textOf(code));
    }

    public AttendanceLeaveBalanceLogsView logs(String year, String employeeId,
            Integer leaveType) {
        Long yearV = OrgIdUtils.parseOrNull(year);
        Long empV = OrgIdUtils.parseOrNull(employeeId);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new AttendanceLeaveBalanceLogsView(List.of());
        }
        List<AttendanceLeaveBalanceLogEntity> rows = logMapper.selectList(
                Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                        .eq(yearV != null, AttendanceLeaveBalanceLogEntity::getStatYear,
                                yearV == null ? null : yearV.intValue())
                        .eq(empV != null, AttendanceLeaveBalanceLogEntity::getEmployeeId, empV)
                        .in(visible != null, AttendanceLeaveBalanceLogEntity::getEmployeeId,
                                visible)
                        .eq(leaveType != null, AttendanceLeaveBalanceLogEntity::getLeaveType,
                                leaveType)
                        .orderByDesc(AttendanceLeaveBalanceLogEntity::getId));
        Map<Long, String> names = queryService.allEmployeeRows().stream().collect(
                Collectors.toMap(AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
        Map<Integer, String> typeTexts = leaveTypeMapper.selectList(
                        Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()).stream()
                .collect(Collectors.toMap(AttendanceLeaveTypeEntity::getCode,
                        AttendanceLeaveTypeEntity::getName, (a, b) -> a));
        List<AttendanceLeaveBalanceLogView> views = rows.stream()
                .map(l -> AttendanceLeaveMapping.balanceLogView(l,
                        names.getOrDefault(l.getEmployeeId(), OaConstants.EMPTY),
                        typeTexts.getOrDefault(l.getLeaveType(),
                                leaveTypeTextOf(l.getLeaveType(), typeTexts))))
                .toList();
        return new AttendanceLeaveBalanceLogsView(views);
    }
}
