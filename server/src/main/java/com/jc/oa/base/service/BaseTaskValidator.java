package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import org.apache.commons.collections4.CollectionUtils;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.BaseErrorCode;
import com.jc.oa.base.enums.BaseTaskStatusEnum;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskMemberEntity;
import com.jc.oa.base.entity.BaseTaskSettleEntity;
import com.jc.oa.base.mapper.BaseEmployeeRefMapper;
import com.jc.oa.base.mapper.BaseProjectRefMapper;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskMapper;
import com.jc.oa.base.mapper.BaseTaskMemberMapper;
import com.jc.oa.base.mapper.BaseTaskOperatingSettleRefMapper;
import com.jc.oa.base.mapper.BaseTaskSettleMapper;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地任务族校验器 (红线 I24): 建任务/成员/日报/月结的多行规则全在此,
 * 写 service 只留「取行 + 委托校验 + 业务动作」。
 */
@Component
@RequiredArgsConstructor
public class BaseTaskValidator {

    private final BaseTaskMapper taskMapper;
    private final BaseTaskMemberMapper memberMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskSettleMapper settleMapper;
    private final BaseTaskOperatingSettleRefMapper opSettleRefMapper;
    private final BaseProjectRefMapper projectRefMapper;
    private final BaseEmployeeRefMapper employeeRefMapper;

    /** 任务行存在性 (取行单行式由 service 做, 本器只收「行是否可用」规则) */
    public void checkRunning(BaseTaskEntity task) {
        if (task.getStatus() == null || task.getStatus() != 1) {
            throw BaseErrorCode.TASK_NOT_RUNNING.of();
        }
    }

    /** 老基地管理专属动作护栏: 基地经营任务走新菜单量结与维护 */
    public void checkLegacyTaskOnly(BaseTaskEntity task) {
        if (BaseConstants.TASK_TYPE_OPERATING.equals(task.getTaskType())) {
            throw BaseErrorCode.OPERATING_TASK_USE_NEW_ENTRY.of();
        }
    }

    /** 校验锁定后的基地经营任务存在且类型为 OPERATING */
    public void checkOperatingType(BaseTaskEntity task) {
        if (task == null || !BaseConstants.TASK_TYPE_OPERATING.equals(task.getTaskType())) {
            throw BaseErrorCode.TASK_NOT_FOUND.of();
        }
    }

    /** 校验经营任务新增成员未处于在册状态 */
    public void checkOperatingMemberNotIn(long taskId, long empId) {
        if (memberIn(taskId, empId)) {
            throw BaseErrorCode.EMP_ALREADY_IN.of();
        }
    }

    /** 校验经营任务代录/修正日报的成员窗口、数量、日期与未量结月 */
    public void checkOperatingProxyDaily(BaseTaskEntity task, BaseTaskMemberEntity member,
            BaseTaskDailyEntity old, LocalDate reportDate, BigDecimal qty) {
        checkDailyValues(task, reportDate, qty);
        boolean eligibleMember = member != null && (member.getQuitDate() == null
                || (!member.getJoinDate().isAfter(reportDate) && !member.getQuitDate().isBefore(reportDate)));
        if (!eligibleMember && old == null) {
            throw BaseErrorCode.EMP_NOT_MEMBER.of();
        }
    }

    // ---------- 筛选/读侧参数 (BaseTaskQueryService 共用) ----------

    /** 任务视图值域 (byProject/byBase/mine; null = 默认 byProject) */
    public String checkTabFilter(String tab) {
        String tabValue = OaTexts.blankToNull(OaTexts.trim(tab));
        if (tabValue != null && !tabValue.equals(BaseConstants.TAB_BY_PROJECT)
                && !tabValue.equals(BaseConstants.TAB_BY_BASE)
                && !tabValue.equals(BaseConstants.TAB_MINE)) {
            throw BaseErrorCode.FILTER_BAD.of();
        }
        return tabValue;
    }

    /** 状态筛选值域 (读侧三态) */
    public void checkStatusFilter(Integer status) {
        if (status != null && BaseTaskStatusEnum.ofCode(status) == null) {
            throw BaseErrorCode.FILTER_BAD.of();
        }
    }

    /** 关单状态值域 (写侧: 只收 2 已完成 / 3 已终止, 显式拒 1) */
    public void checkCloseStatus(Integer status) {
        if (BaseTaskStatusEnum.ofCode(status) == null
                || status == BaseTaskStatusEnum.RUNNING.code()) {
            throw BaseErrorCode.FILTER_BAD.of();
        }
    }

