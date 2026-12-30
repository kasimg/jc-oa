package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalancesView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveTypeMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceLeaveMapping;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 假期余额读服务: 授予落 balance 表 + 已用/剩余流水派生 (V146); 行集 = 在职全员名册骨架
 * (仅年假/调休铺零) ∪ 额度行 ∪ 有流水组合; 其余额度种只按账本/流水出行, 未分配不铺零。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceLeaveBalanceQueryService {

    private final AttendanceLeaveBalanceMapper balanceMapper;
    private final AttendanceLeaveBalanceLogMapper logMapper;
    private final AttendanceLeaveTypeMapper leaveTypeMapper;
    private final AttendanceQueryService queryService;
    private final OrgDataScopeService dataScope;

    /** 余额全量行 (兼容无表头筛选参数旧调用)。 */
    public AttendanceLeaveBalancesView balances(String year, String employeeId,
            String employeeIds, String departmentId) {
        return new AttendanceLeaveBalancesView(scopedBalanceRows(
                year, employeeId, employeeIds, departmentId, dataScope.visibleEmployeeIdsOrNull()));
    }

    /** 按组织数据范围与顶栏参数拼装假期余额行集 (供表头筛选/分面读服务共用)。 */
    List<AttendanceLeaveBalanceView> scopedBalanceRows(String year, String employeeId,
            String employeeIds, String departmentId, Set<Long> visible) {
        Long yearV = yearOrNull(year);
        Set<Long> empFilter = empFilterOf(employeeId, employeeIds);
        List<Long> deptScope = departmentScope(departmentId);
        if (visible != null) {
            deptScope = deptScope == null ? new ArrayList<>(visible)
                    : deptScope.stream().filter(visible::contains).toList();
        }
        if (deptScope != null && (deptScope.isEmpty() || empOutside(deptScope, empFilter))) {
            return List.of();
        }
        Map<String, AttendanceLeaveBalanceEntity> merged = assembleRows(yearV, empFilter, deptScope);
        Map<Long, String> names = employeeNames();
        Map<Integer, String> typeTexts = leaveTypeTexts();
        return merged.values().stream()
                .sorted(Comparator.comparing(AttendanceLeaveBalanceEntity::getStatYear).reversed()
                        .thenComparing(AttendanceLeaveBalanceEntity::getEmployeeId)
                        .thenComparing(AttendanceLeaveBalanceEntity::getLeaveType))
                .map(row -> toView(row, names, typeTexts)).toList();
    }

    /** 行集组装: 年假/调休名册骨架铺零 → 账本行覆盖 → 流水组合补历史年; 离职不留行。 */
    private Map<String, AttendanceLeaveBalanceEntity> assembleRows(
            Long yearV, Set<Long> empFilter, List<Long> deptScope) {
        Set<Long> rosterIds = onDutyRosterIds(deptScope, empFilter);
        Integer skeletonYear = yearV == null ? Integer.valueOf(OaTime.today().getYear()) : yearV.intValue();
        Map<String, AttendanceLeaveBalanceEntity> merged = new LinkedHashMap<>();
        for (Long id : rosterIds) {
            for (Integer type : skeletonTypeCodes()) {
                merged.putIfAbsent(keyOf(id, type, skeletonYear), placeholder(id, type, skeletonYear));
            }
        }
        balanceMapper.selectList(Wrappers.<AttendanceLeaveBalanceEntity>lambdaQuery()
                        .eq(yearV != null, AttendanceLeaveBalanceEntity::getStatYear,
                                yearV == null ? null : yearV.intValue())
                        .in(!empFilter.isEmpty(), AttendanceLeaveBalanceEntity::getEmployeeId, empFilter)
                        .in(deptScope != null, AttendanceLeaveBalanceEntity::getEmployeeId,
                                deptScope))
                .forEach(b -> {
                    if (rosterIds.contains(b.getEmployeeId())) {
                        merged.put(keyOf(b.getEmployeeId(), b.getLeaveType(), b.getStatYear()), b);
                    }
                });
        logCombinations(yearV, empFilter, deptScope).forEach((k, v) -> {
            if (rosterIds.contains(v.getEmployeeId())) {
                merged.putIfAbsent(k, v);
            }
        });
        return merged;
    }

    /** 单行保存回显 (写端点 save 返回; 数字与 GET 逐字一致) */
    public AttendanceLeaveBalanceView echoView(Long balanceId) {
        AttendanceLeaveBalanceEntity row = balanceMapper.selectById(balanceId);
        return row == null ? null : toView(row, employeeNames(), leaveTypeTexts());
    }

    /**
     * 单行视图: granted (new 优先兜旧列) + used (Σ扣减) + remaining (granted + Σ全部流水):
     * 调休假另出 remainingMinutes = Σ minutes, 其余假种 null。
     */
    private AttendanceLeaveBalanceView toView(AttendanceLeaveBalanceEntity row,
            Map<Long, String> names, Map<Integer, String> typeTexts) {
        List<AttendanceLeaveBalanceLogEntity> logs =
                logsAfterClear(row.getEmployeeId(), row.getLeaveType(), row.getStatYear());
        BigDecimal granted = grantedOf(row);
        BigDecimal used = logs.stream()
                .filter(l -> Integer.valueOf(AttendanceConstants.BALANCE_DEDUCT).equals(l.getChangeType()))
                .map(AttendanceLeaveBalanceLogEntity::getDays).map(BigDecimal::abs)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal delta = logs.stream()
                .map(AttendanceLeaveBalanceLogEntity::getDays)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal remaining = granted.add(delta);
        Integer remainingMinutes = Integer.valueOf(AttendanceLeaveTypeEnum.COMPENSATORY.code())
                .equals(row.getLeaveType()) ? sumMinutes(logs) : null;
        // 授予列按实际总授予展示 (含方案/手工发放流水): 授予 = 剩余 + 已用, 与流水口径一致
        return AttendanceMapping.leaveBalanceViewNew(row,
                names.getOrDefault(row.getEmployeeId(), OaConstants.EMPTY),
                remaining.add(used), used, remaining,
                AttendanceLeaveMapping.leaveTypeTextOf(row.getLeaveType(), typeTexts),
                remainingMinutes);
    }

    /** 流水分钟求和 (V201 调休 min 账本; 空列折 0) */
    public static int sumMinutes(List<AttendanceLeaveBalanceLogEntity> logs) {
        return logs.stream().mapToInt(l -> l.getMinutes() == null ? 0 : l.getMinutes()).sum();
    }

    /**
     * 计入余额的流水 (V146 清零口径单源): 最近一笔「清零」(手动 4 / 封账 7, V201) 之后的流水 —— 清零 =
     * 账本翻篇, 历史流水留档审计但不再计入余额 (AdjustWriteService 与读面共用本单源)。
     */
    public List<AttendanceLeaveBalanceLogEntity> logsAfterClear(Long employeeId,
            Integer leaveType, Integer statYear) {
        AttendanceLeaveBalanceLogEntity lastClear = logMapper.selectOne(
                Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceLogEntity::getEmployeeId, employeeId)
                        .eq(AttendanceLeaveBalanceLogEntity::getLeaveType, leaveType)
                        .eq(AttendanceLeaveBalanceLogEntity::getStatYear, statYear)
                        .in(AttendanceLeaveBalanceLogEntity::getChangeType,
                                AttendanceConstants.BALANCE_CLEAR,
                                AttendanceArchiveConstants.BALANCE_SEAL_CLEAR)
                        .orderByDesc(AttendanceLeaveBalanceLogEntity::getId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return logMapper.selectList(Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                .eq(AttendanceLeaveBalanceLogEntity::getEmployeeId, employeeId)
                .eq(AttendanceLeaveBalanceLogEntity::getLeaveType, leaveType)
                .eq(AttendanceLeaveBalanceLogEntity::getStatYear, statYear)
                .gt(lastClear != null, AttendanceLeaveBalanceLogEntity::getId,
                        lastClear == null ? 0 : lastClear.getId())
                .orderByAsc(AttendanceLeaveBalanceLogEntity::getId));
    }

    private BigDecimal grantedOf(AttendanceLeaveBalanceEntity row) {
        if (row.getGrantedDaysNew() != null) {
            return row.getGrantedDaysNew();
        }
        return BigDecimal.valueOf(row.getGrantedDays() == null ? 0 : row.getGrantedDays());
    }

    /** 有流水但无额度行的组合 → 零授予占位行 (加班转入先于发放场景) */
    private Map<String, AttendanceLeaveBalanceEntity> logCombinations(Long year, Set<Long> empFilter,
            List<Long> deptScope) {
        List<AttendanceLeaveBalanceLogEntity> logs = logMapper.selectList(
                Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                        .eq(year != null, AttendanceLeaveBalanceLogEntity::getStatYear,
                                year == null ? null : year.intValue())
                        .in(!empFilter.isEmpty(), AttendanceLeaveBalanceLogEntity::getEmployeeId,
                                empFilter)
                        .in(deptScope != null, AttendanceLeaveBalanceLogEntity::getEmployeeId,
                                deptScope));
        Map<String, AttendanceLeaveBalanceEntity> out = new LinkedHashMap<>();
        for (AttendanceLeaveBalanceLogEntity log : logs) {
            String key = keyOf(log.getEmployeeId(), log.getLeaveType(), log.getStatYear());
            out.computeIfAbsent(key, k -> placeholder(log.getEmployeeId(), log.getLeaveType(),
                    log.getStatYear()));
        }
        return out;
    }

    private AttendanceLeaveBalanceEntity placeholder(Long employeeId, Integer leaveType,
            Integer statYear) {
        AttendanceLeaveBalanceEntity row = new AttendanceLeaveBalanceEntity();
        row.setEmployeeId(employeeId);
        row.setLeaveType(leaveType);
        row.setStatYear(statYear);
        row.setGrantedDays(0);
        row.setGrantedDaysNew(BigDecimal.ZERO);
        return row;
    }

    private String keyOf(Long employeeId, Integer leaveType, Integer statYear) {
        return employeeId + AttendanceConstants.BALANCE_KEY_SEP + leaveType
                + AttendanceConstants.BALANCE_KEY_SEP + statYear;
    }

    /** 授予额度 (AdjustService 流水对账用; new 优先兜旧列) */
    public BigDecimal grantedDaysOf(Long employeeId, Integer leaveType, Integer statYear) {
        AttendanceLeaveBalanceEntity row = balanceMapper.selectOne(
                Wrappers.<AttendanceLeaveBalanceEntity>lambdaQuery()
                        .eq(AttendanceLeaveBalanceEntity::getEmployeeId, employeeId)
                        .eq(AttendanceLeaveBalanceEntity::getLeaveType, leaveType)
                        .eq(AttendanceLeaveBalanceEntity::getStatYear, statYear)
                        .last(OaConstants.SQL_LIMIT_ONE));
        return row == null ? BigDecimal.ZERO : grantedOf(row);
    }

    /** 员工 id 解析 (调整入口闸; 查无/非法 null, 调用方折 EMPLOYEE_NOT_FOUND) */
    public Long parseEmployeeIdOrNull(String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        return id != null && queryService.allEmployeeRows().stream()
                .anyMatch(row -> row.employeeId() == id) ? id : null;
    }

    private Long yearOrNull(String year) {
        Long yearV = OrgIdUtils.parseOrNull(year);
        if (yearV != null && (yearV < AttendanceConstants.YEAR_MIN
                || yearV > AttendanceConstants.YEAR_MAX)) {
            return null;
        }
        return yearV;
    }

    /** 部门圈定员工 id 集 (null = 未传不筛选; 空 = 部门无在册人, 调用方短路) */
    private List<Long> departmentScope(String departmentId) {
        Long deptV = OrgIdUtils.parseOrNull(departmentId);
        return deptV == null ? null : queryService.allEmployeeRows().stream()
                .filter(row -> deptV.equals(row.departmentId()))
                .map(AttendanceEmployeeRefMapper.EmployeeRow::employeeId).toList();
    }

    /** 在职名册 id 集 (work_status 1~3; 已并入部门圈定/指定员工〔含多值〕筛选, 余额骨架的行维) */
    private Set<Long> onDutyRosterIds(List<Long> deptScope, Set<Long> empFilter) {
        return queryService.allEmployeeRows().stream()
                .filter(row -> row.workStatus() >= AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                        && row.workStatus() <= AttendanceConstants.EMPLOYEE_ON_DUTY_MAX)
                .map(AttendanceEmployeeRefMapper.EmployeeRow::employeeId)
                .filter(id -> deptScope == null || deptScope.contains(id))
                .filter(id -> empFilter.isEmpty() || empFilter.contains(id))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** 员工圈定集 (2026-11-07 多选刀): 单值 employeeId 并入逗号多值 employeeIds, 都空 = 空集不筛选 */
    private static Set<Long> empFilterOf(String employeeId, String employeeIds) {
        Set<Long> out = new LinkedHashSet<>(OrgIdUtils.parseIds(employeeIds));
        Long single = OrgIdUtils.parseOrNull(employeeId);
        if (single != null) {
            out.add(single);
        }
        return out;
    }

    /** 指定员工与圈定集完全脱节 = 短路空行 (多选刀; 任一命中即放行) */
    private static boolean empOutside(List<Long> deptScope, Set<Long> empFilter) {
        return !empFilter.isEmpty() && deptScope.stream().noneMatch(empFilter::contains);
    }

    /** 全员名册骨架假种码集: 仅年假/调休 (has_balance + enabled); 其余额度种不铺零骨架, 只凭账本/流水出行 */
    private List<Integer> skeletonTypeCodes() {
        return leaveTypeMapper.selectList(Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()
                        .eq(AttendanceLeaveTypeEntity::getHasBalance, true)
                        .eq(AttendanceLeaveTypeEntity::getEnabled, true)
                        .in(AttendanceLeaveTypeEntity::getCode,
                                List.of(AttendanceLeaveTypeEnum.ANNUAL.code(),
                                        AttendanceLeaveTypeEnum.COMPENSATORY.code())))
                .stream().map(AttendanceLeaveTypeEntity::getCode).sorted().toList();
    }

    private Map<Integer, String> leaveTypeTexts() {
        return leaveTypeMapper.selectList(Wrappers.<AttendanceLeaveTypeEntity>lambdaQuery()).stream()
                .collect(Collectors.toMap(AttendanceLeaveTypeEntity::getCode,
                        AttendanceLeaveTypeEntity::getName, (a, b) -> a));
    }

    /** 员工姓名映射 (原逐行全量拼人名 N+1, 收敛为单次读面一查) */
    private Map<Long, String> employeeNames() {
        return queryService.allEmployeeRows().stream().collect(
                Collectors.toMap(AttendanceEmployeeRefMapper.EmployeeRow::employeeId,
                        AttendanceEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }
}
