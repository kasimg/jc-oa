package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 上线线 L05 后端切片 A: 支出分类<b>树</b> —— bootstrap 读键 expTree 形状 + 三条写链
 * (POST /api/exp/tree-add · tree-rename · tree-remove)。真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>钉四条事实: ① expTree 与 V18 灌入逐值对齐, 26 节点<b>深度优先</b>展平后与前端 EXP_TREE 同序
 * (派生视图 REIM_EXP_TREE 即报销定档下拉, 不因换水换序); ② 每次写后从 bootstrap 重读, 值还在才算落库;
 * ③ E 编码由服务端发号 (一级 E9 → E10; 子级只算直接子级尾号, E3 → E3-7 而非被孙级 E3-2-x 抢号);
 * ④ 删除闸口五句与文案照前端 expDeleteBlock 逐字。造的桩用 上线探针* 命名, @AfterEach 物理摘行。</p>
 */
public class ExpTreeWriteChainTest extends FinTestSupport {

    private static final String TREE_ADD = "/api/exp/tree-add";
    private static final String TREE_RENAME = "/api/exp/tree-rename";
    private static final String TREE_REMOVE = "/api/exp/tree-remove";

    /** V18 一级 6 枚 + 子级 20 枚, 深度优先展平后与前端 EXP_TREE 逐行同序 */
    private static final String[] SEED_TREE = {"E1", "E1-1", "E1-2", "E1-3", "E2", "E2-1", "E2-2",
            "E2-3", "E2-4", "E3", "E3-1", "E3-2", "E3-2-1", "E3-2-2", "E3-3", "E3-4", "E3-5", "E3-6",
            "E4", "E4-1", "E4-2", "E5", "E5-1", "E5-2", "E5-3", "E9"};

    @AfterEach
    void cleanProbeNodes() {
        jdbc.update("delete from exp_node where name like '上线探针%'");
        jdbc.update("delete from exp_node where code = 'E10' and name = '电费'");
        jdbc.update("delete from bank_flow where id between 9112 and 9112");
        jdbc.update("delete from bank_account where id between 9111 and 9111");
        jdbc.update("delete from reim_reimbursement where code = 'BX-L05-PROBE'");
    }

    /** 读键形状: 26 节点、编码即 id、pid 给父编码、sys 只在 E9、enabled 恒出布尔 */
    @Test
    void expTreeReadKeyMatchesV18SeedShape() {
        assertThat(rows("expTree")).isNotNull();
        assertThat(treeIds()).containsExactly(SEED_TREE);
        assertThat(nodeById("E3-2-1")).containsEntry("pid", "E3-2").containsEntry("name", "电费")
                .containsEntry("sys", false).containsEntry("enabled", true);
        assertThat(nodeById("E9")).containsEntry("pid", "").containsEntry("name", "其他")
                .containsEntry("sys", true);
        assertThat(rows("expTree")).allSatisfy(row -> assertThat(row).containsKeys("id", "pid", "name",
                "sys", "enabled"));
    }

