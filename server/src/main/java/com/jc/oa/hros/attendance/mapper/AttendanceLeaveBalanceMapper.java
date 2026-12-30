package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveBalanceEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_leave_balance mapper —— 额度行取数/查重全部单表 wrapper (红线 D19);
 * 「已用/剩余」不出本表 (派生走 AttendanceApprovalRefMapper 只读假单 + Java 侧 FIFO,
 * 半派生模型〔自研定案〕, 见 AttendanceLeaveBalanceEntity 类注释)。
 */
@Mapper
public interface AttendanceLeaveBalanceMapper extends BaseMapper<AttendanceLeaveBalanceEntity> {
}
