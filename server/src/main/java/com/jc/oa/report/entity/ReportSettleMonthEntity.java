package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 日报结算月头 (V478 起按考勤组×年月独立: 唯一索引 att_group_id+stat_year+stat_month 部分唯一;
 * 旧未分组兼容行 att_group_id 为空)。status 0 未确认 / 1 已确认; 确认后冻结, 取消确认回 0。
 */
@Getter
@Setter
@TableName("report_settle_month")
public class ReportSettleMonthEntity extends BaseEntity {

    /** 所属考勤组 (hros_att_group.id; 空 = 旧未分组兼容月头) */
    private Long attGroupId;

    /** 结算年份 */
    private Integer statYear;

    /** 结算月份 1~12 */
    private Integer statMonth;

    /** 0 未确认 / 1 已确认 (ReportSettleStatusEnum) */
    private Integer status;

    /** 最近一次重算时刻 */
    private LocalDateTime recalcAt;

    /** 最近一次重算操作人 */
    private Long recalcBy;

    /** 确认时刻 */
    private LocalDateTime confirmAt;

    /** 确认操作人 */
    private Long confirmBy;
}