    /**
     * 增 / 改名 / 删全链: 写后每步都从 bootstrap 重读 (硬刷新还看得到才算落库);
     * 写返回体 = 新整棵树, 与读键同形 (一次改动牵动派生视图的全路径文本, 整键覆写比拼单行不易漂)。
     */
    @Test
    void treeWritesLandInDbAndComeBackThroughBootstrap() {
        String added = post(TREE_ADD, "{\"pid\":\"\",\"name\":\"上线探针一级\"}");
        assertThat(read(added, "$.code", String.class)).isEqualTo("OK");
        // 服务端发号: 现存一级最大尾号 9 → E10 (深度优先里新的一级排最后)
        assertThat(read(added, "$.data[-1].id", String.class)).isEqualTo("E10");
        assertThat(read(added, "$.data[-1].pid", String.class)).isEmpty();
        assertThat(nodeById("E10")).containsEntry("name", "上线探针一级").containsEntry("sys", false);
        assertThat(rows("expTree")).hasSize(27);

        post(TREE_ADD, "{\"pid\":\"E3\",\"name\":\"上线探针子项\"}");
        // E3 的直接子级最大尾号是 6 → E3-7; 孙级 E3-2-1 / E3-2-2 的尾号不参与抢号
        assertThat(nodeById("E3-7")).containsEntry("pid", "E3").containsEntry("name", "上线探针子项");
        assertThat(rows("expTree")).hasSize(28);

        String renamed = post(TREE_RENAME, "{\"id\":\"E3-7\",\"name\":\"上线探针子项改\"}");
        assertThat(read(renamed, "$.code", String.class)).isEqualTo("OK");
        assertThat(nodeById("E3-7")).containsEntry("name", "上线探针子项改");
        assertThat(treeIds()).contains("E3-7");

        String removed = post(TREE_REMOVE, "{\"id\":\"E3-7\"}");
        assertThat(read(removed, "$.code", String.class)).isEqualTo("OK");
        assertThat(rowById("expTree", "E3-7")).isNull();
        assertThat(list(read(removed, "$.data", List.class))).hasSize(27);

        post(TREE_REMOVE, "{\"id\":\"E10\"}");
        assertThat(rows("expTree")).hasSize(26);
        assertThat(treeIds()).containsExactly(SEED_TREE);
    }

    /** 删除闸口五句: 系统条目 / 有子 / 被映射 / 被流水挂 / 被报销定档, 顺序与文案照前端 expDeleteBlock */
    @Test
    void removeGatesBlockSysChildrenMapFlowAndReimReference() {
        assertReject(TREE_REMOVE, "{\"id\":\"E9\"}", "EXP-0004", "「其他」是系统默认条目，不可删除、不可改名");
        assertReject(TREE_REMOVE, "{\"id\":\"E3\"}", "EXP-0005", "该节点还有子节点，只有空叶子才能删除");
        assertReject(TREE_REMOVE, "{\"id\":\"E1-1\"}", "EXP-0006", "已有备注映射指向该节点，先解除映射");

        insertAccount(9111, "镇江嘉创", "工商银行", "上线探针户", "100");
        insertFlow(9112, 9111, "2026-09-05", 1, "800", "业务招待", "某供应商", "E3-6", false);
        assertReject(TREE_REMOVE, "{\"id\":\"E3-6\"}", "EXP-0007", "已有银行流水记录挂在该节点上");

        insertReimProbe("E4-2");
        assertReject(TREE_REMOVE, "{\"id\":\"E4-2\"}", "EXP-0008", "已有报销单以该节点为用途");

        // 引用解除后同一节点即放行 (闸口是真查库, 不是写死的编号表)
        jdbc.update("delete from reim_reimbursement where code = 'BX-L05-PROBE'");
        post(TREE_ADD, "{\"pid\":\"E4\",\"name\":\"上线探针叶\"}");
        assertThat(read(post(TREE_REMOVE, "{\"id\":\"E4-3\"}"), "$.code", String.class)).isEqualTo("OK");
        assertThat(rowById("expTree", "E4-3")).isNull();
        assertThat(nodeById("E4-2")).isNotNull();
        assertThat(rows("expTree")).hasSize(26);
    }

