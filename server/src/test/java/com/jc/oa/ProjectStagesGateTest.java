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
 * 项目域写契约测试 · 验收环节闸 (PRJ-0026/0027/0028): 不变式 = 环节集合 ⊇ 自身行 stage 全集,
 * 环节空只拦计价配置创建 (环节空本身合法)。create 带客户侧计价行: 环节空 → 0026, 行 stage 越界
 * → 0027 (stage 空串自完整性闸上线起划归 0029, 完整性先于环节); update: merged 环节 (漏带保留库里
 * = jsonPatch 暗病修复) vs 自身行 —— 带行判行, 漏带行对库里有行判 (0028), 库里无行不判。
 * 放行侧合规路径见本类后两用例。 (B1 起 create 必带商务名单 —— 0026/0027 拒判在人员闸之前
 * 不受影响, 合规新建挂夹具客户池。)
 */
public class ProjectStagesGateTest extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedBizPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    @Test
    void createWithPricingButNoStagesRejectsAsPrj0026() {
        String json = post("/api/project/create", Map.of(
                "name", "环节闸未勾环节新建", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 10))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0026");
        assertThat(read(json, "$.message", String.class)).isEqualTo("请先勾选验收环节，再添加计价配置");
    }

    @Test
    void createLineStageOutsideOrBlankRejectsAsPrj0027WithValue() {
        String outside = post("/api/project/create", Map.of(
                "name", "环节闸越界新建", "pm", "沈枭雄", "started", "2026-09-01",
                "stages", List.of("标注"),
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "质检", "ap", 10))));
        assertThat(read(outside, "$.code", String.class)).isEqualTo("PRJ-0027");
        assertThat(read(outside, "$.message", String.class)).isEqualTo(
                "计价配置的验收环节「质检」为空或不在项目验收环节中，请先勾选该环节或调整计价配置");
        // 行 stage 空串已划归 PRJ-0029 (完整性闸先于环节闸, 定案4: 0027 仅剩越界场景), 报缺失字段「项目环节」
        String blank = post("/api/project/create", Map.of(
                "name", "环节闸空环节新建", "pm", "沈枭雄", "started", "2026-09-01",
                "stages", List.of("标注"),
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "", "ap", 10))));
        assertThat(read(blank, "$.code", String.class)).isEqualTo("PRJ-0029");
        assertThat(read(blank, "$.message", String.class)).isEqualTo(
                "第 1 行计价配置未填写完整：项目环节，请完善或删除该行");
    }

    @Test
    void updateRemovingReferencedStageWithoutPricingRejectsAsPrj0028AndKeepsRows() {
        String code = insertProject("ST-GATE-1", "环节闸移除被引用环节", 1, null);
        long pid = pidOf(code);
        insertSelfItem(pid, "语音转写", "条", "标注");
        String json = post("/api/project/update", Map.of(
                "id", code, "name", "环节闸移除被引用环节", "pm", "沈枭雄", "started", "2026-09-01",
                "stages", List.of("实施")));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0028");
        assertThat(read(json, "$.message", String.class)).isEqualTo(
                "验收环节「标注」已被计价配置引用，不能移除。如需调整：先新增对应新环节的计价配置，"
                        + "删除引用该环节的旧计价配置后，再移除该环节");
        // 拒在写库前: 库里环节与自身行原样不动
        assertThat(projectOf(code).getAcceptanceStages()).isEqualTo("[\"标注\"]");
        assertThat(selfRows(pid)).hasSize(1);
    }

    /** jsonPatch 暗病修复的行为钉: update 漏带 stages/tags → 库里现值保留, 不再被覆写成 [] */
    @Test
    void updateOmittingStagesKeepsStoredStagesAndTags() {
        String code = insertProject("ST-GATE-2", "环节闸漏带环节维护", 1, null);
        jdbc.update("update prj_project set tags = '[\"短视频\"]'::jsonb where code = ?", code);
        String json = post("/api/project/update", Map.of(
                "id", code, "name", "环节闸漏带环节维护", "pm", "沈枭雄", "started", "2026-09-01"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        PrjProjectEntity row = projectOf(code);
        assertThat(row.getAcceptanceStages()).isEqualTo("[\"标注\"]");
        assertThat(row.getTags()).isEqualTo("[\"短视频\"]");
    }

    @Test
    void createWithStageInsideStagesPersists() {
        String json = post("/api/project/create", Map.of(
                "name", "环节闸合规新建", "customer", pool,
                "pms", List.of("沈枭雄"), "bizOwners", List.of("林川"),
                "started", "2026-09-01",
                "stages", List.of("标注", "质检"),
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "质检", "ap", 10))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String code = read(json, "$.data.id", String.class);
        assertThat(projectOf(code).getAcceptanceStages()).isEqualTo("[\"标注\", \"质检\"]");
        List<PrjPricingEntity> rows = selfRows(pidOf(code));
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStage()).isEqualTo("质检");
    }

    /** merged 环节取库里值: 漏带 stages + 带合规自身行 → 放行, 环节与行都保持 */
    @Test
    void updateOmittingStagesWithCompliantLinesPasses() {
        String code = insertProject("ST-GATE-3", "环节闸漏带环节带合规行", 1, null);
        long pid = pidOf(code);
        insertSelfItem(pid, "语音转写", "条", "标注");
        String json = post("/api/project/update", Map.of(
                "id", code, "name", "环节闸漏带环节带合规行", "pm", "沈枭雄", "started", "2026-09-01",
                "pricing", List.of(Map.of("type", "语音转写", "unit", "条", "stage", "标注", "ap", 12))));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(projectOf(code).getAcceptanceStages()).isEqualTo("[\"标注\"]");
        List<PrjPricingEntity> rows = selfRows(pid);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).getStage()).isEqualTo("标注");
    }

    private long pidOf(String code) {
        return projectOf(code).getId();
    }

    private PrjProjectEntity projectOf(String code) {
        return projectMapper.selectOne(Wrappers.<PrjProjectEntity>lambdaQuery()
                .eq(PrjProjectEntity::getCode, code));
    }

    private List<PrjPricingEntity> selfRows(long projectId) {
        return pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId));
    }
}
