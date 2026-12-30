package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 上线线 L05 后端切片 B: 支出分类<b>配置</b> —— bootstrap 读键 expMap / costHook 形状 + 三条写链
 * (POST /api/exp/map-save · map-remove · hook-save)。真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>钉四条事实: ① expMap 十行逐值对 V18 (只比内容不比行序 —— seed 是 VALUES JOIN exp_node 灌的,
 * 落库序不由本仓保证); ② costHook 是「两枚挂点 + 留痕」的复合键, 库里缺行回空串
 * (前端 costHooks() 对空值回落默认挂点); ③ 校验句照前端 checkExpMap / checkHooks 逐字;
 * ④ 挂点<b>只写差异</b>, 每改一枚落一行 cost_hook_log (V18 列形状; 前端 mock 把两枚并成一行 unshift,
 * 差集已登记契约 fin.md §6)。造的桩用 上线探针* 命名, @AfterEach 清行并把挂点复原 E2-4 / E1-1。</p>
 */
public class ExpConfigWriteChainTest extends FinTestSupport {

    private static final String MAP_SAVE = "/api/exp/map-save";
    private static final String MAP_REMOVE = "/api/exp/map-remove";
    private static final String HOOK_SAVE = "/api/exp/hook-save";

    @AfterEach
    void cleanProbeConfig() {
        jdbc.update("delete from exp_note_map where note like '上线探针%'");
        jdbc.update("delete from exp_node where name like '上线探针%'");
        cleanTables("cost_hook_log");
        jdbc.update("update cost_hook set node_id = (select id from exp_node where code = 'E2-4') "
                + "where hook_key = 'settle'");
        jdbc.update("update cost_hook set node_id = (select id from exp_node where code = 'E1-1') "
                + "where hook_key = 'salary'");
    }

    /** 读键形状: expMap 十行 note→E 编码, costHook 两枚挂点 + 空留痕 */
    @Test
    void configReadKeysMatchV18SeedShape() {
        List<Map<String, Object>> maps = rows("expMap");
        assertThat(rawObject("costHook")).isNotNull(); // B9b: 原全量 tables 键在场断言翻端点在轨
        assertThat(maps).hasSize(10);
        assertThat(maps).extracting(m -> String.valueOf(m.get("id"))).allMatch(id -> id.matches("M\\d+"));
        assertThat(mapPairs()).isEqualTo(Map.of("工资", "E1-1", "服务费", "E2-1",
                "费用报销", "E3", "技术服务费", "E2-2", "差旅费报销", "E3-5", "房租", "E3-1",
                "电费", "E3-2-1", "水费", "E3-2-2", "物业", "E3-3", "手续费", "E4-1"));

        Map<String, Object> hook = hookState();
        assertThat(hook).containsEntry("settle", "E2-4").containsEntry("salary", "E1-1");
        assertThat(hook.get("logs")).isInstanceOf(List.class);
        assertThat(list(hook.get("logs"))).isEmpty();
    }

    /** 映射新增 → 编辑 → 删除, 三步各从 bootstrap 重读; 写返回体是整表 (与 expMap 读键同形) */
    @Test
    void noteMapSaveEditsAndRemovesReturningWholeKey() {
        String created = post(MAP_SAVE, "{\"id\":\"\",\"note\":\"上线探针备注\",\"node\":\"E3-6\"}");
        assertThat(read(created, "$.code", String.class)).isEqualTo("OK");
        assertThat(list(read(created, "$.data", List.class))).hasSize(11);
        assertThat(rows("expMap")).hasSize(11);
        assertThat(mapPairs()).containsEntry("上线探针备注", "E3-6");
        String id = probeMapId("上线探针备注");

        post(MAP_SAVE, "{\"id\":\"" + id + "\",\"note\":\"上线探针备注改\",\"node\":\"E4-2\"}");
        assertThat(rows("expMap")).hasSize(11);
        assertThat(mapPairs()).containsEntry("上线探针备注改", "E4-2");
        assertThat(rowById("expMap", id)).containsEntry("note", "上线探针备注改");
        assertThat(probeMapId("上线探针备注改")).isEqualTo(id);

        assertThat(read(post(MAP_REMOVE, "{\"id\":\"" + id + "\"}"), "$.code", String.class)).isEqualTo("OK");
        assertThat(rows("expMap")).hasSize(10);
        assertThat(rowById("expMap", id)).isNull();
    }

    /** 映射五句照前端 checkExpMap, 另加行编号对不上两句 (拿别处删掉的 M1 再保存不该悄悄建单) */
    @Test
    void noteMapWritesRejectFrontendSentences() {
        assertReject(MAP_SAVE, "{\"id\":\"\",\"node\":\"E3-6\"}", "EXP-0009", "银行流水备注必填（如「技术服务费」）");
        assertReject(MAP_SAVE, "{\"id\":\"\",\"note\":\"上线探针备注\"}", "EXP-0010", "映射到的节点必选");
        assertReject(MAP_SAVE, "{\"id\":\"\",\"note\":\"上线探针备注\",\"node\":\"ZZ\"}", "EXP-0011",
                "这个节点已经不在分类树里了");
        assertReject(MAP_SAVE, "{\"id\":\"\",\"note\":\"上线探针备注\",\"node\":\"E3\"}", "EXP-0012",
                "「生产成本-管理成本」下面还有子分类 —— 映射只能指到末级分类，"
                        + "指到中间节点等于把它下面一整支的支出都归到它头上");
        assertReject(MAP_SAVE, "{\"id\":\"\",\"note\":\"工资\",\"node\":\"E3-6\"}", "EXP-0013",
                "已经有一条「工资」了 —— 同一段备注配两条规则，谁生效要看谁更长，实际是谁也说不清");
        assertReject(MAP_SAVE, "{\"id\":\"M999\",\"note\":\"上线探针备注\",\"node\":\"E3-6\"}", "EXP-0014",
                "备注映射不存在或已删除");
        assertReject(MAP_SAVE, "{\"id\":\"EX-offline\",\"note\":\"上线探针备注\",\"node\":\"E3-6\"}", "EXP-0014",
                "备注映射不存在或已删除");
        assertReject(MAP_REMOVE, "{\"id\":\"M999\"}", "EXP-0014", "备注映射不存在或已删除");
        assertReject(MAP_REMOVE, "{\"id\":\"\"}", "EXP-0014", "备注映射不存在或已删除");

        assertThat(rows("expMap")).hasSize(10);
    }

