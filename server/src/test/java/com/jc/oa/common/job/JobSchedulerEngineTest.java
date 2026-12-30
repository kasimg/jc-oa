package com.jc.oa.common.job;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.job.dto.OpLogCleanupParams;
import com.jc.oa.common.job.service.JobQueryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.support.CronExpression;

/**
 * 定时任务引擎纯函数面单测 (2026-11-14 定时任务刀, 口径锚点 §3.1)。
 *
 * <p>被测对象是项目代码 (cron 校验 / 参数反序列化), 不启 Spring 上下文:
 * 引擎的 DB 编排由集成测试覆盖; 仅调 Spring CronExpression 的框架自测已裁 (恒过无效)。</p>
 */
class JobSchedulerEngineTest {

    /** §3.1 第 2 行: 非法 cron 保存被拒 (校验入口在 JobQueryService.cronValid) */
    @Test
    @DisplayName("cron 99 * * * * * 非法 → cronValid=false (保存被拒, 不落库)")
    void invalidCronIsRejected() {
        assertThat(JobQueryService.cronValid("99 * * * * *")).isFalse();
        assertThat(JobQueryService.cronValid("0 0 8 * * *")).isTrue();
        assertThat(JobQueryService.cronValid(null)).isFalse();
        assertThat(JobQueryService.cronValid("")).isFalse();
        assertThat(CronExpression.isValidExpression("99 * * * * *")).isFalse();
    }

    /** §3.1 第 7 行: jsonb → record 参数解析 (字段名错 → 解析不出) */
    @Test
    @DisplayName("jsonb {\"retainDays\":180} → OpLogCleanupParams(180); 字段名错 → 拒绝 (不落默认值)")
    void paramsDeserializeAndRejectWrongShape() {
        OpLogCleanupParams ok = OaJsonb.readOrNull("{\"retainDays\":180}", OpLogCleanupParams.class);
        assertThat(ok).isNotNull();
        assertThat(ok.retainDays()).isEqualTo(180);

        // 严格口径: 未知字段即拒 (OaJsonb 不配 FAIL_ON_UNKNOWN_PROPERTIES=false);
        // 客户端入参口 readOrNull 折 null (调用方折 JOB-4004), 库内脏数据口 readList 直接炸
        assertThat(OaJsonb.readOrNull("{\"retainDay\":180}", OpLogCleanupParams.class)).isNull();
        assertThatThrownBy(() -> OaJsonb.readList("[{\"retainDay\":180}]", OpLogCleanupParams.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** §3.3: 无参任务参数 (空 jsonb) 反序列化到 NoParams 成功 */
    @Test
    @DisplayName("空 jsonb {} → JobHandler.NoParams 反序列化成功")
    void noParamsDeserializes() {
        JobHandler.NoParams params = OaJsonb.readOrNull("{}", JobHandler.NoParams.class);
        assertThat(params).isNotNull();
    }
}
