package com.jc.oa.common.job.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.job.JobErrorCode;
import com.jc.oa.common.job.JobHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 定时任务编辑校验器 (红线 24: 多行规则外置, service 只留取行 + 委托 + 动作)。
 *
 * <p>两条规则: cron 必须是合法 6 位表达式; params 必须能按该任务 Handler 的参数类型反序列化
 * —— 后者是跨层契约的前置守卫 (存进去解不出的参数 = 每轮静默 fail, 用户看不出为什么)。</p>
 */
@Component
@RequiredArgsConstructor
public class JobValidator {

    private final JobHandlerRegistry registry;

    /** cron 合法 (null = 不改, 放行) */
    public void requireCronValidOrNull(String cron) {
        if (cron != null && !JobQueryService.cronValid(cron)) {
            throw JobErrorCode.JOB_CRON_INVALID.of();
        }
    }

    /** params 能按该任务的 Handler 参数类型解析 (null = 不改, 放行) */
    public void requireParamsParsable(String jobKey, String params) {
        if (params == null) {
            return;
        }
        JobHandler<?> handler = registry.findOrNull(jobKey);
        if (handler == null) {
            throw JobErrorCode.JOB_PARAMS_INVALID.of();
        }
        boolean ok = !OaTexts.hasText(params) || OaJsonb.readOrNull(params, handler.paramsType()) != null;
        if (!ok) {
            throw JobErrorCode.JOB_PARAMS_INVALID.of();
        }
    }
}
