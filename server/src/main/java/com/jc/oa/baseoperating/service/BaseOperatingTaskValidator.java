package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.PricingDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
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
 * 基地经营任务业务校验器 (红线 I-24):
 * 收敛执行计价明细挂载校验、在职员工、日报日期/数量及独立月度量结/解锁前置校验；
 * 访问鉴权委托 {@link BaseOperatingTaskAccessValidator}。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingTaskValidator {

    private final BaseOperatingTaskAccessValidator accessValidator;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final BaseOperatingEmpRefMapper empRefMapper;
    private final BaseOperatingTaskRefMapper taskRefMapper;

    public ProjectRow requireProjectByCode(String projectCode) {
        ProjectRow row = taskRefMapper.findProjectByCode(OaTexts.trim(projectCode));
        return BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND.require(row);
    }

    public ProjectRow requireProjectById(long projectId) {
        return BaseOperatingErrorCode.TASK_PROJECT_NOT_FOUND.require(taskRefMapper.findProjectById(projectId));
    }

    public OperatingTaskRow requireOperatingTask(long taskId) {
        return BaseOperatingErrorCode.TASK_NOT_FOUND.require(taskRefMapper.findOperatingTask(taskId));
    }

    public BaseRow requireOperatingBase(Long baseId) {
        if (baseId == null) {
            throw BaseOperatingErrorCode.BASE_ID_REQUIRED.of();
        }
        BaseRow base = baseRefMapper.allBases().stream()
                .filter(b -> b.id() == baseId)
                .findFirst()
                .orElse(null);
        if (base == null || !base.operatingEnabled() || base.status() != 1) {
            throw BaseOperatingErrorCode.BASE_NOT_ENABLED.of();
        }
        return base;
    }

    /** 校验创建基地经营任务权限及执行计价明细挂载约束 */
    public PricingDetailRow validateCreateTask(ProjectRow project, long baseId, Long pricingDetailId) {
        requireOperatingBase(baseId);
        if (pricingDetailId == null) {
            throw BaseOperatingErrorCode.TASK_PRICING_DETAIL_REQUIRED.of();
        }
        PricingDetailRow detail = taskRefMapper.findExecutionDetail(pricingDetailId, baseId);
        if (detail == null || detail.projectId() != project.id() || detail.disabled()) {
            throw BaseOperatingErrorCode.TASK_PRICING_DETAIL_NOT_FOUND.of();
        }
        accessValidator.assertCanCreateTask(project, baseId, detail);
        return detail;
    }

    /** 校验在职员工可用性 (负责人/成员) */
    public EmpRow requireOnDutyEmployee(long empId, boolean forLeader) {
        EmpRow emp = empRefMapper.allEmployees().stream()
                .filter(e -> e.employeeId() == empId)
                .findFirst()
                .orElse(null);
        if (emp == null
                || emp.workStatus() < BaseOperatingConstants.EMPLOYEE_ON_DUTY_MIN
                || emp.workStatus() > BaseOperatingConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw (forLeader ? BaseOperatingErrorCode.TASK_LEADER_UNAVAILABLE
                    : BaseOperatingErrorCode.TASK_EMP_UNAVAILABLE).of();
        }
        return emp;
    }

    public YearMonth parseYmOrCurrent(String raw) {
        String text = OaTexts.blankToNull(OaTexts.trim(raw));
        if (text == null) {
            return YearMonth.from(OaTime.today());
        }
        try {
            return YearMonth.parse(text);
        } catch (DateTimeParseException e) {
            throw BaseOperatingErrorCode.TASK_YM_INVALID.of();
        }
    }

    public YearMonth parseSettleYm(String raw) {
        YearMonth ym = parseYmOrCurrent(raw);
        if (ym.isAfter(YearMonth.from(OaTime.today()))) {
            throw BaseOperatingErrorCode.TASK_YM_FUTURE.of();
        }
        return ym;
    }

    public LocalDate parseDailyDate(String raw) {
        LocalDate date = OaTime.parseDate(OaTexts.trim(raw));
        if (date == null) {
            throw BaseOperatingErrorCode.TASK_DAILY_DATE_INVALID.of();
        }
        return date;
    }

    public LocalDate parseDailyDateOrToday(String raw) {
        String text = OaTexts.blankToNull(OaTexts.trim(raw));
        LocalDate date = text == null ? OaTime.today() : OaTime.parseDate(text);
        if (date == null || date.isAfter(OaTime.today())) {
            throw BaseOperatingErrorCode.TASK_DAILY_DATE_INVALID.of();
        }
        return date;
    }

    public void checkDailyQty(BigDecimal qty) {
        if (qty == null || qty.signum() < 0
                || qty.compareTo(BigDecimal.valueOf(BaseOperatingConstants.DAILY_QTY_MAX)) > 0) {
            throw BaseOperatingErrorCode.TASK_DAILY_QTY_INVALID.of(BaseOperatingConstants.DAILY_QTY_MAX);
        }
    }

    public void checkCloseStatus(Integer status) {
        if (status == null
                || (status != BaseOperatingConstants.TASK_STATUS_DONE
                && status != BaseOperatingConstants.TASK_STATUS_TERMINATED)) {
            throw BaseOperatingErrorCode.TASK_CLOSE_STATUS_INVALID.of();
        }
    }

    public void checkMemberAction(int action) {
        if (action != 1 && action != 2) {
            throw BaseOperatingErrorCode.TASK_MEMBER_ACTION_INVALID.of();
        }
    }

    public void checkNotAlreadySettled(BaseOpTaskSettleEntity existingActive) {
        if (existingActive != null) {
            throw BaseOperatingErrorCode.TASK_MONTH_ALREADY_SETTLED.of();
        }
    }

    public void checkSettleNotEmpty(List<?> members, List<?> dailies) {
        if (members.isEmpty() && dailies.isEmpty()) {
            throw BaseOperatingErrorCode.TASK_SETTLE_EMPTY.of();
        }
    }

    public BaseOpTaskSettleEntity requireActiveSettle(BaseOpTaskSettleEntity active) {
        return BaseOperatingErrorCode.TASK_SETTLE_NOT_ACTIVE.require(active);
    }
}
