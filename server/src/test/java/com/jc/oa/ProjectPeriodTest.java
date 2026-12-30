package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目周期校验 (计划档 §3.1 A5): create/update 共用校验拒日期倒挂, 报 PRJ-0075
 * (原报错落到库约束 ck_prj_project_period 才 500/AI-0004)。
 */
class ProjectPeriodTest extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedBizPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    @Test
    void createRejectsInvertedPeriod() {
        String json = post("/api/project/create", Map.of(
                "name", "AIP-周期倒挂新建", "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-12-31", "deadline", "2026-12-01"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0075");
        assertThat(read(json, "$.message", String.class)).isEqualTo("开始日期不能晚于截止日期");
        assertThat(jdbc.queryForObject("select count(*) from prj_project where name = ?",
                Long.class, "AIP-周期倒挂新建")).isZero();
    }

    @Test
    void updateRejectsInvertedPeriod() {
        String code = read(post("/api/project/create", Map.of(
                "name", "AIP-周期倒挂改", "customer", pool, "pm", "张三",
                "pms", List.of("张三"), "bizOwners", List.of("林川"),
                "started", "2026-09-01", "deadline", "2026-12-31")),
                "$.data.id", String.class);
        String json = postJson("/api/project/update", "{\"id\":\"" + code
                + "\",\"name\":\"AIP-周期倒挂改\",\"customer\":\"\",\"pm\":\"张三\","
                + "\"started\":\"2026-12-31\",\"deadline\":\"2026-12-01\","
                + "\"stages\":[],\"tags\":[],\"pricing\":[]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0075");
        Map<String, Object> row = jdbc.queryForMap("select start_on::text as s, end_on::text as e "
                + "from prj_project where code = ?", code);
        assertThat(row).containsEntry("s", "2026-09-01").containsEntry("e", "2026-12-31");
    }
}
