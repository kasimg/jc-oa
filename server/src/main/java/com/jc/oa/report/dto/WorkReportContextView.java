package com.jc.oa.report.dto;

import java.util.List;

/**
 * GET /api/work-report 的上下文卡 (tab=today 时随行带出; 其余视图为 null)。
 * 填报页一次拉到: 周期文案 / 当期是否已交 / 记住的默认汇报对象 + 日报窗口状态行
 * (dueDateText/deadlineText/windowState, V287 日报结算口径, 服务端单源)。
 */
public record WorkReportContextView(
        /** 当前周期归属日 (yyyy-MM-dd) */
        String periodText,
        /** 周期窗口文案 (「MM-dd HH:mm ~ MM-dd HH:mm」) */
        String periodRange,
        /** 当前周期是否已交 (已交 = 填报页进覆盖模式) */
        boolean submitted,
        /** 窗口当前开着的那一篇应交日 (yyyy-MM-dd; 非应交日空串) */
        String dueDateText,
        /** 截止时间 (「MM-dd 09:30」形; 无截止日空串) */
        String deadlineText,
        /** 进行中 / 补交中 / 已交 / 非应交日 */
        String windowState,
        /** 记住的默认汇报对象 (已剔除失效对象; 无配置 = 空) */
        List<ReceiverRefView> receiverCfg,
        /** 保存的默认名单中存在失效对象 (已剔除, 两端提示重新选择) */
        boolean receiverCfgStale) {
}
