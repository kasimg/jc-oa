package com.jc.oa.wecom.service;

import com.jc.oa.common.job.JobConstants;
import com.jc.oa.common.job.JobHandler;
import com.jc.oa.common.job.service.JobQueryService;
import com.jc.oa.wecom.dto.WecomGroupListResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 企微客户群清单定时刷新接线单测: Handler key/params 契约、execute 委托刷新、
 * 启动预热失败不炸启动、V298 种子行口径 (每 15 分钟 + 显式首触发 + cron 合法)。
 */
class WecomGroupSyncRunnerTest {

    private static final Path MIGRATION = Path.of(
            "src/main/resources/db/migration/V298__wecom_groups_sync_job.sql");

    @Test
    @DisplayName("handler 契约: key/paramsType 对齐 sys_job, execute 调用全量刷新")
    void handlerContractAndExecute() {
        WecomProvider provider = Mockito.mock(WecomProvider.class);
        when(provider.refreshGroups()).thenReturn(new WecomGroupListResult(List.of()));
        WecomGroupSyncRunner runner = new WecomGroupSyncRunner(provider);
        assertThat(runner.key()).isEqualTo(JobConstants.KEY_WECOM_GROUPS_SYNC);
        assertThat(runner.paramsType()).isEqualTo(JobHandler.NoParams.class);
        runner.execute(new JobHandler.NoParams());
        verify(provider).refreshGroups();
    }

    @Test
    @DisplayName("启动预热: 上游失败只 warn 不外抛 (不炸启动)")
    void startupRefreshSwallowsFailure() {
        WecomProvider provider = Mockito.mock(WecomProvider.class);
        when(provider.refreshGroups()).thenThrow(new IllegalStateException("upstream down"));
        WecomGroupSyncRunner runner = new WecomGroupSyncRunner(provider);
        assertThatCode(runner::startupRefresh).doesNotThrowAnyException();
        verify(provider).refreshGroups();
    }

    @Test
    @DisplayName("V298 迁移: wecom-groups-sync 行每 15 分钟 + 首触发非空 + cron 合法")
    void migrationSeedsSyncJob() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertThat(sql).contains("'wecom-groups-sync'");
        assertThat(sql).contains("'0 */15 * * * *'");
        assertThat(sql).contains("next_fire_time");
        assertThat(sql).contains("now() + interval '15 minutes'");
        assertThat(JobQueryService.cronValid("0 */15 * * * *")).isTrue();
    }
}