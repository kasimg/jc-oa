package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 资产写链 L20 集成测试 (契约 asset.md §2) —— /assets 页写链:
 * save(新增/编辑合一) / remove(有流转拦截+软删) / warn, 真 PG + 真实 HTTP + Session Cookie,
 * MockMvc=0 (审核链 AS5 已下线)。import 三口径与编号闸拆 {@link AssetImportChainTest}。
 * 手工登记流转端点已随 2026-10-20 收口退役 (原 flow 状态机逐格用例一并删; 流转登记走申请单
 * 五单钩子, 守卫与落账钉 {@link AssetFlowHookTest}, 维修闭环钉 {@link AssetRepairCloseChainTest})。
 *
 * <p>校验句与前端 assets.ts 逐字同源; 编号人工化: 建档手输 (空/超长/重复三拒, 重复含软删占号),
 * 导入编号列必读必判重; 返回体=写后整键 {assetItems, assetLogs}, import 加计数。</p>
 */
public class AssetWriteChainTest extends AssetTestSupport {

    private static final String SAVE = "/api/asset/save";
    private static final String REMOVE = "/api/asset/remove";
    private static final String WARN = "/api/asset/warn";

    @Test
    void saveInsertsWithManualCodeAndReturnsWholeKey() {
        String json = postJson(SAVE, """
                {"id":"","code":"手输-001","name":"冒烟测试笔记本","org":"总经办","cat":"BJBDN","model":"X1","sn":"SN-001",
                 "buyOn":"2026-10-04","price":8888,"lease":true,"leaseTo":"2027-10-04","useTo":"",
                 "place":"3楼","dept":"","project":"","note":""}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        // 返回体 = 写后整键两段; 新行在首部 (创建时间倒序, 批次6.5 裁决), 编号人工手输原样落库
        Map<String, Object> row = firstItem(read(json, "$.data", Map.class));
        assertThat(row.get("id")).isEqualTo("手输-001");
        // org 出键 = 部门 id 文本 (V325 提交部门名归一落库); cat 出键 = 字典行 id 文本 (S3 三认)
        assertThat(row).containsEntry("name", "冒烟测试笔记本")
                .containsEntry("org", deptId("SEED-GM"))
                .containsEntry("cat", dictRowId("assetCat", "BJBDN"))
                .containsEntry("price", 8888)
                .containsEntry("by", SMOKE_NAME);
        assertThat((String) row.get("at")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
        // AS6: 是否租赁/到期时间往返 (lease=true 落 leaseTo 键; warrantyTo 停止读写不出键)
        assertThat(row).containsEntry("lease", true).containsEntry("leaseTo", "2027-10-04")
                .containsEntry("useTo", "");
        assertThat(row).doesNotContainKeys("warrantyTo");
        // 真落库: bootstrap 重读还在 + 库侧 live 行 (不是回显)
        assertThat(rowById("assetItems", (String) row.get("id"))).isNotNull();
        String code = (String) row.get("id");
        Map<String, Object> db = jdbc.queryForMap(
                "select deleted, record_by from asset_item where code = ?", code);
        assertThat(db).containsEntry("deleted", false)
                .containsEntry("record_by", SMOKE_NAME);
    }

    @Test
    void saveGuardsNameOrgCatAndMissingRow() {
        loadV35();
        String base = "{\"id\":\"\",\"code\":\"%s\",\"name\":\"%s\",\"org\":\"%s\",\"cat\":\"%s\",\"buyOn\":\"2026-10-04\"}";
        assertThat(code(SAVE, base.formatted("NEW-1", "", "总经办", "BJBDN"))).isEqualTo("AST-0001");
        assertThat(code(SAVE, base.formatted("NEW-1", "x", "", "BJBDN"))).isEqualTo("AST-0002");
        assertThat(message(SAVE, base.formatted("NEW-1", "x", "分公司", "BJBDN")))
                .isEqualTo("使用部门「分公司」不在组织树里 —— 可选：" + deptNames());
        assertThat(code(SAVE, base.formatted("NEW-1", "x", "总经办", ""))).isEqualTo("AST-0003");
        assertThat(message(SAVE, base.formatted("NEW-1", "x", "总经办", "飞行器")))
                .isEqualTo("类别「飞行器」不在字典里 —— 可选：笔记本电脑 / 台式机 / 显示器 / 标注工位设备"
                        + " / 服务器 / 存储 / 手机 / 平板 / 办公家具 / 门禁 / 工牌 / 其他");
        // 负例钉: org 认部门 id/中文名 (V325), 字典旧码 ZGS/01 退役不认; cat 三认, 数字旧码 01 退役 —— 各折 AST-0005/0004
        assertThat(code(SAVE, base.formatted("NEW-1", "x", "01", "BJBDN"))).isEqualTo("AST-0005");
        assertThat(code(SAVE, base.formatted("NEW-1", "x", "总经办", "01"))).isEqualTo("AST-0004");
        assertThat(code(SAVE, base.formatted("NEW-1", "x", "总经办", "BJBDN").replace("\"id\":\"\"", "\"id\":\"野编号\"")))
                .isEqualTo("AST-0006");
        // 编号三闸 (编号人工化): 空白拒 / 超列宽 32 拒 / 占号拒 (软删行也占号)
        assertThat(code(SAVE, base.formatted(" ", "x", "总经办", "BJBDN"))).isEqualTo("AST-0023");
        assertThat(code(SAVE, base.formatted("X".repeat(33), "x", "总经办", "BJBDN"))).isEqualTo("AST-0024");
        assertThat(message(SAVE, base.formatted("ZC-2026-001", "x", "总经办", "BJBDN")))
                .isEqualTo("编号「ZC-2026-001」已经有一件了 —— 已删除的旧档也占号，请换一个");
        jdbc.update("update asset_item set deleted = true where code = 'AS0001'");
        assertThat(code(SAVE, base.formatted("AS0001", "x", "总经办", "BJBDN"))).isEqualTo("AST-0025");
        // 失败腿一律不落行 (台账 5 枚种子; 日志 6 条种子——本用例只发 save, 流转零增长)
        assertThat(count("asset_item")).isEqualTo(5);
        assertThat(count("asset_log")).isEqualTo(6);
    }

    @Test
    void saveEditOverwritesFieldsButKeepsCodeAndRecordFacts() {
        loadV35();
        String json = postJson(SAVE, """
                {"id":"ZC-2026-001","name":"改名后的笔记本","org":"总经办","cat":"BJBDN","model":"X1",
                 "sn":"ThinkPad X1 Carbon","buyOn":"2026-08-15","price":1000,"lease":false,
                 "leaseTo":"","useTo":"2028-01-31","place":"4楼","dept":"","project":"","note":"改过"}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        Map<String, Object> row = rowById("assetItems", "ZC-2026-001");
        assertThat(row).containsEntry("name", "改名后的笔记本").containsEntry("place", "4楼")
                .containsEntry("note", "改过")
                // 一物一码: code 不变; 建档事实 (by) 不动; AS6 购买行到期落 useTo 键
                .containsEntry("lease", false).containsEntry("useTo", "2028-01-31")
                .containsEntry("by", "孙黎");
        assertThat(jdbc.queryForObject(
                "select record_by from asset_item where code = 'ZC-2026-001'", String.class))
                .isEqualTo("孙黎");
    }

    @Test
    void removeZeroLogRowSoftDeletesAndSecondDeleteNotFound() {
        loadV35();
        // 载体用 01-04-2026-00001: 种子里零流转的档 (ZC 两枚带日志, 会被流转拦截)
        assertThat(code(REMOVE, "{\"id\":\"01-04-2026-00001\"}")).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select deleted from asset_item where code = '01-04-2026-00001'", Boolean.class)).isTrue();
        assertThat(rowById("assetItems", "01-04-2026-00001")).isNull();
        // 再删 → AST-0006 (软删行定位不到 live 行, 不悄悄装成功)
        assertThat(code(REMOVE, "{\"id\":\"01-04-2026-00001\"}")).isEqualTo("AST-0006");
    }

    @Test
    void removeBlocksByLogCountWithDynamicSentence() {
        loadV35();
        // 载体 01-04-2026-00001 种子零流转, 直插 1 条后「有 N 条」动态段可精确断言
        jdbc.update("""
                insert into asset_log (asset_code, kind, who, note, operator_name, created_at)
                values ('01-04-2026-00001', 1, '陈珊', NULL, '孙黎', TIMESTAMPTZ '2026-09-16 00:00:00')
                """);
        String blocked = postJson(REMOVE, "{\"id\":\"01-04-2026-00001\"}");
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("AST-0011");
        assertThat(read(blocked, "$.message", String.class)).isEqualTo(
                "「戴尔标注工作站」有 1 条流转记录，删掉之后这些记录会指向一件不存在的资产"
                        + " —— 报废 / 丢失请登记流转，不要删台账");
        assertThat(count("asset_item")).isEqualTo(5);
    }

    @Test
    void warnSaveSyncsRowsBySubmittedSet() {
        // AS6 库存预警配置: 整组提交按提交集同步 —— 提交集外删行, minQty null = 不预警。
        // S3 起主键 = 字典行 id: 提交 dict_code 走归一三认落行 id (W2 前端换 id 面前的兼容轨)
        String bjId = dictRowId("assetCat", "BJBDN");
        String tsjId = dictRowId("assetCat", "TSJ");
        String json = postJson(WARN, "{\"rows\":[{\"assetCat\":\"BJBDN\",\"minQty\":3},{\"assetCat\":\"TSJ\",\"minQty\":null}]}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.assetWarn", List.class)).hasSize(2);
        assertThat(jdbc.queryForMap("select min_qty from asset_warn_cfg where asset_cat = ?", bjId))
                .containsEntry("min_qty", 3);
        assertThat(jdbc.queryForObject(
                "select min_qty from asset_warn_cfg where asset_cat = ?", Integer.class, tsjId)).isNull();
        // bootstrap 第三键随保存可见 (行序 = 主键文本升序, id 随 identity 漂移不钉顺序)
        assertThat(rows("assetWarn")).extracting(r -> r.get("assetCat")).containsExactlyInAnyOrder(bjId, tsjId);
        // 再保存只提交一类: 另一行被清 (字典删类保存时一并清行的同步语义); 重复同键 upsert 不撞主键
        postJson(WARN, "{\"rows\":[{\"assetCat\":\"BJBDN\",\"minQty\":5}]}");
        assertThat(jdbc.queryForMap("select min_qty from asset_warn_cfg where asset_cat = ?", bjId))
                .containsEntry("min_qty", 5);
        assertThat(jdbc.queryForObject("select count(*) from asset_warn_cfg", Long.class)).isEqualTo(1L);
        postJson(WARN, "{\"rows\":[{\"assetCat\":\"BJBDN\",\"minQty\":7}]}");
        assertThat(jdbc.queryForObject("select count(*) from asset_warn_cfg", Long.class)).isEqualTo(1L);
        // 防御校验: 类别留空 / 认不出 / 最低值负数 → AST-0015, 零写入
        assertThat(code(WARN, "{\"rows\":[{\"assetCat\":\" \",\"minQty\":1}]}")).isEqualTo("AST-0015");
        assertThat(code(WARN, "{\"rows\":[{\"assetCat\":\"飞行器\",\"minQty\":1}]}")).isEqualTo("AST-0015");
        assertThat(code(WARN, "{\"rows\":[{\"assetCat\":\"BJBDN\",\"minQty\":-1}]}")).isEqualTo("AST-0015");
        assertThat(jdbc.queryForObject("select min_qty from asset_warn_cfg where asset_cat = ?",
                Integer.class, bjId)).isEqualTo(7);
    }

    /** AB2 维修完成闭环: 登记「修复」同事务把该资产在修维修记录置已完成+done_on=登记日,
     *  行事实与已完成历史行/他资产行不牵连 —— 用例与幂等/bootstrap 腿拆 {@link AssetRepairCloseChainTest} */
    // flow 腿复用常量: 最近一次 flow 的返回体断言锚点 (见用例内赋值); 创建时间倒序 → 新行在首部
    private Map<String, Object> firstItem(Map<String, Object> key) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) key.get("assetItems");
        return items.get(0);
    }

    private String code(String path, String body) {
        return read(postJson(path, body), "$.code", String.class);
    }

    private String message(String path, String body) {
        return read(postJson(path, body), "$.message", String.class);
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("select count(*) from " + table, Long.class);
        return value == null ? 0 : value;
    }
}
