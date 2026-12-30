package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目域写契约测试 · 计价行值域闸 (PRJ-0030): 不变式 = 请求带计价行时行 type ∈ dataType 字典值集、
 * unit ∈ unit 字典值集 (比对口径: 各自 trim 后精确匹配), 越界报第一个越界行 + 字段中文名 + 原值;
 * stage 不走此闸 (项目环节值域由环节闸 0027 管)。闸序: 0029 完整性 → 0030 值域 → 0026/0027 环节
 * (本类越界用例不带 stages 仍报 0030 = 值域闸先于环节闸的形态钉); 漏带 pricing 不判 (口径不变);
 * 字典值集为空放行 (系统未初始化/字典未配不拦正常维护 —— 字典是全局配置, 与环节闸「未配置拦」不同)。
 * 真轨库只跑 Flyway 不跑 seed (sys_dict_data 为空), 字典桩 @BeforeEach 先删后插保幂等 ——
 * 值集取自 dev seed system.sql 同名行 (dataType: 语音转写/文本情感; unit: 条/张)。
 * (必填与展示统一 B1 起 create 必带商务名单 —— 0030 拒判在人员闸之前不受影响, 放行侧挂夹具客户池。)
 */
public class ProjectPricingDictGateTest extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedDictStubs() {
        seedPricingDictStubs();
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    /** create 行 type 越界 (字典无「文本」) → PRJ-0030 文案逐字; 不带 stages 报 0030 非 0026 = 闸序钉 */
    @Test
    void createLineTypeOutsideDictRejectsAsPrj0030() {
        String json = post("/api/project/create", Map.of(
                "name", "值域闸类型越界新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("type", "文本", "unit", "条", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0030");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置的数据类型「文本」不在可选值中，请重新选择");
    }

    /** create 行 unit 越界 (字典无「项」; kasim 冒烟踩中的脏值对) */
    @Test
    void createLineUnitOutsideDictRejectsAsPrj0030() {
        String json = post("/api/project/create", Map.of(
                "name", "值域闸单位越界新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("type", "语音转写", "unit", "项", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0030");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置的计价单位「项」不在可选值中，请重新选择");
    }

    /** 多行报第一个越界行 (行号从 1 起, 照 PRJ-0029 先例); 首行合规次行 type 越界 → 报第 2 行 */
    @Test
    void createMultipleLinesReportsFirstOutsideOne() {
        String json = post("/api/project/create", Map.of(
                "name", "值域闸多行新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(
                        Map.of("type", "语音转写", "unit", "条", "stage", "标注"),
                        Map.of("type", "文本", "unit", "条", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0030");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "第 2 行计价配置的数据类型「文本」不在可选值中，请重新选择");
    }

    /** type/unit 在字典内 (语音转写/条) → 放行落库 */
    @Test
    void createLineInsideDictPersists() {
        String json = post("/api/project/create", Map.of(
                "name", "值域闸合规新建", "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-09-01",
                "stages", List.of("标注"),
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注"))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String code = read(json, "$.data.id", String.class);
        long pid = projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code)).getId();
        List<PrjPricingEntity> rows = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, pid)
                .isNull(PrjPricingEntity::getSupplierId));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getDataType()).isEqualTo("语音转写");
        assertThat(rows.get(0).getUnit()).isEqualTo("条");
    }

    /** 字典值集空 → 放行 (系统未初始化场景): 两字典行清空后, 字典外值也放行; finally 补回桩保幂等 */
    @Test
    void createWithEmptyDictValuesPasses() {
        try {
            jdbc.update("delete from sys_dict_data where dict_type in ('dataType', 'unit')");
            String json = post("/api/project/create", Map.of(
                    "name", "值域闸字典空放行新建", "customer", pool,
                    "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                    "started", "2026-09-01",
                    "stages", List.of("标注"),
                    "pricing", List.of(Map.of("type", "文本", "unit", "项", "stage", "标注"))));
            assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        } finally {
            seedDictStubs();
        }
    }
}
