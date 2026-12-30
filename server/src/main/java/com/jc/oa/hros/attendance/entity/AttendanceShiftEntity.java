package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 班次库 (V144 hros_att_shift; V220 收模型: 企微式「上班区间 + 午休」)。
 * 上班区间 work_start/work_end + 午休 rest_start/rest_end (工作班必配且落区间内, DB CHECK 钉),
 * 上下午纯派生无兜底: 上午 = 上班起→午休起, 下午 = 午休止→下班止
 * + 可打卡时段 (card_end ≤ card_start = 次日语义, 企微「04:00-次日03:59」形态)
 * + 迟到宽限 + 班次工时 (写侧折算落列) + 内置「休息」班 (shift_type=2)。
 * 考勤组单一真源挂在 shift_id (V144 起, 组上不再存时刻列)。
 */
@Getter
@Setter
@TableName("hros_att_shift")
public class AttendanceShiftEntity extends BaseEntity {

    /** 班次名 (未删行内唯一, 写侧闸 ATT-1045 + DB partial unique 兜底) */
    private String name;

    /** 类型 (AttendanceShiftTypeEnum: 1工作班/2休息班) */
    private Integer shiftType;

    /** 上班区间起 (工作班必填; V220 由 start_1 改名) */
    @TableField("work_start")
    private LocalTime workStart;

    /** 上班区间止 */
    @TableField("work_end")
    private LocalTime workEnd;

    /** 午休起 (工作班必配, 与 restEnd 成对且落上班区间内; 工时折减 + 上午锚) */
    private LocalTime restStart;

    /** 午休止 */
    private LocalTime restEnd;

    /** 可打卡时段起 (默认 04:00) */
    private LocalTime cardStart;

    /** 可打卡时段止 (≤ cardStart = 次日语义; 默认 03:59) */
    private LocalTime cardEnd;

    /** 迟到宽限分钟 (0~120) */
    private Integer graceMinutes;

    /** 班次工时 (小时, 写侧折算 Σ段-休息) */
    private BigDecimal workHours;

    /** 班次色 (前端展示, 可空) */
    private String color;

    /** 默认班次标记 */
    private Boolean isDefault;
}
