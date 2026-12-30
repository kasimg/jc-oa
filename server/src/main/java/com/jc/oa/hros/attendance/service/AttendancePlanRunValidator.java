package com.jc.oa.hros.attendance.service;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import org.springframework.stereotype.Component;

/**
 * 铺排执行值域闸 (红线 I 节 24 外置)。2026-11-01 缺陷 F11: 原实现在 WriteService 里
 * {@code Math.min(weeks, 8)} 静默截断 —— 要 9 周拿到 8 周且无任何说明, 显式拒才对;
 * 顺带补下沿 (weeks &lt; 1 原静默铺零格)。
 */
@Component
public class AttendancePlanRunValidator {

    /** 铺排周数缺省与上限 (沙箱演示口径, 自 WriteService 搬入) */
    static final int RUN_WEEKS_DEFAULT = 2;
    static final int RUN_WEEKS_MAX = 8;

    /** weeks 空折缺省 2; 越出 1~8 显式拒 ATT-1104 (带上限值) */
    public int weeksOrReject(Integer weeks) {
        if (weeks == null) {
            return RUN_WEEKS_DEFAULT;
        }
        if (weeks < 1 || weeks > RUN_WEEKS_MAX) {
            throw AttendanceErrorCode.PLAN_RUN_WEEKS_MAX.of(RUN_WEEKS_MAX);
        }
        return weeks;
    }
}
