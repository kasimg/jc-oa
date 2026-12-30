package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域写契约测试 · 计价行完整性闸 (PRJ-0029): 不变式 = 请求带计价行时每行三键
 * (数据类型/计价单位/项目环节) 必填, 报第一个不完整行 + 缺失字段中文名顿号连接 (前端 label 逐字)。
 * 闸序在环节闸之前 (行没填全谈不上越界, 故本类用例不带 stages 也应报 0029 而非 0026);
 * 不带行/空列表放行 (空数组 = 整段清空自身行), update 漏带 pricing 不判 (PRJ-0028 口径不变);
 * ap/ar/est 「价未定/量未定」留空语义不动 (est 空 → 0, ap/ar null 不写 0)。
 * (必填与展示统一 B1 起 create 必带商务名单 —— 0029 拒判在人员闸之前不受影响, 放行侧挂夹具客户池。)
 */
public class ProjectPricingLineGateTest extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedBizPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    @Test
    void createLineMissingTypeRejectsAsPrj0029() {
        String json = post("/api/project/create", Map.of(
                "name", "完整闸缺类型新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("unit", "条", "stage", "标注", "ap", 10))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0029");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置未填写完整：数据类型，请完善或删除该行");
    }

    @Test
    void createLineMissingUnitRejectsAsPrj0029() {
        String json = post("/api/project/create", Map.of(
                "name", "完整闸缺单位新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("type", "语音转写", "unit", "", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0029");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置未填写完整：计价单位，请完善或删除该行");
    }

    /** 全空行 = 三键全缺, 同一文案不设特例 (定案3), 顿号连接字段中文名 */
    @Test
    void createAllBlankLineRejectsAsPrj0029WithThreeFields() {
        String json = post("/api/project/create", Map.of(
                "name", "完整闸全空行新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("ap", 10))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0029");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置未填写完整：数据类型、计价单位、项目环节，请完善或删除该行");
    }

    /** 多行不完整报第一个不完整行 (行号从 1 起, 照前端同一文案); 首行合规次行缺 stage → 报第 2 行 */
    @Test
    void createMultipleIncompleteLinesReportsFirstOne() {
        String json = post("/api/project/create", Map.of(
                "name", "完整闸多行新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(
                        Map.of("type", "语音转写", "unit", "条", "stage", "标注"),
                        Map.of("type", "数据标注", "unit", "张"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0029");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 2 行计价配置未填写完整：项目环节，请完善或删除该行");
    }

    /** 三键齐 + 价未定量未定 (est/ap/ar 留空) 放行落库: est 空 → 0, ap/ar null 不写 0 (customerLine 现状) */
    @Test
    void createCompleteLineWithBlankPricesPersists() {
        String json = post("/api/project/create", Map.of(
                "name", "完整闸合规新建", "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-09-01",
                "stages", List.of("标注"),
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String code = read(json, "$.data.id", String.class);
        long pid = pidOf(code);
        List<PrjPricingEntity> rows = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, pid)
                .isNull(PrjPricingEntity::getSupplierId));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getEstQty()).isEqualByComparingTo(BigDecimal.ZERO);
        assertThat(rows.get(0).getApPrice()).isNull();
        assertThat(rows.get(0).getArPrice()).isNull();
    }

    /** update 带不完整行同拦 (完整性闸先于环节闸, 即使 merged 环节够也报 0029); 拒在写库前 */
    @Test
    void updateWithIncompleteLineRejectsAsPrj0029() {
        String code = insertProject("PL-GATE-1", "完整闸维护带残行", 1, null);
        String json = post("/api/project/update", Map.of(
                "id", code, "name", "完整闸维护带残行", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("type", "语音转写", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0029");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置未填写完整：计价单位，请完善或删除该行");
        // 拒在写库前: 库里无计价行落下来
        assertThat(selfRows(pidOf(code))).isEmpty();
    }

    /** update 漏带 pricing 不判 (PRJ-0028 口径不变): 漏带 → 走原链路放行 */
    @Test
    void updateOmittingPricingPassesUnjudged() {
        String code = insertProject("PL-GATE-2", "完整闸维护漏带行", 1, null);
        String json = post("/api/project/update", Map.of(
                "id", code, "name", "完整闸维护漏带行", "pm", "沈枭雄", "started", "2026-09-01"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
    }

    private long pidOf(String code) {
        return projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code)).getId();
    }

    private List<PrjPricingEntity> selfRows(long projectId) {
        return pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId));
    }
}