    /** 月份解析 (读侧 ym 可空 = 本月; settle 用同源) */
    public YearMonth parseYm(String raw) {
        String text = OaTexts.blankToNull(OaTexts.trim(raw));
        if (text == null) {
            return YearMonth.from(OaTime.today());
        }
        try {
            return YearMonth.parse(text);
        } catch (DateTimeParseException e) {
            throw BaseErrorCode.YM_BAD.of();
        }
    }

    /** 建任务: 项目存在 + 计价组合 ⊆ 项目 self 行
     *  (组合唯一靠 uk_base_task_combo + DupKeyGuard, 同项目×基地×组合才拦, 不同组合并存;
     *  V238 定案 20: 保底量不随建任务, est_qty 仅参考不设业务闸) */
    public void checkCreate(long projectId, long baseId, String dataType, String unit,
            String stage) {
        if (projectRefMapper.findProject(projectId) == null) {
            throw BaseErrorCode.PROJECT_NOT_FOUND.of();
        }
        checkComboInSelf(projectId, dataType, unit, stage);
    }

    /** 保底量后设值域 (0 = 无保底全量计件, 负数/超上限拒) */
    public void checkFloorQty(BigDecimal floorQty) {
        if (floorQty.signum() < 0
                || floorQty.compareTo(BigDecimal.valueOf(BaseConstants.FLOOR_QTY_MAX)) > 0) {
            throw BaseErrorCode.FLOOR_QTY_BAD.of(BaseConstants.FLOOR_QTY_MAX);
        }
    }

    /** 保底量后设窗口闸 (V238 定案 20②): 任务进行中 + 当月未点结 (与日报同款月锁判据;
     *  已点结历史月不回溯、当月点结后与日报同锁) */
    public void checkFloorEditable(BaseTaskEntity task) {
        checkRunning(task);
        if (monthSettled(task.getId(), YearMonth.from(OaTime.today()).toString())) {
            throw BaseErrorCode.FLOOR_SETTLED.of();
        }
    }

    /** 计价组合 ⊆ 项目 self 行 (COALESCE 逐键相等; V233 一任务一组合) */
    public void checkComboInSelf(long projectId, String dataType, String unit, String stage) {
        List<BaseProjectRefMapper.ComboRow> rows = projectRefMapper.selfCombos(projectId);
        if (CollectionUtils.isEmpty(rows)) {
            throw BaseErrorCode.COMBO_NOT_IN_PROJECT.of();
        }
        String key = comboKey(dataType, unit, stage);
        boolean hit = rows.stream().anyMatch(row ->
                comboKey(row.dataType(), row.unit(), row.stage()).equals(key));
        if (!hit) {
            throw BaseErrorCode.COMBO_NOT_IN_PROJECT.of();
        }
    }

    /** 负责人有效性: 未删 + 在职口径 (work_status ∈ 1/2/3) */
    public void checkLeader(long empId) {
        var row = employeeRefMapper.activeEmployees().stream()
                .filter(e -> e.employeeId() == empId)
                .findFirst()
                .orElseThrow(BaseErrorCode.LEADER_UNAVAILABLE::of);
        if (row.workStatus() < BaseConstants.EMPLOYEE_ON_DUTY_MIN
                || row.workStatus() > BaseConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw BaseErrorCode.LEADER_UNAVAILABLE.of();
        }
    }

    /** 成员绑定: 员工可用 + 未在册 (同任务一行) */
    public void checkMemberJoin(long taskId, long empId) {
        var row = employeeRefMapper.activeEmployees().stream()
                .filter(e -> e.employeeId() == empId)
                .findFirst()
                .orElseThrow(BaseErrorCode.EMP_UNAVAILABLE::of);
        if (row.workStatus() < BaseConstants.EMPLOYEE_ON_DUTY_MIN
                || row.workStatus() > BaseConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw BaseErrorCode.EMP_UNAVAILABLE.of();
        }
        if (memberIn(taskId, empId)) {
            throw BaseErrorCode.EMP_ALREADY_IN.of();
        }
    }

    /** 日报: 在册 (负责人代改同样要求目标人在册) + 量值域 + 日期 + 未结月 (按任务类型分流月锁) */
    public void checkDaily(BaseTaskEntity task, long empId, LocalDate reportDate, BigDecimal qty) {
        if (!memberIn(task.getId(), empId)) {
            throw BaseErrorCode.EMP_NOT_MEMBER.of();
        }
        checkDailyValues(task, reportDate, qty);
    }

