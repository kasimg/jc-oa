package com.jc.oa.base.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.base.entity.BaseTaskDailyEntity;
import com.jc.oa.base.entity.BaseTaskEntity;
import com.jc.oa.base.entity.BaseTaskSettleRowEntity;
import com.jc.oa.base.factory.BaseTaskFactory;
import com.jc.oa.base.mapper.BaseEmployeeRefMapper;
import com.jc.oa.base.mapper.BaseTaskDailyMapper;
import com.jc.oa.base.mapper.BaseTaskRefMapper;
import com.jc.oa.base.notify.BaseNotifyTemplateSource;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 任务量点结通知 (V238 定案 20④): 点结/重结成功 → 当月在册成员站内信 (当月合计/超量
 * + 异议找负责人文案在模板正文; 重结 = 覆盖重算后重发)。收件人 = 成员员工桥绑定账号
 * (未绑桥静默跳过, 照工资条/考勤确认口径); 无收件人静默不发 (通知不挡点结事务)。
 */
@Component
@RequiredArgsConstructor
public class BaseSettleNotifier {

    private final NotifyWriteService notifyWriteService;
    private final BaseEmployeeRefMapper employeeRefMapper;
    private final BaseTaskDailyMapper dailyMapper;
    private final BaseTaskRefMapper taskRefMapper;

    /** 点结成功通知 (settle 事务内直调, 通知写随主事务) */
    public void settleNotified(BaseTaskEntity task, YearMonth month,
            List<BaseTaskSettleRowEntity> rows) {
        Set<Long> memberIds = rows.stream().map(BaseTaskSettleRowEntity::getEmpId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<Long> receivers = receiversOf(memberIds);
        if (receivers.isEmpty()) {
            return;
        }
        notifyWriteService.send(BaseNotifyTemplateSource.SETTLE,
                new BaseNotifyTemplateSource.SettleVars(task.getId(), titleOf(task.getId()),
                        month.toString(), textOf(totalQtyOf(task.getId(), month)),
                        textOf(overQtyOf(rows))),
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, receivers));
    }

    /** 成员员工桥 → 绑定账号集 (未绑桥跳过; 照 PayrollSlipWriteService.deliver 口径) */
    private List<Long> receiversOf(Set<Long> memberIds) {
        return employeeRefMapper.activeEmployees().stream()
                .filter(r -> memberIds.contains(r.employeeId()) && r.sysUserId() != null)
                .map(BaseEmployeeRefMapper.EmployeeRow::sysUserId)
                .distinct()
                .toList();
    }

    /** 任务展示标题 (自填优先, 回落「项目名×基地名」, 与列表行同口径) */
    private String titleOf(long taskId) {
        BaseTaskRefMapper.TaskListRow row = taskRefMapper.searchById(taskId);
        return row == null ? null : BaseTaskFactory.taskTitle(row.title(),
                row.projectName(), row.baseName());
    }

    /** 当月合计 = Σ 当月日报量 (成员集内, 同 foldRows 喂入口径) */
    private BigDecimal totalQtyOf(long taskId, YearMonth month) {
        List<BaseTaskDailyEntity> dailies = dailyMapper.selectList(
                Wrappers.<BaseTaskDailyEntity>lambdaQuery()
                        .eq(BaseTaskDailyEntity::getTaskId, taskId)
                        .ge(BaseTaskDailyEntity::getReportDate, month.atDay(1))
                        .le(BaseTaskDailyEntity::getReportDate, month.atEndOfMonth()));
        return dailies.stream().map(d -> OaTexts.nvl(d.getQty()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal overQtyOf(List<BaseTaskSettleRowEntity> rows) {
        return rows.stream().map(r -> OaTexts.nvl(r.getOverQty()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** 量文本 (去尾零: 1280.00 → 1280) */
    private String textOf(BigDecimal qty) {
        return qty.stripTrailingZeros().toPlainString();
    }
}