    /** 挂点只写差异: 两枚各一行留痕、原值→新值全路径由服务端现算、重复提交空操作 */
    @Test
    void hookSaveWritesOnlyDifferencesAndLogsOneRowPerHook() {
        String moved = post(HOOK_SAVE, "{\"settle\":\"E2-1\",\"salary\":\"E1-2\"}");
        assertThat(read(moved, "$.data.settle", String.class)).isEqualTo("E2-1");
        assertThat(read(moved, "$.data.salary", String.class)).isEqualTo("E1-2");
        assertThat(hookState()).containsEntry("settle", "E2-1").containsEntry("salary", "E1-2");

        List<?> logs = list(read(moved, "$.data.logs", List.class));
        assertThat(logs).hasSize(2);
        // 每枚一行 (V18 hook_key/from_code/to_code 的形状), 倒序 = 后写的工资挂点在前
        assertThat(logText(logs, 0)).isEqualTo("工资挂点：生产成本-人工成本 / 工资 → 生产成本-人工成本 / 社保");
        assertThat(logText(logs, 1)).isEqualTo("结算挂点：生产成本-项目成本 / 外协采购 → 生产成本-项目成本 / 标注服务费");
        assertThat(read(moved, "$.data.logs[0].who", String.class)).isEqualTo(SMOKE_NAME);
        assertThat(read(moved, "$.data.logs[0].at", String.class)).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}");

        // 同一组值再存一次 = 空操作 (不重写挂点、不补留痕)
        String again = post(HOOK_SAVE, "{\"settle\":\"E2-1\",\"salary\":\"E1-2\"}");
        assertThat(list(read(again, "$.data.logs", List.class))).hasSize(2);
        assertThat(count("cost_hook_log")).isEqualTo(2L);

        // 只改一枚: 另一枚原样回, 留痕只多那一行
        String one = post(HOOK_SAVE, "{\"settle\":\"E2-4\",\"salary\":\"E1-2\"}");
        assertThat(read(one, "$.data.settle", String.class)).isEqualTo("E2-4");
        assertThat(read(one, "$.data.salary", String.class)).isEqualTo("E1-2");
        assertThat(count("cost_hook_log")).isEqualTo(3L);
        assertThat(logText(list(read(one, "$.data.logs", List.class)), 0))
                .isEqualTo("结算挂点：生产成本-项目成本 / 标注服务费 → 生产成本-项目成本 / 外协采购");
    }

    /** 挂点缺键 / 指向不存在 / 指向已停用三种拒绝, 且拒绝时一个字节都不落 */
    @Test
    void hookSaveRejectsUnknownDisabledAndMissingNode() {
        assertReject(HOOK_SAVE, "{\"settle\":\"E2-4\"}", "EXP-0015", "工资挂点指向的节点不存在：（空）");
        assertReject(HOOK_SAVE, "{\"settle\":\"ZZ\",\"salary\":\"E1-1\"}", "EXP-0015",
                "结算挂点指向的节点不存在：ZZ");

        // 停用节点: 本域没有停用动作 (页面只给增删改), 直插探针叶再库里置 enabled=false
        post("/api/exp/tree-add", "{\"pid\":\"E3\",\"name\":\"上线探针停用\"}");
        jdbc.update("update exp_node set enabled = false where code = 'E3-7'");
        assertReject(HOOK_SAVE, "{\"settle\":\"E3-7\",\"salary\":\"E1-1\"}", "EXP-0016",
                "节点「上线探针停用」已停用，不能作为结算挂点");

        assertThat(hookState()).containsEntry("settle", "E2-4").containsEntry("salary", "E1-1");
        assertThat(count("cost_hook_log")).isZero();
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

    /** note → node 编码 (映射表内容, 与行序无关) */
    private Map<String, String> mapPairs() {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map<String, Object> row : rows("expMap")) {
            out.put(String.valueOf(row.get("note")), String.valueOf(row.get("node")));
        }
        return out;
    }

    private String probeMapId(String note) {
        return rows("expMap").stream()
                .filter(r -> note.equals(r.get("note")))
                .map(r -> String.valueOf(r.get("id")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("expMap 里没有备注 " + note));
    }

    private Map<String, Object> hookState() {
        Object value = rawObject("costHook");
        assertThat(value).as("costHook 应是复合对象而非数组, 实际=%s", value).isInstanceOf(Map.class);
        return map(value);
    }

    private String logText(List<?> logs, int index) {
        return String.valueOf(map(logs.get(index)).get("what"));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        return (List<Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        return (Map<String, Object>) value;
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("select count(*) from " + table, Long.class);
        return value == null ? 0L : value;
    }
}