    private void checkDailyValues(BaseTaskEntity task, LocalDate reportDate, BigDecimal qty) {
        if (qty == null) {
            throw BaseErrorCode.DAILY_EMPTY.of();
        }
        if (qty.signum() < 0
                || qty.compareTo(BigDecimal.valueOf(BaseConstants.DAILY_QTY_MAX)) > 0) {
            throw BaseErrorCode.DAILY_QTY_BAD.of(BaseConstants.DAILY_QTY_MAX);
        }
        if (reportDate.isAfter(OaTime.today())) {
            throw BaseErrorCode.DAILY_DATE_FUTURE.of();
        }
        if (monthSettled(task, YearMonth.from(reportDate).toString())) {
            throw BaseErrorCode.MONTH_SETTLED.of();
        }
    }

    /** 日报目标人解析 (req 指定优先, 回落会话人; 无员工档案 = 不在成员轨 EMP_NOT_MEMBER) */
    public Long resolveDailyTarget(Long reqEmpId, Long selfEmpId) {
        Long empId = reqEmpId == null ? selfEmpId : reqEmpId;
        if (empId == null) {
            throw BaseErrorCode.EMP_NOT_MEMBER.of();
        }
        return empId;
    }

    /** 同任务同日已有日报行 (同天覆盖 = 删旧插新的判据, service 用) */
    public BaseTaskDailyEntity findDaily(long taskId, long empId, LocalDate reportDate) {
        return dailyMapper.selectOne(Wrappers.<BaseTaskDailyEntity>lambdaQuery()
                .eq(BaseTaskDailyEntity::getTaskId, taskId)
                .eq(BaseTaskDailyEntity::getEmpId, empId)
                .eq(BaseTaskDailyEntity::getReportDate, reportDate));
    }

    /** 月结: ym 格式 + 不晚于本月 */
    public String checkSettleYm(String raw) {
        YearMonth month = parseYm(raw);
        if (month.isAfter(YearMonth.from(OaTime.today()))) {
            throw BaseErrorCode.YM_FUTURE.of();
        }
        return month.toString();
    }

    /** 月结窗口: 已有更晚月份结算 = 早期月跨月锁定 */
    public void checkSettleNotLocked(long taskId, String ym) {
        if (settleMapper.selectCount(Wrappers.<BaseTaskSettleEntity>lambdaQuery()
                .eq(BaseTaskSettleEntity::getTaskId, taskId)
                .gt(BaseTaskSettleEntity::getYm, ym)) > 0) {
            throw BaseErrorCode.SETTLE_LOCKED_BY_LATER.of();
        }
    }

    /** 月结数据闸: 当月无在册成员 = 无可结数据 */
    public void checkSettleHasMembers(List<?> members) {
        if (CollectionUtils.isEmpty(members)) {
            throw BaseErrorCode.SETTLE_EMPTY.of();
        }
    }

    /** 该任务该月是否已点结 (按任务类型分流: OPERATING 看 ACTIVE 版本, LEGACY 看 base_task_settle) */
    public boolean monthSettled(BaseTaskEntity task, String ym) {
        if (task != null && BaseConstants.TASK_TYPE_OPERATING.equals(task.getTaskType())) {
            return opSettleRefMapper.hasActiveSettle(task.getId(), ym);
        }
        return monthSettled(task.getId(), ym);
    }

    /** 该老任务该月是否已点结 (日报禁改闸单源) */
    public boolean monthSettled(long taskId, String ym) {
        return settleMapper.selectCount(Wrappers.<BaseTaskSettleEntity>lambdaQuery()
                .eq(BaseTaskSettleEntity::getTaskId, taskId)
                .eq(BaseTaskSettleEntity::getYm, ym)) > 0;
    }

    /** 在册判据单源 (join_date ≤ d ≤ quit_date/∞; d = 今天即「当前在册」) */
    public boolean memberIn(long taskId, long empId) {
        return memberMapper.selectCount(Wrappers.<BaseTaskMemberEntity>lambdaQuery()
                .eq(BaseTaskMemberEntity::getTaskId, taskId)
                .eq(BaseTaskMemberEntity::getEmpId, empId)
                .isNull(BaseTaskMemberEntity::getQuitDate)) > 0;
    }

    /** 组合匹配键 (COALESCE 同款: null → 空串; 任务组合 ⊆ 项目 self 行匹配单源) */
    private static String comboKey(String dataType, String unit, String stage) {
        return OaTexts.text(dataType) + '|' + OaTexts.text(unit) + '|' + OaTexts.text(stage);
    }
}
