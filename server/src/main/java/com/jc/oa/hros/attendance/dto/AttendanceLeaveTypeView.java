package com.jc.oa.hros.attendance.dto;

/**
 * 假种字典行视图 (V146; 字典页/请假发起下拉/余额页共用)。
 * V200 minMinutes: 最小申请单位分钟 (下限兼步长, 0=不限; 发起请假按此校验 APR-1104); V208 ext 规则参数 JSON 直出 (管理面编辑)。
 */
public record AttendanceLeaveTypeView(
        Integer code,
        String name,
        Boolean hasSalary,
        Boolean hasBalance,
        Integer unit,
        String color,
        Integer sortOrder,
        Boolean isDefault,
        Boolean enabled,
        Integer minMinutes,
        String ext) {
}
