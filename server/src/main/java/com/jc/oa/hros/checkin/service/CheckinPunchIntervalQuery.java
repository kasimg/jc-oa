package com.jc.oa.hros.checkin.service;

import com.jc.oa.hros.attendance.service.AttendancePunchIntervalQuery;
import com.jc.oa.hros.checkin.CheckinProps;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 打卡间隔下限端口的 checkin 侧薄适配 (F12): 门户自助打卡间隔闸与 App 打卡同口径,
 * 阈值单源 {@link CheckinProps#punchIntervalSec} (oa.checkin.punch-interval-sec)。
 * 照 {@code ApprovalAttendancePropsQuery} 反向手法 —— 端口定义在消费域 attendance,
 * 归属域 checkin 实现, 域间保持单向 (总纲 4b)。
 */
@Service
@RequiredArgsConstructor
public class CheckinPunchIntervalQuery implements AttendancePunchIntervalQuery {

    private final CheckinProps props;

    @Override
    public int punchIntervalSec() {
        return props.punchIntervalSec();
    }
}
