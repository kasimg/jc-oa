package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping;
import com.jc.oa.baseoperating.notify.BaseOperatingNotifyTemplateSource;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地经营任务量结站内信通知 (ADR-0017 / V475)：
 * 量结（含解锁后重结）生效时向当月在册或有日报产量的成员逐人发送站内信，
 * 仅携带该收件人本人产量 myQty，点击直达 /base-daily。
 * 未绑定系统账号的成员静默跳过，不阻塞量结主事务。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingTaskSettleNotifier {

    private final NotifyWriteService notifyWriteService;
    private final BaseOperatingEmpRefMapper empRefMapper;

    public void notifySettled(OperatingTaskRow task, String ymStr, int versionNo,
            List<TaskMemberRow> membersInMonth, List<TaskDailyRow> dailies) {
        Set<Long> targetEmpIds = new LinkedHashSet<>();
        for (TaskMemberRow m : membersInMonth) {
            targetEmpIds.add(m.empId());
        }
        Map<Long, BigDecimal> myQtyByEmp = new LinkedHashMap<>();
        for (TaskDailyRow d : dailies) {
            targetEmpIds.add(d.empId());
            myQtyByEmp.merge(d.empId(), OaTexts.nvl(d.qty()), BigDecimal::add);
        }
        if (targetEmpIds.isEmpty()) {
            return;
        }
        Map<Long, Long> userIdByEmpId = empRefMapper.allEmployees().stream()
                .filter(e -> e.sysUserId() != null && targetEmpIds.contains(e.employeeId()))
                .collect(Collectors.toMap(EmpRow::employeeId, EmpRow::sysUserId, (a, b) -> a));
        String taskTitle = BaseOperatingTaskMapping.taskTitleOf(task);
        String verText = String.valueOf(versionNo);
        for (Long empId : targetEmpIds) {
            Long userId = userIdByEmpId.get(empId);
            if (userId == null) {
                continue;
            }
            BigDecimal myQty = myQtyByEmp.getOrDefault(empId, BigDecimal.ZERO);
            notifyWriteService.send(
                    BaseOperatingNotifyTemplateSource.OP_SETTLE,
                    new BaseOperatingNotifyTemplateSource.OpSettleVars(
                            task.id(), taskTitle, ymStr, verText, formatQty(myQty)),
                    Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, List.of(userId)));
        }
    }

    private static String formatQty(BigDecimal qty) {
        return qty.stripTrailingZeros().toPlainString();
    }
}
