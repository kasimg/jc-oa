package com.jc.oa.common.job;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.job.service.JobQueryService;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.TreeMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 存量 4 任务迁移守恒断言 (2026-11-14 定时任务刀, 口径锚点 §3.2)。
 *
 * <p>迁移把 4 个 {@code @Scheduled} 的 cron 常量从各域 Constants 删掉、值搬进 V260 种子行 ——
 * 本测试钉住「搬过去的值 = 原来的值」: 期望值表就是迁移前常量的字面量, 谁改迁移里的 cron
 * 都会在这里红。原常量无法再被引用 (已删), 故期望值写死在本测试里作为唯一留痕。</p>
 */
class JobSeedConservationTest {

    /** 迁移前常量原值 (AttendanceAutoGrantConstants.LEAVE_AUTO_GRANT_CRON / PersonnelConstants.FLOW_SWEEP_CRON
     *  / TaskConstants.SCAN_CRON / ReportConstants.SCAN_CRON; 本刀连同常量一起删除) */
    private static final Map<String, String> ORIGINAL_CRON = Map.of(
            JobConstants.KEY_LEAVE_AUTO_GRANT, "0 40 0 1 1 *",
            JobConstants.KEY_PERSONNEL_FLOW_SWEEP, "0 10 2 * * *",
            JobConstants.KEY_TASK_REMINDER, "0 * * * * *",
            JobConstants.KEY_REPORT_REMINDER, "0 * * * * *");

    private static final Path MIGRATION = Path.of(
            "src/main/resources/db/migration/V260__sys_job.sql");

    /** V260 里 INSERT 的 (job_key, cron) 对; 解析失败 = 迁移被人改坏, 直接炸 */
    private static Map<String, String> seedCrons() throws IOException {
        String sql = Files.readString(MIGRATION);
        Map<String, String> out = new TreeMap<>();
        int at = sql.indexOf("INSERT INTO sys_job");
        assertThat(at).as("V260 缺 sys_job INSERT 段").isGreaterThanOrEqualTo(0);
        // 每行形如 ('task-reminder', '任务提醒', '...', '0 * * * * *', '{}'::jsonb),
        // 前三个字符串列固定 (key/name/description), 第四个是 cron —— 用正则按序取前四段单引号串
        Matcher m = Pattern
                .compile("^\\s*\\('([^']+)',\\s*'([^']*)',\\s*'([^']*)',\\s*'([^']+)'", Pattern.MULTILINE)
                .matcher(sql.substring(at));
        while (m.find()) {
            out.put(m.group(1), m.group(4));
        }
        return out;
    }

    @Test
    @DisplayName("V260 种子 4 存量任务 cron 与原常量逐字一致 (行为守恒)")
    void migratedCronMatchesOriginalConstants() throws IOException {
        Map<String, String> seeded = seedCrons();
        assertThat(seeded).containsKeys(ORIGINAL_CRON.keySet().toArray(new String[0]));
        for (Map.Entry<String, String> entry : ORIGINAL_CRON.entrySet()) {
            assertThat(seeded.get(entry.getKey()))
                    .as(entry.getKey() + " 的 cron 必须与原常量一致")
                    .isEqualTo(entry.getValue());
        }
    }

    @Test
    @DisplayName("V260 种子 5 行齐 + 全部 enabled 缺省 TRUE (生产行为不变) + 日志清理带 retainDays")
    void seedHasFiveRowsAndCleanupParams() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertThat(seedCrons()).hasSize(5).containsKey(JobConstants.KEY_OP_LOG_CLEANUP);
        // enabled 列不在 INSERT 列表里 = 走 DDL 默认值 TRUE (生产行为不变)
        assertThat(sql).doesNotContain("enabled,");
        assertThat(sql).contains("DEFAULT TRUE");
        assertThat(sql).contains("\"retainDays\":180");
    }

    @Test
    @DisplayName("迁移/种子里的 cron 全部能被 Spring CronExpression 解析 (6 位含秒)")
    void everySeededCronIsValid() throws IOException {
        for (Map.Entry<String, String> entry : seedCrons().entrySet()) {
            assertThat(JobQueryService.cronValid(entry.getValue()))
                    .as(entry.getKey() + " cron 非法: " + entry.getValue())
                    .isTrue();
        }
    }
}
