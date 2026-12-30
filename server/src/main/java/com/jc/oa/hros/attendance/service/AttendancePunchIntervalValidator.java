package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 门户自助打卡间隔闸 (2026-11-01 缺陷 F12: 门户原只拦同刻重复 ATT-1020, App 打卡拦 5 分钟
 * TOO_FREQUENT —— 两入口口径对齐到 App, 下限阈值单源 checkin 域 oa.checkin.punch-interval-sec,
 * 经 {@link AttendancePunchIntervalQuery} 端口取, 不复制默认值)。人事补录 / 补卡回写 /
 * App 镜像不挂本闸 (补录不受限口径; App 侧 checkin 域已有同款闸, 镜像再拦会把合法打卡打死)。
 */
@Component
@RequiredArgsConstructor
public class AttendancePunchIntervalValidator {

    private final AttendanceQueryService queryService;
    private final AttendancePunchIntervalQuery intervalQuery;

    /** 距本人上一条流水不足下限 = 拒 ATT-1105 (文案与 App TOO_FREQUENT 同句); 首卡 (无历史) 不判 */
    public void requireInterval(Long employeeId, LocalDateTime now) {
        LocalDateTime last = queryService.latestPunchAt(employeeId);
        if (last != null
                && Duration.between(last, now).getSeconds() < intervalQuery.punchIntervalSec()) {
            throw AttendanceErrorCode.PUNCH_TOO_FREQUENT.of();
        }
    }
}
