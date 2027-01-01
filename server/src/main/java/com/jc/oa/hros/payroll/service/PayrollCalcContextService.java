package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.attendance.service.AttendanceShouldDaysQuery;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollProps;
import com.jc.oa.hros.payroll.service.support.BasePayrollPerfFactsSupport;
import com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.DailySettleRow;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度算薪上下文单源 (刀5 V154 起; 组件化刀重整为「主流程只编排」的上下文载体):
 * 一批一次装载, 计算引擎 (service/engine/) 只读本 record, 不触库 —— 月计薪工时 / 考勤事实行 /
 * 组员入职日 / 应出勤天数 (考勤域日历窗口) / 项目计算配置 (R4 参数随项目走) /
 * 任务域量结事实 (D 刀 kind 9)。
 * 1c 刀 V250: 原 V152 考勤计薪规则表退役。
 * V283 老规则退役: 计算口径 / 月计薪天数档 / 不带薪请假天数三项随老规则引擎一并删除。
 * V284 扣款补项: 组员离职口径 (工作状态 + 已确认最后工作日) 与「实际在职应出勤」入上下文。
 * V287 日报扣款: 起算月与已确认日报结算行入上下文 (kind 16 引擎消费)。
 */
@Service
@RequiredArgsConstructor
public class PayrollCalcContextService {

    /** 员工入职日行 (具名 record 防 Map 出参, 红线①) */
    public record HireDateRow(long employeeId, LocalDate hireDate) {
    }

    /** 员工应出勤天数行 (考勤域日历窗口投影: 全月 + 在职区间 [入职日, 月末] + 实际在职区间
     *  [max(入职日,月初), min(最后工作日,月末)]; 无离职单/最后工作日在月末后时后两者相等) */
    public record ShouldDaysRow(long employeeId, int fullDays, int inServiceDays, int actualInServiceDays) {
    }

    /** 员工离职口径行 (V284: 工作状态 + 已确认离职单最早最后工作日; 无已确认单 leaveDate = null) */
    public record LeaveRow(long employeeId, Integer workStatus, LocalDate leaveDate) {
    }

    /** 项目计算配置行 (项目 id × 绑定; 具名 record 防 Map 出参, 红线①) */
    public record ItemConfigRow(long itemId, PayrollItemCalcConfig config) {
    }

