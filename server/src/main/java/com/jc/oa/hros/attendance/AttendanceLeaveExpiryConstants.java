package com.jc.oa.hros.attendance;

/**
 * 额度种假期到期清零常量 (V349, 2026-12-25 拍板):
 * ① 年假 (leaveType=5) 不论有效期模式统一按自然年清零: 次年 1 月 1 日清上一年度桶;
 * ② 非年假方案按 endDate 到期: 结束日期当天仍有效, 次日凌晨清零;
 * ③ 流水 change_type=9 到期清零 (不清零分界, 保留历史授予/已用), 备注带假种/年度/到期日。
 */
public final class AttendanceLeaveExpiryConstants {

    /** 余额变动类型 9 = 到期清零 (V349; 词面见 AttendanceBalanceChangeEnum.EXPIRY_CLEAR) */
    public static final int BALANCE_EXPIRY_CLEAR = 9;
    /** 到期清零流水备注模板 (%s=假种名, %d=年度, %s=到期日) */
    public static final String REMARK_EXPIRY_CLEAR = "到期自动清零：%s %d 年度（到期日 %s）";
    /** 定时任务完成日志 ({} = 清零桶数) */
    public static final String LOG_EXPIRY_CLEAR_DONE = "额度种假期到期清零完成: 清零 {} 个额度桶";
    /** 启动补跑完成日志 ({} = 清零桶数) */
    public static final String LOG_STARTUP_EXPIRY_CLEAR_DONE = "额度种假期到期清零启动补跑完成: 清零 {} 个额度桶";
    /** 启动补跑失败日志 ({} = 原因; 不炸启动, 下次重启自愈) */
    public static final String LOG_STARTUP_EXPIRY_CLEAR_FAIL = "额度种假期到期清零启动补跑失败: {}";

    private AttendanceLeaveExpiryConstants() {
    }
}