    /** 必填 / 定位不到 / 同层重名 / 系统条目改名: 四个拒绝分支都不落库 */
    @Test
    void treeWritesRejectBlankNameUnknownCodeAndSiblingDup() {
        assertReject(TREE_ADD, "{\"pid\":\"\",\"name\":\"   \"}", "EXP-0002", "名称不能为空");
        assertReject(TREE_ADD, "{\"pid\":\"E99\",\"name\":\"上线探针\"}", "EXP-0001", "节点不存在");
        assertReject(TREE_ADD, "{\"pid\":\"E1\",\"name\":\"工资\"}", "EXP-0003", "同一层下已有同名节点");
        assertReject(TREE_RENAME, "{\"id\":\"E99\",\"name\":\"上线探针\"}", "EXP-0001", "节点不存在");
        assertReject(TREE_RENAME, "{\"id\":\"E1\",\"name\":\"  \"}", "EXP-0002", "名称不能为空");
        assertReject(TREE_RENAME, "{\"id\":\"E9\",\"name\":\"别的\"}", "EXP-0004",
                "「其他」是系统默认条目，不可删除、不可改名");
        assertReject(TREE_REMOVE, "{\"id\":\"\"}", "EXP-0001", "节点不存在");

        assertThat(rows("expTree")).hasSize(26);
        assertThat(nodeById("E1")).containsEntry("name", "生产成本-人工成本");
        assertThat(nodeById("E9")).containsEntry("name", "其他");
    }

    /**
     * V224 孤儿修复后的新一级「电费」: E3-2-1(电费) 历史上 parent_id 为空被库侧
     * uk_exp_node_sibling 当一级, 新增一级「电费」撞唯一冒 SYS-500; V224 挂回 E3-2 后
     * 同名一级放行落库 (服务端发号 E10)。
     */
    @Test
    void topLevelElectricityLandsAfterOrphanFix() {
        // 前置钉住: 孤儿已挂回 (V224 按 code 修), 编码判据早已正确, 这里钉库侧判据也对齐了
        assertThat(jdbc.queryForObject(
                "select parent_id is not null from exp_node where code = 'E3-2-1'", Boolean.class))
                .isTrue();
        String added = post(TREE_ADD, "{\"pid\":\"\",\"name\":\"电费\"}");
        assertThat(read(added, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(added, "$.data[-1].id", String.class)).isEqualTo("E10");
        assertThat(nodeById("E10")).containsEntry("name", "电费").containsEntry("pid", "");
        assertThat(rows("expTree")).hasSize(27);
    }

    /** 库侧同层重名兜底: 编码判据看不到的错位行 (parent_id 为空被库当一级) 撞
     * uk_exp_node_sibling 时, DupKeyGuard 折 EXP-0003 同句人话, 不冒 SYS-500 */
    @Test
    void siblingDupUkAtDbFoldsToFriendlyErrorNot500() {
        // 造错位行: 编码上是 E3 的子级 (应用层判据不把它算一级), parent_id 为空 (库侧判据当一级)
        jdbc.update("""
                insert into exp_node (code, name, parent_id) values ('E3-9', '上线探针级', NULL)
                """);
        // 新增一级同名: 应用层 directChildren("") 按 E 编码算放行 → insert 撞库侧唯一 → EXP-0003
        assertReject(TREE_ADD, "{\"pid\":\"\",\"name\":\"上线探针级\"}", "EXP-0003", "同一层下已有同名节点");
        assertThat(rows("expTree")).hasSize(27);
    }

    /** 动作式写: 原始 JSON 直发 (抓得住字段名漂移与形状错误), HTTP 恒 200 */
    private String post(String path, String body) {
        return postJson(path, body);
    }

    private void assertReject(String path, String body, String code, String message) {
        String json = post(path, body);
        assertThat(read(json, "$.code", String.class)).as("code 应为 %s, 实际=%s", code, json).isEqualTo(code);
        assertThat(read(json, "$.message", String.class)).isEqualTo(message);
    }

    private List<String> treeIds() {
        return rows("expTree").stream().map(r -> String.valueOf(r.get("id"))).toList();
    }

    private Map<String, Object> nodeById(String id) {
        return rowById("expTree", id);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        return (List<Object>) value;
    }

    /** 直插一张待财务报销 (占住该节点的定档用途, 触发 EXP-0008) */
    private void insertReimProbe(String nodeCode) {
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, amount, reason, node_id)
                OVERRIDING SYSTEM VALUE values (9113, 'BX-L05-PROBE', ?, '财务计算冒烟账号',
                    100.00, '上线探针报销', (select id from exp_node where code = ?))
                """, smokeUserId, nodeCode);
    }
}
