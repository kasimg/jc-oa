package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.DailyReportEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域写契约测试 · 日报删除 (daily-del, 2026-11-11): 按天物理删 (legacy 供应商行连带清,
 * 连软删墓碑都不留) + change_log「删除日报」每日一条 (detail 快照当日日产量) + 闸 (空选 PRJ-0068 /
 * 未来日 PRJ-0012) + 无行日期幂等空过。独立成类: ProjectWriteTest 贴 checkstyle 300 行上限。
 */
public class ProjectDailyDelTest extends ProjectTestSupport {

    @Test
    void dailyDelPhysicallyDeletesRowsAndLogs() {
        String code = insertProject("WR-DAILY-4", "日报删除冒烟项目", 1, null);
        long pid = pidOf(code);
        // 同天汇总行 + legacy 供应商行并存 (历史形状); 删除按天连 legacy 一起清
        insertDaily(pid, null, "2026-01-01",
                "{\"quality\":98,\"remark\":\"\",\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":40}]}", "{}");
        insertDaily(pid, 1L, "2026-01-01",
                "{\"quality\":\"\",\"remark\":\"\",\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":10}]}", "{}");
        insertDaily(pid, null, "2026-01-02",
                "{\"quality\":\"\",\"remark\":\"\",\"items\":[{\"type\":\"内容审核\",\"unit\":\"条\",\"qty\":5}]}", "{}");
        // 未勾选 PRJ-0068 / 未来日 PRJ-0012
        assertThat(read(post("/api/project/daily-del",
                Map.of("id", code, "dates", List.of())), "$.code", String.class)).isEqualTo("PRJ-0068");
        assertThat(read(post("/api/project/daily-del",
                Map.of("id", code, "dates", List.of("2099-01-01"))), "$.code", String.class)).isEqualTo("PRJ-0012");
        // 删两天: 物理删 = 连软删行都不剩 (覆盖轨墓碑止血同口径)
        assertThat(read(post("/api/project/daily-del", Map.of("id", code,
                "dates", List.of("2026-01-01", "2026-01-02"))), "$.code", String.class)).isEqualTo("OK");
        assertThat(dailyMapper.selectCount(Wrappers.<DailyReportEntity>lambdaQuery()
                .eq(DailyReportEntity::getProjectId, pid))).isEqualTo(0L);
        // 每删一天一条 change_log, detail 快照日产量 (汇总 + legacy 并账)
        List<?> logs = (List<?>) projectRowOf(code).get("logs");
        assertThat(((Map<?, ?>) logs.get(0)).get("act")).isEqualTo("删除日报");
        assertThat(((Map<?, ?>) logs.get(0)).get("detail")).isEqualTo("删除日报：2026-01-01 日产量 50");
        assertThat(((Map<?, ?>) logs.get(1)).get("detail")).isEqualTo("删除日报：2026-01-02 日产量 5");
        // 幂等: 无行日期再删 = OK 空过
        assertThat(read(post("/api/project/daily-del", Map.of("id", code,
                "dates", List.of("2026-01-01"))), "$.code", String.class)).isEqualTo("OK");
    }

    /** pidOf 私有副本照 ProjectWriteTest 等七处先例; 收敛进 ProjectTestSupport 另立小刀 (欠账, 见任务计划 §四) */
    private long pidOf(String code) {
        return projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code)).getId();
    }
}
