package com.jc.oa.baseoperating.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.baseoperating.notify.BaseOperatingNotifyTemplateSource;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.service.NotifyWriteService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 基地经营任务量结站内信通知契约测试：
 * 逐人计算本人产量 myQty，仅通知有系统账号的当月在册或有产量成员，严禁携带他人产量或全员合计。
 */
class BaseOperatingTaskSettleNotifierTest {

    @Test
    void notifiesEachMemberWithOnlyOwnQuantityAndSkipsUnboundAccounts() {
        NotifyWriteService notifyWrite = mock(NotifyWriteService.class);
        BaseOperatingEmpRefMapper empRef = mock(BaseOperatingEmpRefMapper.class);
        when(empRef.allEmployees()).thenReturn(sampleEmployees());

        new BaseOperatingTaskSettleNotifier(notifyWrite, empRef)
                .notifySettled(task(88L, "标注任务A"), "2026-12", 2, sampleMembers(), sampleDailies());

        ArgumentCaptor<BaseOperatingNotifyTemplateSource.OpSettleVars> varsCaptor =
                ArgumentCaptor.forClass(BaseOperatingNotifyTemplateSource.OpSettleVars.class);
        ArgumentCaptor<Map<String, Object>> scopeCaptor = ArgumentCaptor.forClass(Map.class);
        verify(notifyWrite, times(2)).send(
                eq(BaseOperatingNotifyTemplateSource.OP_SETTLE), varsCaptor.capture(), scopeCaptor.capture());

        assertThat(scopeCaptor.getAllValues()).containsExactly(
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, List.of(1011L)),
                Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, List.of(1012L)));
        assertThat(varsCaptor.getAllValues().get(0).values())
                .containsEntry("myQty", "20").containsEntry("versionNo", "2")
                .containsEntry("taskId", "88").containsEntry("ym", "2026-12")
                .doesNotContainKey("totalQty");
        assertThat(varsCaptor.getAllValues().get(1).values())
                .containsEntry("myQty", "5").doesNotContainKey("totalQty");
    }

    @Test
    void notifiesExitedMemberWhoStillHasDailyOutputInMonth() {
        NotifyWriteService notifyWrite = mock(NotifyWriteService.class);
        BaseOperatingEmpRefMapper empRef = mock(BaseOperatingEmpRefMapper.class);
        List<TaskDailyRow> dailies = List.of(
                new TaskDailyRow(1L, 99L, 21L, "已退出成员", LocalDate.of(2026, 12, 5), new BigDecimal("3.25")));
        when(empRef.allEmployees()).thenReturn(List.of(
                new EmpRow(21L, "E21", "已退出成员", 9L, 1L, 2, LocalDate.of(2025, 1, 1), 2021L)));

        new BaseOperatingTaskSettleNotifier(notifyWrite, empRef)
                .notifySettled(task(99L, ""), "2026-12", 1, List.of(), dailies);

        verify(notifyWrite).send(
                eq(BaseOperatingNotifyTemplateSource.OP_SETTLE),
                eq(new BaseOperatingNotifyTemplateSource.OpSettleVars(99L, "示例项目×华东基地", "2026-12", "1", "3.25")),
                eq(Map.of(NotifyConstants.SCOPE_RECEIVER_IDS, List.of(2021L))));
    }

    private static OperatingTaskRow task(long id, String title) {
        return new OperatingTaskRow(id, 1L, "P001", "示例项目", 2L, "华东基地", 10L, title, 1,
                "文本", "条", "标注", BigDecimal.TEN, true, 101L, "组长", "",
                LocalDateTime.of(2026, 12, 1, 9, 0));
    }

    private static List<TaskMemberRow> sampleMembers() {
        return List.of(
                new TaskMemberRow(1L, 88L, 11L, "张三", LocalDate.of(2026, 12, 1), null),
                new TaskMemberRow(2L, 88L, 12L, "李四", LocalDate.of(2026, 12, 1), null),
                new TaskMemberRow(3L, 88L, 13L, "无账号王五", LocalDate.of(2026, 12, 1), null));
    }

    private static List<TaskDailyRow> sampleDailies() {
        return List.of(
                new TaskDailyRow(1L, 88L, 11L, "张三", LocalDate.of(2026, 12, 2), new BigDecimal("12.50")),
                new TaskDailyRow(2L, 88L, 11L, "张三", LocalDate.of(2026, 12, 3), new BigDecimal("7.50")),
                new TaskDailyRow(3L, 88L, 12L, "李四", LocalDate.of(2026, 12, 2), new BigDecimal("5.00")));
    }

    private static List<EmpRow> sampleEmployees() {
        return List.of(
                new EmpRow(11L, "E11", "张三", 1L, 1L, 2, LocalDate.of(2025, 1, 1), 1011L),
                new EmpRow(12L, "E12", "李四", 1L, 1L, 2, LocalDate.of(2025, 1, 1), 1012L),
                new EmpRow(13L, "E13", "无账号王五", 1L, 1L, 2, LocalDate.of(2025, 1, 1), null));
    }
}
