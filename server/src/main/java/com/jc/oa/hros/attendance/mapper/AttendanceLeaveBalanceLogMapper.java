package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceLogEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_leave_balance_log mapper —— 单表 wrapper (红线 D19); append-only
 * (禁 UPDATE/DELETE, check-standards 表名尾缀拦)。
 * (2026-11-08 额度镜像退役刀: 曾有的余额聚合读两条 SQL (数据域清欠期② 自审批域
 * ApprovalAttendanceRefMapper 原样搬入) 已删 —— 与 Java 真身 (logsAfterClear 折叠) 双实现
 * 折一, 口径单源收 {@link com.jc.oa.hros.attendance.service.AttendanceBalanceLedgerSupport}
 * 的 compensatoryMinutesOf/balanceAfter, 审批端口窗口与 AdjustWriteService.remainingMinutes
 * 三口同源。)
 */
@Mapper
public interface AttendanceLeaveBalanceLogMapper
        extends BaseMapper<AttendanceLeaveBalanceLogEntity> {

    /** 额度桶投影行 (V349 到期清零候选: 员工×假种×年度) */
    record BalanceBucketRow(Long employeeId, Integer leaveType, Integer statYear) {
    }

    /** 指定假种在 beforeYear 之前有流水的额度桶去重清单 (同表单表投影, 无聚合) */
    @Select("""
        select distinct employee_id, leave_type, stat_year
          from hros_leave_balance_log
         where deleted = false
           and leave_type = #{leaveType}
           and stat_year < #{beforeYear}
        """)
    List<BalanceBucketRow> distinctBucketsBefore(int leaveType, int beforeYear);
}
