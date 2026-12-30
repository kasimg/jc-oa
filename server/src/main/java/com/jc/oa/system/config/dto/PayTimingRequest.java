package com.jc.oa.system.config.dto;

import jakarta.validation.constraints.NotNull;

/**
 * 付款时机保存入参 (系统配置页「付款时机」卡维护按钮): 期望完成日 = 结算申请须全部完成的日号。
 * 阈值下线后这是 sys_config 里唯一可配项, 1~31 的整数由服务端二次校验。
 */
public record PayTimingRequest(
        @NotNull(message = "期望完成日不能为空") Integer day) {
}
