package com.jc.oa;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 边界防嵌套守卫集成测试 (permission-governance §12.3, ORG-1105):
 * 边界类型节点 (hros_org_type 分支机构5/子公司6/分公司7) 的祖先链不得再有边界节点 ——
 * 保证边界子树互不重叠, 分公司数据域 (B 刀) 的手动清单并集无歧义。
 * 夹具走 BND-% 段自建自清; V163 种子树 (基地运营部 SEED-BASEOPS 下六边界) 只读做反例。
 */
@Tag("data-safety")
class OrgBoundaryGuardTest extends OrgExcelTestSupport {

    private static final String SAVE = "/api/org/department/save";

    @BeforeEach
    void clearBoundaryFixtures() {
        jdbc.update("delete from hros_department where serial_no like 'BND-%'");
    }

    /** 种子反例: 边界 (镇江保密区, 分支机构5) 下挂边界 (子公司6) → ORG-1105 且不落库 */
    @Test
    void boundaryUnderBoundaryRejected() {
        String resp = post(SAVE, Map.of("name", "嵌套冒烟子公司", "serialNo", "BND-NEST",
                "parentId", String.valueOf(deptId("SEED-ZJK")), "category", 6));
        assertThat(code(resp)).isEqualTo("ORG-1105");
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_department where serial_no = 'BND-NEST'", Long.class))
                .isEqualTo(0L);
    }

    /** 边界下挂普通部门放行 (边界子树内正常扩组织) */
    @Test
    void plainUnderBoundaryOk() {
        String resp = post(SAVE, Map.of("name", "保密区运营组", "serialNo", "BND-PLAIN",
                "parentId", String.valueOf(deptId("SEED-ZJK")), "category", 2));
        assertThat(code(resp)).isEqualTo("OK");
    }

    /** 普通部下先挂边界子, 再把父翻成边界 → ORG-1105 (改类型方向) */
    @Test
    void flipPlainToBoundaryWithBoundaryChildRejected() {
        assertThat(code(post(SAVE, Map.of("name", "翻转冒烟部", "serialNo", "BND-FLIP-P"))))
                .isEqualTo("OK");
        long parent = deptId("BND-FLIP-P");
        assertThat(code(post(SAVE, Map.of("name", "翻转冒烟子公司", "serialNo", "BND-FLIP-C",
                "parentId", String.valueOf(parent), "category", 6)))).isEqualTo("OK");
        String flip = post(SAVE, Map.of("id", String.valueOf(parent), "name", "翻转冒烟部",
                "serialNo", "BND-FLIP-P", "category", 5));
        assertThat(code(flip)).isEqualTo("ORG-1105");
    }

    /** 自建边界移挂到另一边界之下 → ORG-1105 (改挂方向); 移到普通父下放行 */
    @Test
    void moveBoundaryUnderBoundaryRejectedButPlainOk() {
        assertThat(code(post(SAVE, Map.of("name", "移挂冒烟部", "serialNo", "BND-MV-P"))))
                .isEqualTo("OK");
        long plain = deptId("BND-MV-P");
        long bA = createBoundary("BND-MV-A", "移挂冒烟子公司甲");
        long bB = createBoundary("BND-MV-B", "移挂冒烟子公司乙");

        assertThat(code(post(SAVE, Map.of("id", String.valueOf(bB), "name", "移挂冒烟子公司乙",
                "serialNo", "BND-MV-B", "parentId", String.valueOf(bA), "category", 6))))
                .isEqualTo("ORG-1105");
        assertThat(code(post(SAVE, Map.of("id", String.valueOf(bB), "name", "移挂冒烟子公司乙",
                "serialNo", "BND-MV-B", "parentId", String.valueOf(plain), "category", 6))))
                .isEqualTo("OK");
    }

    /** 边界翻成普通放行 (收敛不拦); 边界改名 (类型不变) 不误伤 */
    @Test
    void boundaryFlipToPlainAndRenameOk() {
        long boundary = createBoundary("BND-FP", "转普冒烟子公司");
        assertThat(code(post(SAVE, Map.of("id", String.valueOf(boundary), "name", "转普冒烟部",
                "serialNo", "BND-FP", "category", 2)))).isEqualTo("OK");
    }

    private long createBoundary(String serialNo, String name) {
        assertThat(code(post(SAVE, Map.of("name", name, "serialNo", serialNo, "category", 6))))
                .isEqualTo("OK");
        return deptId(serialNo);
    }
}
