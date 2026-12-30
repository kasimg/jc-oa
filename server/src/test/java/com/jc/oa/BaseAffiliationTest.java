package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.base.service.support.BaseAffiliationSupport;
import com.jc.oa.common.web.BizException;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 基地挂靠判定单源 + 写入侧挂靠链闸 (base-expense 定案 11)。
 *
 * <p>判定: 部门沿父链上溯, 首个挂基地节点命中即停; 链上多挂 = BASE-1037 报错不猜测;
 * 未挂接/查无/无命中 = null。挂靠闸: 挂接节点祖先链与子树均无其他基地 (BASE-1038/1039),
 * 兄弟节点与未挂接放行。链路形状 (普通部门→边界叶→边界中→根 + 中节点的兄弟边界) 用 jdbc
 * 直插组织行与基地行模拟 —— 写入口已有边界不嵌套 (ORG-1105) 与挂靠链闸, 嵌套脏形状只能
 * 直插造出 (存量清查口径同)。</p>
 */
class BaseAffiliationTest extends BaseTestSupport {

    private static final long CHAIN_ROOT = 919001L;
    private static final long CHAIN_MID = 919002L;
    private static final long CHAIN_LEAF = 919003L;
    private static final long PLAIN_DEEP = 919004L;
    private static final long CHAIN_SIBLING = 919005L;

    private static final String BASE_CODE_MID = "BASE-CH-M";
    private static final String BASE_CODE_LEAF = "BASE-CH-L";

    @Autowired
    private BaseAffiliationSupport affiliation;

    @BeforeEach
    void seedDeptChain() {
        jdbc.update("delete from hros_department where id between 919001 and 919005");
        dept(CHAIN_ROOT, "链根部门", 2, null);
        dept(CHAIN_MID, "链中子公司", 6, CHAIN_ROOT);
        dept(CHAIN_LEAF, "链叶子公司", 6, CHAIN_MID);
        dept(PLAIN_DEEP, "深部普通部门", 2, CHAIN_LEAF);
        dept(CHAIN_SIBLING, "旁支子公司", 6, CHAIN_ROOT);
    }

    @AfterEach
    void cleanDeptChain() {
        jdbc.update("delete from hros_department where id between 919001 and 919005");
    }

    @Test
    void resolve_nearestAttachedNodeWinsAlongChain() {
        long leafBase = attachBase(CHAIN_LEAF, BASE_CODE_LEAF, "叶子链基地");
        assertThat(affiliation.resolve(PLAIN_DEEP)).isEqualTo(leafBase);
        assertThat(affiliation.resolve(CHAIN_LEAF)).isEqualTo(leafBase);
        jdbc.update("delete from base_info where code = ?", BASE_CODE_LEAF);
        long midBase = attachBase(CHAIN_MID, BASE_CODE_MID, "中部链基地");
        assertThat(affiliation.resolve(PLAIN_DEEP)).isEqualTo(midBase);
        assertThat(affiliation.resolve(CHAIN_ROOT)).isNull();
    }

    @Test
    void resolve_multiAttachedChain_throwsDirtyData() {
        attachBase(CHAIN_MID, BASE_CODE_MID, "中部链基地");
        attachBase(CHAIN_LEAF, BASE_CODE_LEAF, "叶子链基地");
        assertThatThrownBy(() -> affiliation.resolve(PLAIN_DEEP))
                .isInstanceOfSatisfying(BizException.class, e -> {
                    assertThat(e.getErrorCode().code()).isEqualTo("BASE-1037");
                    assertThat(e.getMessage()).contains(BASE_CODE_LEAF, BASE_CODE_MID);
                });
    }

    @Test
    void resolve_nullDept_unknownDept_andNoHit_yieldNull() {
        assertThat(affiliation.resolve(null)).isNull();
        assertThat(affiliation.resolve(919999L)).isNull();
        assertThat(affiliation.resolve(PLAIN_DEEP)).isNull();
        attachBase(null, "BASE-CH-N", "未挂接基地");
        assertThat(affiliation.resolve(PLAIN_DEEP)).isNull();
    }

    @Test
    void resolve_cycleInParentChain_stopsWithoutLoop() {
        long leafBase = attachBase(CHAIN_LEAF, BASE_CODE_LEAF, "叶子链基地");
        jdbc.update("update hros_department set parent_id = ? where id = ?",
                PLAIN_DEEP, CHAIN_ROOT);
        assertThat(affiliation.resolve(PLAIN_DEEP)).isEqualTo(leafBase);
    }

    @Test
    void save_rejectsBaseUnderAttachedAncestor() {
        attachBase(CHAIN_MID, BASE_CODE_MID, "中部链基地");
        String json = postAs(pmCookie, BASE_SAVE,
                Map.of("name", "下级新基地", "deptId", CHAIN_LEAF, "status", 1));
        assertThat(code(json)).isEqualTo("BASE-1038");
    }

    @Test
    void save_rejectsBaseAboveAttachedDescendant() {
        attachBase(CHAIN_LEAF, BASE_CODE_LEAF, "叶子链基地");
        String json = postAs(pmCookie, BASE_SAVE,
                Map.of("name", "上级新基地", "deptId", CHAIN_MID, "status", 1));
        assertThat(code(json)).isEqualTo("BASE-1039");
    }

    @Test
    void save_allowsSiblingBranch_andRejectsUnattached() {
        attachBase(CHAIN_LEAF, BASE_CODE_LEAF, "叶子链基地");
        String sibling = postAs(pmCookie, BASE_SAVE,
                Map.of("name", "旁支新基地", "deptId", CHAIN_SIBLING, "status", 1));
        assertThat(code(sibling)).isEqualTo("OK");
        // 基地优化 A: 不挂节点的建档走口已拦 (BASE-1041); 存量未挂接行仍能读出 (桩在上方用例里直插)
        String unattached = postAs(pmCookie, BASE_SAVE,
                Map.of("name", "未挂接基地", "status", 1));
        assertThat(code(unattached)).isEqualTo("BASE-1041");
    }

    /** 组织节点桩 (id/name/category/status/parentId; 缺则插) */
    private void dept(long id, String name, int category, Long parentId) {
        jdbc.update("""
                insert into hros_department (id, name, category, status, parent_id)
                OVERRIDING SYSTEM VALUE select ?, ?, ?, 2, ?
                where not exists (select 1 from hros_department where id = ?)
                """, id, name, category, parentId, id);
    }

    /** 基地行桩 (jdbc 直插 = 模拟存量/脏数据, 绕开写入口挂靠闸) */
    private long attachBase(Long deptId, String code, String name) {
        jdbc.update("insert into base_info (dept_id, code, name, status) values (?, ?, ?, 1)",
                deptId, code, name);
        return jdbc.queryForObject("select id from base_info where code = ?", Long.class, code);
    }
}