    /**
     * 整批计算上下文 (V292 整组封账刀): attRows = 该月全部未删月报行; 计算前置「考勤组×月已封账」
     * 保证只算封账月, 引擎经 {@link #sealedAttOf} 直接取行 (archive_status 列停用, 不再按落档态过滤;
     * 查无 = null, 空月口径: 全勤清零/扣款 0/工龄照算)。
     * taskOverQtys = 任务域量结事实 (D 刀 kind 9; 本批模板挂了超量绩效才装载, 未挂恒空表)。
     */
    public record CalcContext(PayrollGroupEntity group, List<PayrollAttendanceRefMapper.AttCalcRow> attRows,
            List<HireDateRow> hireDates, List<ShouldDaysRow> shouldDays, List<ItemConfigRow> itemConfigs,
            List<PayrollTaskRefMapper.TaskOverQtyRow> taskOverQtys, BigDecimal monthHours, List<LeaveRow> leaves,
            YearMonth dailySettleStart, List<DailySettleRow> dailySettles, BasePayrollPerfFactsSupport basePerfFacts) {

        /** 兼容已有测试与贴片上下文的 10 参构造器 (basePerfFacts = null) */
        public CalcContext(PayrollGroupEntity g, List<PayrollAttendanceRefMapper.AttCalcRow> a,
                List<HireDateRow> h, List<ShouldDaysRow> s, List<ItemConfigRow> ic,
                List<PayrollTaskRefMapper.TaskOverQtyRow> t, BigDecimal m, List<LeaveRow> l,
                YearMonth d, List<DailySettleRow> ds) { this(g, a, h, s, ic, t, m, l, d, ds, null); }

        /** 本组 id 窄口 (1a 刀 V248: 引擎按组取覆写比例, 不出实体免触 R2/R3) */
        public long groupId() { return group.getId() == null ? 0L : group.getId(); }

        /** 员工月报事实行 (查无 = null) */
        public PayrollAttendanceRefMapper.AttCalcRow attOf(long employeeId) {
            for (PayrollAttendanceRefMapper.AttCalcRow row : attRows) {
                if (row.employeeId() == employeeId) {
                    return row;
                }
            }
            return null;
        }

        /** 员工封账月月报事实行 (V292: archive_status 停用, 不按落档态过滤; 查无 = null, 空月口径见类注) */
        public PayrollAttendanceRefMapper.AttCalcRow sealedAttOf(long employeeId) {
            return attOf(employeeId);
        }

        /** 员工入职日 (查无 = null, 工龄年限折 0 + 依据标「缺入职日期未计」) */
        public LocalDate hireDateOf(long employeeId) {
            for (HireDateRow row : hireDates) {
                if (row.employeeId() == employeeId) {
                    return row.hireDate();
                }
            }
            return null;
        }

        /**
         * 员工全月应出勤天数 (考勤域日历窗口出数, 薪酬不自算节假日; 查无/未挂考勤组折 0 ——
         * C 刀起日工资分母统一吃本口径, 月报 should_days 退为在职口径参考列)。
         */
        public int fullShouldDaysOf(long employeeId) {
            for (ShouldDaysRow row : shouldDays) {
                if (row.employeeId() == employeeId) {
                    return row.fullDays();
                }
            }
            return 0;
        }

        /** 员工在职区间应出勤天数 (入职日 ~ 月末; 整月在职 = 全月值; 未挂考勤组折 0) */
        public int inServiceShouldDaysOf(long employeeId) {
            for (ShouldDaysRow row : shouldDays) {
                if (row.employeeId() == employeeId) {
                    return row.inServiceDays();
                }
            }
            return 0;
        }

        /** 员工实际在职区间应出勤天数 (V284: [max(入职日,月初), min(最后工作日,月末)];
         *  无已确认离职单 / 最后工作日不早于月末 = 在职应出勤同值; 未挂考勤组折 0) */
        public int actualInServiceShouldDaysOf(long employeeId) {
            for (ShouldDaysRow row : shouldDays) {
                if (row.employeeId() == employeeId) {
                    return row.actualInServiceDays();
                }
            }
            return 0;
        }

        /** 员工已确认离职单最早最后工作日 (查无 = null) */
        public LocalDate leaveDateOf(long employeeId) {
            for (LeaveRow row : leaves) {
                if (row.employeeId() == employeeId) {
                    return row.leaveDate();
                }
            }
            return null;
        }

        /** 员工工作状态是否「待离职」(已发起未确认; 工作状态 = 3) */
        public boolean leavePendingOf(long employeeId) {
            for (LeaveRow row : leaves) {
                if (row.employeeId() == employeeId) {
                    return row.workStatus() != null
                            && row.workStatus() == PayrollConstants.EMPLOYEE_STATUS_PRE_LEAVE;
                }
            }
            return false;
        }

        /** 项目计算配置 (缺 = 全空配置, 引擎记缺绑定警告) */
        public PayrollItemCalcConfig configOf(long itemId) {
            for (ItemConfigRow row : itemConfigs) {
                if (row.itemId() == itemId) {
                    return row.config();
                }
            }
            return PayrollItemCalcConfig.EMPTY;
        }

        /** 员工已确认日报结算行 (查无 = null; 结算次数 = max(0, 系统 + 调整)) */
        public DailySettleRow dailySettleOf(long employeeId) {
            return dailySettles.stream().filter(row -> row.employeeId() == employeeId).findFirst().orElse(null);
        }

        /** 员工当月量结事实行 (人×任务×单位, 引擎按自身 config.projectId 过滤; 查无 = 空表 → 记 0 + 警告) */
        public List<PayrollTaskRefMapper.TaskOverQtyRow> taskOverQtyOf(long employeeId) {
            List<PayrollTaskRefMapper.TaskOverQtyRow> out = new ArrayList<>();
            for (PayrollTaskRefMapper.TaskOverQtyRow row : taskOverQtys) {
                if (row.empId() == employeeId) {
                    out.add(row);
                }
            }
            return out;
        }
    }

