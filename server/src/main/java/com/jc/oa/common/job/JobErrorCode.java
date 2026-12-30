package com.jc.oa.common.job;

import com.jc.oa.common.web.ErrorCode;

/**
 * 定时任务错误码 (JOB-4xxx) —— 管理面读写失败的出口。
 * 种子与迁移口径错误 (cron 非法 / key 未知) 属程序性故障, 走 ISE 不占业务码;
 * 本枚举只收「用户能看见并自己去修」的三类。
 */
public enum JobErrorCode implements ErrorCode {

    /** 任务不存在 (含逻辑删) */
    JOB_NOT_FOUND("JOB-4001", "任务不存在或已删除"),

    /** 该任务正在执行, 不能重复触发 */
    JOB_RUNNING("JOB-4002", "任务正在执行，请稍后再试"),

    /** cron 表达式非法 (6 位含秒) */
    JOB_CRON_INVALID("JOB-4003", "cron 表达式不合法，须为 6 位（秒 分 时 日 月 周）"),

    /** 参数 jsonb 与任务 Handler 的参数形状不符 */
    JOB_PARAMS_INVALID("JOB-4004", "任务参数格式不正确");

    private final String code;
    private final String message;

    JobErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
