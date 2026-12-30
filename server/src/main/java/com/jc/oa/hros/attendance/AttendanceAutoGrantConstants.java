package com.jc.oa.hros.attendance;

/**
 * 年假自动配给常量 (配额补给刀①; 2026-11-05 余额为空刀自 AttendanceConstants 分家 —— 主文件超行上限):
 * cron 留代码, 数值政策已迁 AttendanceProps 配置化刀。引用方: 自动配给 Runner / 手动调整 WriteService。
 */
public final class AttendanceAutoGrantConstants {

    /** 自动配给流水备注 */
    public static final String REMARK_ANNUAL_AUTO_GRANT = "年假自动配给";
    /** 定时配给完成日志 ({} = 年度/发放/跳过人数) */
    public static final String LOG_ANNUAL_AUTO_GRANT_DONE = "年假自动配给完成: 年度 {} 发放 {} 人, 跳过 {} 人";
    /** 启动补跑完成日志 ({} = 年度/发放/跳过人数; api 就绪即幂等补配当年) */
    public static final String LOG_STARTUP_AUTO_GRANT_DONE = "年假自动配给启动补跑完成: 年度 {} 发放 {} 人, 跳过 {} 人";
    /** 启动补跑跳过日志 (方案未启用 = 未配置环境的预期态, {} = 年度/原因) */
    public static final String LOG_STARTUP_AUTO_GRANT_SKIP = "年假自动配给启动补跑跳过: 年度 {}, {}";
    /** 启动补跑失败日志 ({} = 年度/原因; 补跑失败不炸启动, 下次重启重试) */
    public static final String LOG_STARTUP_AUTO_GRANT_FAIL = "年假自动配给启动补跑失败: 年度 {}, {}";

    private AttendanceAutoGrantConstants() {
    }
}