    /** 计算上下文装载 (calculate 批前一次; 考勤/入职日/离职口径/配置四段只在有对应列时才有消费方, 装载统一不做懒)。
     *  员工集 = 绑定考勤组成员 ∪ 批行员工 (生成后从考勤组摘出的人仍按批行取入职/离职/应出勤口径, 防折算静默记 0)。 */
    @Transactional(readOnly = true)
    public CalcContext loadContext(PayrollGroupEntity group, Map<Long, PayrollItemEntity> items,
            Collection<Long> batchEmployeeIds, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        Set<Long> memberIds = queryService.memberIdsOfAttGroup(group.getAttGroupId()).stream()
                .collect(Collectors.toSet());
        Set<Long> employeeIds = new LinkedHashSet<>(memberIds);
        employeeIds.addAll(batchEmployeeIds);
        List<HireDateRow> hireDates = hireDates(employeeIds);
        List<LeaveRow> leaves = leaves(employeeIds);
        Map<Long, LocalDate> leaveDates = leaves.stream()
                .filter(row -> row.leaveDate() != null)
                .collect(Collectors.toMap(LeaveRow::employeeId, LeaveRow::leaveDate, (a, b) -> a));
        LocalDate[] periodWindow = shouldDaysQuery.periodWindow(group.getAttGroupId(), year, month);
        return new CalcContext(group, attendanceRefMapper.calcRows(year, month), hireDates,
                shouldDays(employeeIds, hireDates, leaveDates, periodWindow[0], periodWindow[1]),
                itemConfigs(items.values()),
                taskOverQtyRows(items.values(), ym), monthHoursOf(group), leaves,
                dailySettleQuery.settleStartMonth(),
                dailySettleQuery.loadForItems(items.values(), group.getAttGroupId(), ym),
                basePerfSnapshotService.loadFactsForCurrentZone(year, month));
    }

    /** 月计薪工时 = 组自定义天数 × 日工时 8 (1c 刀 kind 12 消费; 企业设置日工时列随 V271 退役, 回落旧缺省 8) */
    private BigDecimal monthHoursOf(PayrollGroupEntity group) {
        BigDecimal days = group.getCustomDays() == null ? props.monthWorkDays() : group.getCustomDays();
        return days.multiply(BigDecimal.valueOf(8));
    }

    /** 任务域量结事实 (kind 9 挂模板才装载, 计划 §五 按需拉取; 未挂恒空表不查库) */
    private List<PayrollTaskRefMapper.TaskOverQtyRow> taskOverQtyRows(Collection<PayrollItemEntity> items,
            YearMonth ym) {
        boolean kind9 = items.stream()
                .anyMatch(i -> PayrollItemValueKindEnum.OVER_QTY.code() == PayrollCalcSupport.itemKindCode(i));
        return kind9 ? taskRefMapper.overQtyRows(ym.toString()) : List.of();
    }

    /** 组员入职日 (组员集 × 员工投影) */
    private List<HireDateRow> hireDates(Set<Long> memberIds) {
        return queryService.allEmployeeRows().stream()
                .filter(e -> memberIds.contains(e.employeeId()) && e.hireDate() != null)
                .map(e -> new HireDateRow(e.employeeId(), e.hireDate())).toList();
    }

