package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 月汇总 (V113 hros_att_monthly, 员工×自然月一行)。
 * 纯派生结果表: 数值全部来自 hros_att_daily 当月日结行 Java 聚合 (AttendanceMonthlyAggSupport 单源,
 * 重算引擎幂等 upsert; 无该月日结行时重算清行) + 封账流程写的折钱列。
 * 列口径 (V199 工资考勤全链刀② 改口, 逐档对账锚点):
 * should_days = 当月日结行数 (日结已按在职区间截断, G7); attend_days = 实出勤折天
 * (状态 1/2/3/4: 普通日 1; 半天假另半天 0.5; 小时假 1 − 请假折天, NUMERIC(6,3));
 * late_count / early_count = G1 计次, 两档全链对称 (≥5 分钟当日记 1 次; 1–4 分钟连续 3 个工作日记 1 次;
 * 请假/准时/缺对应侧卡算断; 休息日跳过不断, 每月 1 日清零; 同日迟到+早退各记, G2);
 * late/early_minutes = 非请假日分钟求和; miss/absent = 状态 4/5 计数; leave_days = 状态 6 折天 (不含年假);
 * leave_breakdown = 全假种聚合 jsonb (V252, 含年假, 未出现假种不出键);
 * overtime_count = 与本月重叠的已批加班单条数 (沿用); min 契约列见各字段注释。
 */
@Getter
@Setter
@TableName(value = "hros_att_monthly", autoResultMap = true)
public class AttendanceMonthlyEntity extends BaseEntity {

    private Long employeeId;

    /** 归属年 (1970~2100 值域闸, ATT-1035) */
    private Integer statYear;

    /** 归属月 1~12 (ATT-1036) */
    private Integer statMonth;

    /** 应出勤天数 (当月日结行数; 行仅工作日生成) */
    private Integer shouldDays;

    /** 实出勤天数 (NUMERIC(6,3): 普通日 1; 半天假另半天 0.5; 小时假 1 − 请假折天; 单侧缺卡计出勤) */
    private BigDecimal attendDays;

    private Integer lateCount;
    private Integer lateMinutes;
    private Integer earlyCount;
    private Integer earlyMinutes;
    private Integer missCardCount;
    private Integer absentDays;

    /** 请假天数 (V117 半天粒度: 半天 0.5 / 全天 1; V300 小时假折天三位小数, 按 leave_portion 聚合; NUMERIC(6,3)) */
    private BigDecimal leaveDays;

    /** 加班次数 (已批加班单与本月重叠条数, approval 只读派生, 重算即覆盖) */
    private Integer overtimeCount;

    /** 月度考勤确认状态 (V117 AttendanceConfirmStatusEnum: 0未确认/1已确认; V292 起重算命中回未确认) */
    private Integer confirmStatus;

    /** 确认人 sys_user id (员工自助=本人 / 管理端=操作人; 未确认 null) */
    private Long confirmedBy;

    /** 确认时刻 (服务端时钟单点; 未确认 null) */
    private LocalDateTime confirmedAt;

    // ==== V199 契约列 (工资考勤全链刀②, 列名与薪酬刀①钉死; 全部由重算引擎聚合或封账流程写) ====

    /** 事假分钟 (Σ 当月事假日 leave_minutes; D4 算薪读) */
    private Integer personalLeaveMinutes;

    /** 事假折天 = Σ(当日事假min ÷ 当日班次全天min), 三位小数 (A3/A4) */
    private BigDecimal personalLeaveDays;

    /** 病假分钟 (Σ 当月病假日 leave_minutes) */
    private Integer sickLeaveMinutes;

    /** 病假折天 = Σ(当日病假min ÷ 当日班次全天min), 三位小数 */
    private BigDecimal sickLeaveDays;

    /** 总请假分钟, 不含年假 (D3/G7; 模板列头「请假/min」) */
    private Integer leaveMinutes;

    /** 入账加班分钟 = 当月 1:1 转入调休的分钟 (C2) */
    private Integer overtimeMinutes;

    /** 封账折钱分钟 = 封账时调休余额剩余 (C4); 未封账 0; 算薪 ÷60 × 加班时薪 */
    private Integer overtimePayMinutes;

    /** 公差分钟 (出差/外出审批通过回写, E2) */
    private Integer tripMinutes;

    /** 历史封账态列 (V199: 1=草稿/2=封账待财务/3=已落档); V292 起停用, 业务不读不写,
     *  封账态单源 hros_att_group_month; 列保留历史留档 (select=false 防全仓残留读) */
    @TableField(select = false)
    private Integer archiveStatus;

    /** 历史财务落档时刻 (archive_status=3 有值); V292 起停用, 列保留历史留档 */
    @TableField(select = false)
    private LocalDateTime archivedAt;

    /** 调休折钱结算时刻 (首次封账写入; 非空 = 重封账不再折钱, 幂等标记) */
    private LocalDateTime paySettledAt;

    /** 全假种聚合 (V252 jsonb [{type,minutes,days}]; 未出现假种不出键, 年假只进本列不进算薪契约列) */
    @TableField(value = "leave_breakdown", typeHandler = JsonbTypeHandler.class)
    private String leaveBreakdown;

    /** 月行异常判据单源: 迟到/早退/缺卡/旷工四项任一 >0, 请假不计异常 (视图/筛选/导出同口径; null 视 0) */
    public boolean hasException() {
        return intOf(lateCount) > 0 || intOf(earlyCount) > 0
                || intOf(missCardCount) > 0 || intOf(absentDays) > 0;
    }

    private static int intOf(Integer value) {
        return value == null ? 0 : value;
    }
}
