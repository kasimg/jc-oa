package com.jc.oa;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 必填与展示统一 B1 (2026-10-19) · 项目 create 名单漏键归一: pms / bizOwners 键缺省在 create 上
 * 视同「一位都没选」, 走既有 {@link com.jc.oa.project.service.ProjectPersonnelGuard} 拒 PRJ-0016 /
 * PRJ-0017 —— 补的是「API 直调漏键借 update 的『缺省 = 保持现值』语义溜过必填闸」的洞
 * (页面路径 ProjNewModal 恒带三组键, 本来就不受影响)。
 *
 * <p>红线同批钉住: <b>update 链路的「漏带键 = 保持现值」partial 语义一个字节不动</b> ——
 * {@link ProjectPersonnelU04Test#absentListsKeepStoredValues} 与
 * {@link ProjectPersonnelU06Test#absentKeysLeaveLegacyRowsAlone} 既有两钉之外, 本类在
 * create→update 全键往返上再钉一遍。单值 pm 的塌缩兼容 (0921 老调用方形态) 在 create 上仍认:
 * 带 pm = 「名单这次真的在写」, 不算漏键。</p>
 */
public class ProjectCreatePersonnelRequiredTest extends ProjectPersonnelFixture {

    private String pool;

    @BeforeEach
    void seedBizPool() {
        pool = String.valueOf(personnelCustomerPool("林川"));
    }

    @Test
    @DisplayName("create 漏 pms 也漏 pm (只带 bizOwners) → PRJ-0016, 文案是甲方那句人话")
    void createWithoutPmsKeyRejectsAsPrj0016() {
        String json = postJson("/api/project/create", payload(null, "B1 漏负责人", pool,
                "\"bizOwners\":[\"林川\"],"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0016");
        assertThat(read(json, "$.message", String.class)).isEqualTo("项目负责人必填，至少选一位");
    }

    @Test
    @DisplayName("create 漏 bizOwners (带 pms) → PRJ-0017, 文案与显式空数组同一句")
    void createWithoutBizOwnersKeyRejectsAsPrj0017() {
        String json = postJson("/api/project/create", payload(null, "B1 漏商务", pool,
                "\"pms\":[\"沈枭雄\"],"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("PRJ-0017");
        assertThat(read(json, "$.message", String.class)).isEqualTo("商务负责人必填，至少选一位");
    }

    @Test
    @DisplayName("create pms 缺但单值 pm 带了人 → 塌缩兼容仍在, 不算漏键 (0921 老调用方形态)")
    void createWithSingleValuePmStillCollapses() {
        String json = postJson("/api/project/create", payload(null, "B1 单值负责人", pool,
                "\"pm\":\"沈枭雄\",\"bizOwners\":[\"林川\"],"));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.pms", List.class)).containsExactly("沈枭雄");
        assertThat(read(json, "$.data.pm", String.class)).isEqualTo("沈枭雄");
    }

    @Test
    @DisplayName("红线钉: create 带全键建行后, update 漏带 pms/bizOwners 两键 → 放行且名单保持现值")
    void updateWithoutListKeysKeepsStoredValues() {
        String code = read(postJson("/api/project/create", payload(null, "B1 往返项目", pool,
                "\"pms\":[\"沈枭雄\",\"赵一凡\"],\"bizOwners\":[\"林川\"],")), "$.data.id", String.class);
        String json = postJson("/api/project/update", payload(code, "B1 往返项目改名", pool, ""));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(projectRow(code)).containsEntry("name", "B1 往返项目改名")
                .as("update 漏键 = 保持现值, 必填闸只在 create 侧归一")
                .containsEntry("pms", List.of("沈枭雄", "赵一凡"))
                .containsEntry("bizOwners", List.of("林川"));
    }

    /** 前端 ProjNewModal/ProjEditDrawer 的载荷形状; lists 段 = 「这次真的在写的那几组」的键原文 */
    private static String payload(String id, String name, String customer, String lists) {
        return "{\"name\":\"" + name + "\"," + (id == null ? "" : "\"id\":\"" + id + "\",")
                + "\"customer\":\"" + customer + "\"," + lists
                + "\"started\":\"2026-09-01\",\"deadline\":\"\",\"accuracy\":\"\",\"insiders\":0,"
                + "\"stages\":[],\"tags\":[],\"pricing\":[]}";
    }
}
