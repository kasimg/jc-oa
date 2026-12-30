package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 日汇总 (V108 hros_att_daily, 员工×日期一行)。
 * 派生行: 由重算引擎按「当时现组规则」幂等 upsert (排班历史追溯一期不做〔自研定案〕,
 * 与原站按班次排班逐日核算的差异登记 attendance.md 回填); 非工作日重算清行。
 * status 判定优先级见 AttendanceDailyStatusEnum; leave_form_id = 冲抵的已批请假单
 * (approval 域只读联动, 桥接走 hros_employee.sys_user_id)。
 */
@Getter
@Setter
@TableName("hros_att_daily")
public class AttendanceDailyEntity extends BaseEntity {

    private Long employeeId;

    /** 日结所用考勤组快照 (重算即覆盖) */
    private Long groupId;

    private LocalDate workDate;

    /** 应出勤 (一期恒 true —— 仅工作日生成行, 弹性/无需考勤置 false 场景后置) */
    private Boolean shouldAttend;

    /** 当日最早卡 (任意类型, 展示位) */
    private LocalDateTime firstPunchAt;

    /** 当日最晚卡 (任意类型, 展示位) */
    private LocalDateTime lastPunchAt;

    /** 迟到分钟 (最早上班卡 vs 组上班时刻; 缺上班卡侧记 0) */
    private Integer lateMinutes;

    /** 早退分钟 (最晚下班卡 vs 组下班时刻; 缺下班卡侧记 0) */
    private Integer earlyMinutes;

    /** 状态 (AttendanceDailyStatusEnum: 1正常/2迟到/3早退/4缺卡/5旷工/6请假) */
    private Integer status;

    /** 冲抵的已批请假单 id (hros_approval_form, 仅状态 6 有值)。
     *  ALWAYS: 销假/无假冲抵重算后本列须清 null, 默认 NOT_NULL 策略会跳过 null 残留旧单 id
     *  (日结重算 updateById 全行权威重写, null 应落库; 残留致 dayMark 仍按请假现算; 照 CusContractEntity 先例)。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long leaveFormId;

    /**
     * 请假冲抵粒度 (V117 hros_att_daily.leave_portion: 1=整天/2=半天〔自研定案〕/3=小时假 V300;
     * V222 起半天日按免卡段按卡判不再整日记 status=6, V300 小时假窗外按卡判, 本列维持请假折天口径)。
     */
    private Integer leavePortion;

    /**
     * 请假免卡段 (V222 hros_att_daily.leave_free_slot, 单源 AttendanceLeaveUtils.freeSlotOf):
     * 1=无假 2=整天免卡 3=免上午〔下午须打卡〕 4=免下午〔上午须打卡〕; NULL=V222 前旧行未重算。
     */
    private Integer leaveFreeSlot;

    /** 当日请假分钟 (V199 网格列: 班次派生 全天/上午/下午 min 或 ext.hours×60; 非请假日 0) */
    private Integer leaveMinutes;

    /** 当日请假假种快照 (V199; hros_leave_type.code, 非请假日 null; 网格符号「年/事/病/调」)。
     *  ALWAYS: 同 leaveFormId, 非请假日重算须清 null, 防残留假种喂 dayMark/月报。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer leaveType;

    /** 当日入账加班分钟 (V199; 读调休转入流水 Σminutes; 未入账 0) */
    private Integer overtimeMinutes;

    /** 当日公差分钟 (V199; 出差/外出已批单覆盖日 = 班次全天 min; 否则 0) */
    private Integer tripMinutes;

    /** 当日班次全天分钟快照 (V199; Σ段 − 休息段, 折天分母 A3) */
    private Integer shiftMinutes;
}