    /** 组员离职口径 (工作状态 + 已确认离职单最早最后工作日; 人事域只读门面, D5 同源) */
    private List<LeaveRow> leaves(Set<Long> memberIds) {
        Map<Long, LocalDate> leaveDates = leaveDateQuery.confirmedLastWorkDays().stream()
                .collect(Collectors.toMap(PersonnelLeaveDateQuery.LastWorkDayRow::employeeId,
                        PersonnelLeaveDateQuery.LastWorkDayRow::leaveDate, (a, b) -> a));
        return queryService.allEmployeeRows().stream().filter(e -> memberIds.contains(e.employeeId()))
                .map(e -> new LeaveRow(e.employeeId(), e.workStatus(), leaveDates.get(e.employeeId()))).toList();
    }

    /**
     * 组员应出勤天数 (C 刀: 考勤域日历窗口 K 型出数, 薪酬不自算节假日): 全月应出勤 = 整月区间;
     * 在职应出勤 = 月中入职者 [入职日, 月末] 区间 (整月在职 = 全月值); 实际在职应出勤 (V284) =
     * [max(入职日,月初), min(最后工作日,月末)] (无离职单/最后工作日在月末后 = 在职值, 离职早于月初 = 0)。
     * 纯日历口径不吃月报 —— 月报 should_days 是已发生的在职日结行数, 降为参考列。未挂考勤组折 0 (引擎记警告)。
     */
    private List<ShouldDaysRow> shouldDays(Set<Long> memberIds, List<HireDateRow> hireDates,
            Map<Long, LocalDate> leaveDates, LocalDate monthStart, LocalDate monthEnd) {
        Map<Long, Integer> full = shouldDaysQuery.shouldDaysOfMonth(monthStart, monthEnd).stream()
                .collect(Collectors.toMap(AttendanceShouldDaysQuery.ShouldDaysRow::employeeId,
                        AttendanceShouldDaysQuery.ShouldDaysRow::shouldDays, (a, b) -> a));
        Map<Long, LocalDate> hires = hireDates.stream()
                .collect(Collectors.toMap(HireDateRow::employeeId, HireDateRow::hireDate, (a, b) -> a));
        List<ShouldDaysRow> rows = new ArrayList<>();
        for (Long employeeId : memberIds) {
            int fullDays = full.getOrDefault(employeeId, 0);
            LocalDate hireDate = hires.get(employeeId);
            boolean joinedMidMonth = hireDate != null && hireDate.isAfter(monthStart);
            int inServiceDays = joinedMidMonth
                    ? shouldDaysQuery.shouldDaysBetween(employeeId, hireDate, monthEnd) : fullDays;
            rows.add(new ShouldDaysRow(employeeId, fullDays, inServiceDays,
                    actualInServiceDays(employeeId, hireDate, leaveDates.get(employeeId), monthStart, monthEnd,
                            inServiceDays)));
        }
        return rows;
    }

    /** 实际在职应出勤 (D16: 已确认最后工作日不早于月末 = 在职值; 早于月初 = 区间空 → 0) */
    private int actualInServiceDays(long employeeId, LocalDate hireDate, LocalDate leaveDate,
            LocalDate monthStart, LocalDate monthEnd, int inServiceDays) {
        if (leaveDate == null || !leaveDate.isBefore(monthEnd)) {
            return inServiceDays;
        }
        LocalDate start = hireDate == null || hireDate.isBefore(monthStart) ? monthStart : hireDate;
        return shouldDaysQuery.shouldDaysBetween(employeeId, start, leaveDate);
    }

    /** 项目计算配置解析 (脏 JSON 严格口径炸, 同快照列; 空列折全空配置) */
    private List<ItemConfigRow> itemConfigs(Collection<PayrollItemEntity> items) {
        return items.stream().map(i -> new ItemConfigRow(i.getId(), PayrollItemCalcConfig.read(i.getCalcConfig()))).toList();
    }

    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollTaskRefMapper taskRefMapper;
    private final AttendanceShouldDaysQuery shouldDaysQuery;
    private final PayrollQueryService queryService;
    private final PersonnelLeaveDateQuery leaveDateQuery;
    private final PayrollDailySettleContextQuery dailySettleQuery;
    private final PayrollProps props;
    private final BasePayrollPerfSnapshotQueryService basePerfSnapshotService;
}
