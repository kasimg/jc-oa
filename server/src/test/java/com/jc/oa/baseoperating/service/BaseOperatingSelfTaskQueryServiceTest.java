package com.jc.oa.baseoperating.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.baseoperating.entity.BaseOpTaskSettleDailyEntity;
import com.jc.oa.baseoperating.entity.BaseOpTaskSettleEntity;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleDailyMapper;
import com.jc.oa.baseoperating.mapper.BaseOpTaskSettleMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingSelfTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingSelfTaskRefMapper.SelfDailyEditLogKeyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyLogRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingSelfTaskMapping.SelfTaskRowView;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 员工自助本人基地经营任务读服务测试 (ADR-0017)：
 * 隔离本人日报、修改次数与量结快照；区分可填报任务与只读历史；强制本人 empId 查留痕。
 */
@Tag("data-safety")
class BaseOperatingSelfTaskQueryServiceTest {

    private final BaseOperatingTaskValidator validator = mock(BaseOperatingTaskValidator.class);
    private final BaseOperatingTaskAccessValidator access = mock(BaseOperatingTaskAccessValidator.class);
    private final BaseOperatingTaskRefMapper refMapper = mock(BaseOperatingTaskRefMapper.class);
    private final BaseOperatingSelfTaskRefMapper selfRefMapper = mock(BaseOperatingSelfTaskRefMapper.class);
    private final BaseOpTaskSettleMapper settleMapper = mock(BaseOpTaskSettleMapper.class);
    private final BaseOpTaskSettleDailyMapper settleDailyMapper = mock(BaseOpTaskSettleDailyMapper.class);
    private final BaseOperatingSelfTaskQueryService service = new BaseOperatingSelfTaskQueryService(
            validator, access, refMapper, selfRefMapper, settleMapper, settleDailyMapper);

    @Test
    void returnsEmptyWhenUserHasNoBoundEmployee() {
        when(access.currentEmpIdOrNull()).thenReturn(null);
        assertThat(service.selfTasks("2026-12")).isEmpty();
        assertThat(service.selfDailyLogs(1L, "2026-12-01")).isEmpty();
        verify(selfRefMapper, never()).myOperatingTasks(any(Long.class));
    }

    @Test
    void isolatesOwnDailiesAndSettleSnapshotsAndDistinguishesReadonlyHistory() {
        stubOwnTaskScenario();
        List<SelfTaskRowView> rows = service.selfTasks("2026-12");
        assertThat(rows).hasSize(2);

        SelfTaskRowView first = rows.get(0);
        assertThat(first.taskId()).isEqualTo(10L);
        assertThat(first.canReport()).isTrue();
        assertThat(first.monthSettled()).isTrue();
        assertThat(first.activeVersionNo()).isEqualTo(2);
        assertThat(first.monthMyTotalQty()).isEqualByComparingTo("40");
        assertThat(first.monthSettledMyTotalQty()).isEqualByComparingTo("15");
        assertThat(first.myDailies()).hasSize(2);
        assertThat(first.myDailies().get(0).editCount()).isEqualTo(2L);
        assertThat(first.settles().get(0).myTotalQty()).isEqualByComparingTo("15");

        SelfTaskRowView second = rows.get(1);
        assertThat(second.activeInTask()).isFalse();
        assertThat(second.canReport()).isFalse();
        assertThat(second.calcPerf()).isFalse();
        assertThat(second.calcPerfText()).isEqualTo("不计绩效");
    }

    @Test
    void selfDailyLogsRejectsNonMemberTaskAndReadsOnlyOwnEmpId() {
        when(access.currentEmpIdOrNull()).thenReturn(11L);
        when(refMapper.findOperatingTask(10L)).thenReturn(taskRow(10L, "标注任务", true));
        when(selfRefMapper.myTaskMemberships(11L)).thenReturn(List.of(
                new TaskMemberRow(1L, 10L, 11L, "我", LocalDate.of(2026, 12, 1), null)));
        when(validator.parseDailyDate("2026-12-02")).thenReturn(LocalDate.of(2026, 12, 2));
        when(refMapper.taskDailyLogs(10L, 11L, LocalDate.of(2026, 12, 2))).thenReturn(List.of(
                new TaskDailyLogRow(1L, 10L, 11L, "我", LocalDate.of(2026, 12, 2),
                        new BigDecimal("10"), new BigDecimal("15"), false, "组长甲",
                        LocalDateTime.of(2026, 12, 3, 10, 0))));

        assertThat(service.selfDailyLogs(999L, "2026-12-02")).isEmpty();
        var logs = service.selfDailyLogs(10L, "2026-12-02");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).operatorName()).isEqualTo("组长甲");
        verify(refMapper).taskDailyLogs(10L, 11L, LocalDate.of(2026, 12, 2));
    }

    private void stubOwnTaskScenario() {
        when(access.currentEmpIdOrNull()).thenReturn(11L);
        when(validator.parseYmOrCurrent("2026-12")).thenReturn(YearMonth.of(2026, 12));
        when(selfRefMapper.myOperatingTasks(11L)).thenReturn(List.of(
                taskRow(10L, "标注任务", true), taskRow(11L, "质检任务", false)));
        when(selfRefMapper.myTaskMemberships(11L)).thenReturn(List.of(
                new TaskMemberRow(1L, 10L, 11L, "我", LocalDate.of(2026, 12, 1), null),
                new TaskMemberRow(2L, 11L, 11L, "我", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 10))));
        when(selfRefMapper.myTaskDailies(11L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(
                        new TaskDailyRow(1L, 10L, 11L, "我", LocalDate.of(2026, 12, 2), new BigDecimal("15")),
                        new TaskDailyRow(2L, 10L, 11L, "我", LocalDate.of(2026, 12, 3), new BigDecimal("25"))));
        when(selfRefMapper.myTaskDailyEditLogKeys(11L, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)))
                .thenReturn(List.of(
                        new SelfDailyEditLogKeyRow(10L, LocalDate.of(2026, 12, 2)),
                        new SelfDailyEditLogKeyRow(10L, LocalDate.of(2026, 12, 2))));
        when(settleMapper.selectList(any())).thenReturn(List.of(activeSettle()));
        when(settleDailyMapper.selectList(any())).thenReturn(List.of(mySnapshot()));
    }

    private static OperatingTaskRow taskRow(long id, String title, boolean calcPerf) {
        return new OperatingTaskRow(id, 1L, "P001", "项目甲", 2L, "基地A", 100L, title, 1,
                "文本", "条", "标注", new BigDecimal("500"), calcPerf, 20L, "组长甲", "",
                LocalDateTime.of(2026, 12, 1, 8, 0));
    }

    private static BaseOpTaskSettleEntity activeSettle() {
        BaseOpTaskSettleEntity settle = new BaseOpTaskSettleEntity();
        settle.setId(501L);
        settle.setTaskId(10L);
        settle.setYm("2026-12");
        settle.setVersionNo(2);
        settle.setStatus("ACTIVE");
        settle.setTotalQty(new BigDecimal("9999"));
        settle.setSettledName("组长甲");
        settle.setSettledAt(LocalDateTime.of(2026, 12, 28, 18, 0));
        return settle;
    }

    private static BaseOpTaskSettleDailyEntity mySnapshot() {
        BaseOpTaskSettleDailyEntity snap = new BaseOpTaskSettleDailyEntity();
        snap.setSettleId(501L);
        snap.setEmpId(11L);
        snap.setReportDate(LocalDate.of(2026, 12, 2));
        snap.setQty(new BigDecimal("15"));
        return snap;
    }
}
