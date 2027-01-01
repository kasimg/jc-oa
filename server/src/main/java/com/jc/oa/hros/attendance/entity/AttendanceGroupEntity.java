package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 考勤组 (V108 建表, V144 刀1 升级)。时刻列 (work_start/work_end/rest_*) 已迁入班次库,
 * 组单一真源挂 shift_id; attendance_type 码位对齐原站 1固定/2排班/100弹性/98不打卡
 * (100/98 引擎按固定班降级, 偏离备案 attendance.md)。
 * workdays=本周位图 / workdays2=下周位图 (bit0=周一..bit6=周日), biweekly=TRUE 时按
 * 周序锚 BIWEEKLY_EPOCH 交替; scope_* 两 JSONB 列为保存时圈定快照 (编辑回显用),
 * 成员真值单源在 hros_att_group_member。
 */
@Getter
@Setter
@TableName(value = "hros_att_group", autoResultMap = true)
public class AttendanceGroupEntity extends BaseEntity {

    /** 组名 (未删行内唯一, 写侧闸 ATT-1002 + DB partial unique 兜底) */
    private String name;

    /** 组类型 (AttendanceGroupTypeEnum: 1固定/2排班/100弹性/98不打卡) */
    private Integer attendanceType;

    /** 挂接班次 (hros_att_shift.id; 写侧必填闸 ATT-1049) */
    private Long shiftId;

    /** 本周工作日位图 (1~127; 31 = 周一至周五) */
    private Integer workdays;

    /** 下周工作日位图 (双周模式交替用; biweekly=FALSE 时不消费, 可空) */
    private Integer workdays2;

    /** 双周模式开关 */
    private Boolean biweekly;

    /** 启用开关 (停用组不参与组维度重算展开) */
    private Boolean enabled;

    /** 圈定部门 id 快照 (JSON 字符串数组; JsonbTypeHandler 直存 String) */
    @TableField(value = "scope_department_ids", typeHandler = JsonbTypeHandler.class)
    private String scopeDepartmentIds;

    /** 指定员工 id 快照 (JSON 字符串数组) */
    @TableField(value = "scope_employee_ids", typeHandler = JsonbTypeHandler.class)
    private String scopeEmployeeIds;

    /** 补卡每月次数上限 (V258 G11; NULL = 跟随全局参数, 0 = 不限, 人事补录不受限) */
    private Integer patchCardMonthlyLimit;

    /** 可补天数窗口 (V258 G11; 只许补 [今天−N, 今天] 内的卡; V304 起 NULL = 跟随全局
     *  sys_config attendance.patch_card_days 默认 7, 0 = 仅当天) */
    private Integer patchCardDays;

    /** 适用打卡点 id 集 (V298; JSON 字符串数组; NULL/空 = 跟随全局全量, 已配按集过滤) */
    @TableField(value = "card_point_ids", typeHandler = JsonbTypeHandler.class)
    private String cardPointIds;

    /** 可自选班次 id 集 (V486; JSON 字符串数组; 空 = 全部工作班可选, 仅排班制组生效) */
    @TableField(value = "self_shift_ids", typeHandler = JsonbTypeHandler.class)
    private String selfShiftIds;

    /** 归属基地 id (V453 ticket 02: NULL=总部/保密区考勤组, 非空=纯净单基地考勤组) */
    private Long baseId;
}
