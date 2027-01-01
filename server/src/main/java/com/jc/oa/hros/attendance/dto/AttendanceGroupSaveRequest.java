package com.jc.oa.hros.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * POST /api/attendance/group/save 请求体 (新增/编辑考勤组, V144 刀1 改版)。
 * 时刻真源在班次库 —— 组只挂 shiftId (必填闸 ATT-1049, 存在性写侧现查);
 * attendanceType 组类型 (1固定/2排班/100弹性/98不打卡, 越界 ATT-1002 族闸在 Factory);
 * workdays 本周位图源列表 (1~7 周序号, 单源物化为位图列), workdays2 下周 (双周模式传);
 * departmentIds/employeeIds 圈定成员 —— 保存时按「指定员工 ∪ 部门在册展开(work_status≠4)」
 * 物化到 member 表, 与现成员做差集增摘; 目标里含已挂他组员工整次拒绝 (ATT-1011)。
 * confirmDetach = 同步摘人待确认闸 (方案 v2 D7): 差集摘除命中未封账工资单时,
 * 未确认标志抛 ATT-1106 点名且整次不落库, 前端确认后带 true 重提。
 */
public record AttendanceGroupSaveRequest(
        String id,
        @NotBlank(message = "考勤组名称为必填") @Size(max = 100, message = "考勤组名称过长")
        String name,
        @Size(max = 20, message = "班次 id 过长")
        String shiftId,
        Integer attendanceType,
        @NotEmpty(message = "本周工作日为必填") List<Integer> workdays,
        List<Integer> workdays2,
        Boolean biweekly,
        Boolean enabled,
        List<String> departmentIds,
        List<String> employeeIds,
        /** 补卡每月次数上限 (G11; 空 = 跟随全局参数, 0 = 不限) */
        Integer patchCardMonthlyLimit,
        /** 可补天数窗口 (G11; 空 = 不限制; 只能补最近 N 个自然日内的卡) */
        Integer patchCardDays,
        /** 同步摘人确认标志 (D7; 空 = 未确认, 命中未封账工资单即拒) */
        Boolean confirmDetach,
        /** 适用打卡点 id 集 (V298, 原 V277 让号; 空 = 跟随全局全量, 已配按集过滤) */
        List<String> cardPointIds,
        /** 归属基地 id (V453 ticket 02; 空=总部/保密区组, 非空=纯净单基地组) */
        String baseId,
        /** 可自选班次 id 集 (V486; 空=全部工作班可选, 仅排班制组生效; null=编辑时保留原配置) */
        List<String> selfShiftIds) {
}
