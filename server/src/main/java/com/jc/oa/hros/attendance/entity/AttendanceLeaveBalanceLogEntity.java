package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 假期余额变动流水 (V146 hros_leave_balance_log, append-only —— 表名 *_log 进
 * check-standards append-only 名单, 禁 UPDATE/DELETE)。余额读口径翻案落地:
 * 授予落 balance 表 + 已用/剩余由本流水派生 (Σdays), 取代 V113 读时现算 FIFO;
 * V209 加手动调整附件留痕。
 */
@Getter
@Setter
@TableName(value = "hros_leave_balance_log", autoResultMap = true)
public class AttendanceLeaveBalanceLogEntity extends BaseEntity {

    /** 员工 (hros_employee) */
    private Long employeeId;

    /** 假种码 (hros_leave_type.code) */
    private Integer leaveType;

    /** 归属年度 */
    private Integer statYear;

    /** 变动类型 (1发放/2扣减/3调整/4清零/5加班转入/6销假回滚) */
    private Integer changeType;

    /** 变动天数 (带符号; 扣减为负) */
    private BigDecimal days;

    /** 变动后剩余快照 (写侧对账位, 可空) */
    private BigDecimal balanceAfter;

    /** 关联审批单 (回写留痕; 手动调整空) */
    private Long sourceFormId;

    /** 备注 */
    private String remark;

    /** 带符号分钟变动量 (V201 调休假专用: 加班转入 +/扣减 −/封账清零 −; 天制假种恒 0) */
    private Integer minutes;

    /** 手动调整佐证附件 JSON [{id,name,path}] (V209; 审批回写/自动配给恒空) */
    @TableField(value = "attachments", typeHandler = JsonbTypeHandler.class)
    private String attachments;
}
