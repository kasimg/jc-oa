package com.jc.oa.hros.attendance.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.msg.service.NotifyWriteService;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link AttendanceMonthlyNotifyWriteService} 短窗幂等与过期键清理单测 (工单 08)。
 */
class AttendanceMonthlyNotifyWriteServiceTest {

    @Test
    @DisplayName("300 秒短窗内重复发送返回 0; 超过 300 秒后旧键被自动清理且可再次发送")
    void prunesExpiredKeysWhilePreservingWindow() {
        AttendanceMonthlyMapper monthlyMapper = mock(AttendanceMonthlyMapper.class);
        AttendanceQueryService queryService = mock(AttendanceQueryService.class);
        AttendanceMonthLockValidator monthLock = mock(AttendanceMonthLockValidator.class);
        NotifyWriteService notifyWriteService = mock(NotifyWriteService.class);

        AttendanceMonthlyEntity row = new AttendanceMonthlyEntity();
        row.setEmployeeId(10L);
        row.setConfirmStatus(0);
        when(monthlyMapper.selectList(any())).thenReturn(List.of(row));
        when(queryService.allEmployeeRows()).thenReturn(
                List.of(new AttendanceEmployeeRefMapper.EmployeeRow(10L, "张三", null, 1, 100L, null, null)));
        when(notifyWriteService.send(any(), any(), anyMap())).thenReturn(1);

        AtomicLong nowMs = new AtomicLong(1_000_000L);
        AttendanceMonthlyNotifyWriteService service = new AttendanceMonthlyNotifyWriteService(
                monthlyMapper, queryService, monthLock, notifyWriteService);
        service.useClock(nowMs::get);

        // 首次触发: 2026-01
        assertThat(service.sendConfirm(2026, 1, null, null)).isEqualTo(1);
        assertThat(service.deliveredKeyCount()).isEqualTo(1);

        // 299 秒内再次触发: 短窗幂等返回 0
        nowMs.addAndGet((AttendanceArchiveConstants.NOTIFY_IDEMPOTENT_SECONDS - 1) * 1000L);
        assertThat(service.sendConfirm(2026, 1, null, null)).isEqualTo(0);
        assertThat(service.deliveredKeyCount()).isEqualTo(1);

        // 再过 2 秒 (总计 301 秒): 2026-01 键已过期; 触发 2026-02 时应顺手清理 2026-01 键
        nowMs.addAndGet(2_000L);
        assertThat(service.sendConfirm(2026, 2, null, null)).isEqualTo(1);
        assertThat(service.deliveredKeyCount()).isEqualTo(1);

        // 2026-01 已过期, 可重新发送
        assertThat(service.sendConfirm(2026, 1, null, null)).isEqualTo(1);
        assertThat(service.deliveredKeyCount()).isEqualTo(2);

        verify(notifyWriteService, times(3)).send(any(), any(), anyMap());
    }
}
