package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.attendance.AttendanceAutoGrantConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceProps;
import com.jc.oa.hros.attendance.dto.AttendanceAutoGrantResultView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveAssignView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveSchemaView;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import com.jc.oa.hros.attendance.enums.AttendanceLeaveTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveBalanceLogMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveSchemaMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceLeaveMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.service.support.AttendanceLeaveScopeSupport;
import com.jc.oa.hros.attendance.util.AttendanceSchemaTierParser;
import com.jc.oa.hros.personnel.service.PersonnelAgeQueryService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 年假自动配给执行侧 (配额补给刀①, 方案表 auto_grant+seniority_tiers 的预留消费者):
 * 每年 1/1 定时 + api 启动补跑当年 + 管理端手动触发 (POST /api/attendance/leave-schema/auto-grant)。
 * 配给口径 (任务计划拍板, 年度 N):
 * ① 年资档「工龄年数」= 新工龄 (人事口径: 手改优先, 否则工作经历最早 start_date / first_work_date,
 *    无来源回退司龄) 至 (N-1)-12-31 累计天数 ÷ 360 整年, 查方案年资档命中最高档;
 * ② 首配特例: 上年 (N-1) 报到 → 7/1(含)前 5 天 / 之后 3 天; 当年 (N) 报到 → 当年不配 (仍按 hire_date);
 * ③ 病假超档 (入职年限≥1 年才判, 政策字面): 上年度月报病假折天 ÷30 > 档上限
 *    (入职年限[1,10)→2 / [10,20)→3 / [20+]→4 个月) → 当年 0 天 (年中不动态收回);
 * ④ 幂等: (员工, 年假, N) 已有**任何来源**流水即跳过 —— 人工调整后自动任务永不覆盖;
 * ⑤ 在职闸: work_status 1~3 且确认离职日不早于 N-01-01;
 * ⑥ 适用范围闸 (V372): 年假方案 assign 三维 (部门含子树/直接启用角色/ sys_user.id) 已配维度 AND,
 *    三维全空 = 全员; 命中不过的员工计入 skipped 跳过配给 (手工调整不受限)。
 * 社保权益单 ≥10 年的历史工龄不自动 (走 HR 人工配给入口, 共识拍板)。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AttendanceLeaveAutoGrantRunner implements JobHandler<JobHandler.NoParams> {

    private final AttendanceLeaveSchemaMapper schemaMapper;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceLeaveBalanceLogMapper logMapper;
    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceLeaveBalanceAdjustWriteService adjustService;
    private final AttendanceProps props;
    private final PersonnelAgeQueryService ageQueryService;
    private final AttendanceLeaveScopeSupport scopeSupport;

    @Override
    public String key() {
        return JobConstants.KEY_LEAVE_AUTO_GRANT;
    }

    @Override
    public Class<NoParams> paramsType() {
        return NoParams.class;
    }

    /** 定时入口 (2026-11-14 定时任务刀: 原 @Scheduled 摘除, cron 值随迁移 SQL 落表) */
    @Override
    public void execute(NoParams params) {
        AttendanceAutoGrantResultView result = grantYear(OaTime.today().getYear());
        log.info(AttendanceAutoGrantConstants.LOG_ANNUAL_AUTO_GRANT_DONE,
                result.year(), result.granted(), result.skipped());
    }

    /**
     * 启动补跑: api 就绪即幂等补配当年 (定时只在 1/1 跑 —— 方案年中落库或新环境起库会一路空到次年,
     * 2026-11-05 余额为空刀)。方案未启用/未配置 = 预期态记 info 跳过; 其余失败记 warn 不炸启动,
     * 下次重启自愈 (grantYear 幂等位见类注释④, 已配过的员工天然跳过)。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void startupCatchUp() {
        int year = OaTime.today().getYear();
        try {
            AttendanceAutoGrantResultView result = grantYear(year);
            log.info(AttendanceAutoGrantConstants.LOG_STARTUP_AUTO_GRANT_DONE,
                    result.year(), result.granted(), result.skipped());
        } catch (BizException e) {
            log.info(AttendanceAutoGrantConstants.LOG_STARTUP_AUTO_GRANT_SKIP, year, e.getMessage());
        } catch (Exception e) {
            log.warn(AttendanceAutoGrantConstants.LOG_STARTUP_AUTO_GRANT_FAIL, year, e.getMessage());
        }
    }

    /** 手动入口 (管理端): 指定年度重跑/补跑, 幂等只补缺; 整年一笔事务 */
    @Transactional
    public AttendanceAutoGrantResultView grantYear(Integer yearRaw) {
        int year = requireYear(yearRaw);
        AttendanceLeaveSchemaEntity schema = schemaMapper.selectOne(
                Wrappers.<AttendanceLeaveSchemaEntity>lambdaQuery()
                        .eq(AttendanceLeaveSchemaEntity::getLeaveType, AttendanceLeaveTypeEnum.ANNUAL.code())
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (schema == null || !Boolean.TRUE.equals(schema.getAutoGrant())
                || !Boolean.TRUE.equals(schema.getEnabled())) {
            throw AttendanceErrorCode.SCHEMA_AUTO_GRANT_OFF.of();
        }
        List<AttendanceLeaveSchemaView.SeniorityTier> tiers =
                AttendanceSchemaTierParser.parse(schema.getSeniorityTiers());
        AttendanceLeaveAssignView scope = AttendanceLeaveMapping.assign(schema.getAssign());
        AttendanceLeaveScopeSupport.ScopeIndex scopeIndex = scopeSupport.index(scope);
        LocalDate refDate = LocalDate.of(year - 1, 12, 31);
        Map<Long, Integer> tierYears = ageQueryService.serviceTierYearsAsOf(refDate).stream()
                .collect(Collectors.toMap(PersonnelAgeQueryService.ServiceYearRow::employeeId,
                        PersonnelAgeQueryService.ServiceYearRow::years, (a, b) -> a));
        int granted = 0;
        int skipped = 0;
        for (AttendanceEmployeeRefMapper.EmployeeRow row : employeeSource.activeEmployees()) {
            if (!inService(row, year) || !scopeSupport.matches(scope, row, scopeIndex)
                    || hasAnyAnnualLog(row.employeeId(), year)) {
                skipped++;
                continue;
            }
            BigDecimal days = entitlementOf(row, year, tiers, tierYears);
            if (days == null || days.signum() <= 0) {
                skipped++;
                continue;
            }
            adjustService.autoGrantAnnual(row.employeeId(), year, days);
            granted++;
        }
        return new AttendanceAutoGrantResultView(year, granted, skipped);
    }

    /** 配给天数 (null = 不配: 无入职日/当年及以后入职/无年资档) */
    private BigDecimal entitlementOf(AttendanceEmployeeRefMapper.EmployeeRow row, int year,
            List<AttendanceLeaveSchemaView.SeniorityTier> tiers, Map<Long, Integer> tierYears) {
        LocalDate hire = row.hireDate();
        if (hire == null || !hire.isBefore(LocalDate.of(year, 1, 1))) {
            return null;
        }
        if (!hire.isBefore(LocalDate.of(year - 1, 1, 1))) {
            LocalDate split = LocalDate.of(year - 1, props.annualFirstSplitMonth(),
                    props.annualFirstSplitDay());
            return hire.isAfter(split) ? props.annualFirstDaysLate()
                    : props.annualFirstDaysEarly();
        }
        int years = tierYears.getOrDefault(row.employeeId(), 0);
        BigDecimal tier = tierDays(tiers, years);
        if (tier == null) {
            return null;
        }
        int hireYears = Period.between(hire, LocalDate.of(year - 1, 12, 31)).getYears();
        if (sickMonthsOf(row.employeeId(), year - 1).compareTo(sickBarMonths(hireYears)) > 0) {
            return BigDecimal.ZERO;
        }
        return tier;
    }

    /** 年资档命中 (minYears 升序取 ≤工龄年数的最高档; 无命中 = 工龄不足最低档) */
    private static BigDecimal tierDays(List<AttendanceLeaveSchemaView.SeniorityTier> tiers,
            int years) {
        BigDecimal hit = null;
        for (AttendanceLeaveSchemaView.SeniorityTier tier : tiers) {
            if (years >= tier.minYears()) {
                hit = tier.days();
            }
        }
        return hit;
    }

    /** 上年度病假月数 (月报折天 ÷ props.sickDaysPerMonth, 拍板口径: 折天直加) */
    private BigDecimal sickMonthsOf(Long employeeId, int statYear) {
        return monthlyMapper.sickLeaveDaysSumOf(employeeId, statYear)
                .divide(props.sickDaysPerMonth(), 2, RoundingMode.HALF_UP);
    }

    /** 病假超档上限 (入职年限 [1,10)→2 / [10,20)→3 / [20+]→4 个月, 界值经 props 可调) */
    private BigDecimal sickBarMonths(int years) {
        if (years < props.annualSickBarYears1()) {
            return props.annualSickBarMonths1();
        }
        return years < props.annualSickBarYears2()
                ? props.annualSickBarMonths2() : props.annualSickBarMonths3();
    }

    /** 在职闸: 状态机 1~3 在册 + 确认离职日不早于配给年元旦 */
    private static boolean inService(AttendanceEmployeeRefMapper.EmployeeRow row, int year) {
        boolean onDuty = row.workStatus() >= AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                && row.workStatus() <= AttendanceConstants.EMPLOYEE_ON_DUTY_MAX;
        LocalDate left = row.leaveDate();
        return onDuty && (left == null || !left.isBefore(LocalDate.of(year, 1, 1)));
    }

    /** 幂等位: (员工, 年假, 年度) 已有任何来源流水 (发放/扣减/调整/清零/转入/回滚) = 跳过 */
    private boolean hasAnyAnnualLog(Long employeeId, int statYear) {
        return logMapper.selectCount(Wrappers.<AttendanceLeaveBalanceLogEntity>lambdaQuery()
                .eq(AttendanceLeaveBalanceLogEntity::getEmployeeId, employeeId)
                .eq(AttendanceLeaveBalanceLogEntity::getLeaveType, AttendanceLeaveTypeEnum.ANNUAL.code())
                .eq(AttendanceLeaveBalanceLogEntity::getStatYear, statYear)) > 0;
    }

    /** 年度闸 (ATT-1089; DTO 注解挡一层, 手动 service 调用再闸) */
    private static int requireYear(Integer yearRaw) {
        if (yearRaw == null || yearRaw < AttendanceConstants.YEAR_MIN
                || yearRaw > AttendanceConstants.YEAR_MAX) {
            throw AttendanceErrorCode.AUTO_GRANT_YEAR_INVALID.of(yearRaw,
                    AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
        }
        return yearRaw;
    }
}
