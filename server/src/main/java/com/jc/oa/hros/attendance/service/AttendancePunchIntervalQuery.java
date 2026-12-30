package com.jc.oa.hros.attendance.service;

/**
 * 打卡间隔下限咨询端口 (F12): attendance 定义接口, checkin 薄适配实现 ——
 * 间隔下限是 checkin 打卡判定线口径 (CheckinProps.punchIntervalSec, oa.checkin.*),
 * 门户自助打卡与 App 打卡必须同口径共用该阈值; 照 {@code ApprovalAttendancePropsQuery}
 * 反向手法 (消费域定义接口、归属域实现), attendance 不 import checkin 类 ——
 * checkin 消费 attendance 已单向成边, 反向 import 即 hros 子域成环 (总纲 4b)。
 */
public interface AttendancePunchIntervalQuery {

    /** 打卡间隔下限 (秒; 距本人上一条流水不足该值 = 拒) */
    int punchIntervalSec();
}
