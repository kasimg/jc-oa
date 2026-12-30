package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import java.math.BigDecimal;

/**
 * 假期余额授予额度行 (V113 hros_leave_balance, 员工×假种×年度一行, 唯一位 partial unique)。
 * 半派生模型〔自研定案〕: 本表只落「授予天数」—— 已用/剩余**不落表**, 读端点现算派生自
 * 已批请假单 (form_type=9 status=2, 日期差整天粒度裁剪到归属年; 跨假种按码升序 FIFO 抵扣)。
 * 目的是杜绝「审批通过 → 余额台账回写」双写链 (原站 vacation_change_log 流水族后置,
 * 见 attendance.md 回填)。
 */
@Getter
@Setter
@TableName("hros_leave_balance")
public class AttendanceLeaveBalanceEntity extends BaseEntity {

    private Long employeeId;

    /** 假种 (AttendanceLeaveTypeEnum: 1年假/2调休假/3事假/4病假) */
    private Integer leaveType;

    /** 额度归属年度 */
    private Integer statYear;

    /** 授予天数 (0~366 整天, ATT-1039) */
    private Integer grantedDays;

    /** 备注 (发放依据/调整原因留痕, 可空) */
    private String remark;

    /** 授予额度 (半天粒度; V146 起为准, grantedDays 整天列冻结兼容) */
    private BigDecimal grantedDaysNew;
}
