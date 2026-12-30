package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 公司账户写链 L07 集成测试 (契约 fin.md §2) —— /coacct 页两处写链:
 * 账户新增/编辑 (/api/coacct/save) 与删除 (/api/coacct/remove),
 * 真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>save 返回体 = bootstrap coAccounts 行逐键同形; 校验五句与前端 coaccts.ts 逐字同源;
 * 删除走软删 (BaseEntity @TableLogic), V224 起 uk_co_account_no 是 live 行部分唯一索引,
 * 软删行不占号、删后重录同号成功; 应用层查重与落库间并发窗撞唯一折 COA-0004 同句人话;
 * 引用拦截照前端 coAcctDeleteBlock 的「主体 · 银行」降级长句。</p>
 */
public class CoAcctWriteChainTest extends FinTestSupport {

    private static final String SAVE = "/api/coacct/save";
    private static final String REMOVE = "/api/coacct/remove";

    @Test
    void saveInsertsReturnsWholeKeyAndLogsCreation() {
        String json = post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"工商银行","acctNo":"1101 2340 0999 0001",
                 "kind":"普通账户"}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        // 返回体 = 写后整键 coAccounts; 新行在首部 (创建时间倒序, 批次6.5 裁决)
        List<Map<String, Object>> key = read(json, "$.data", List.class);
        assertThat(key).isNotEmpty();
        Map<String, Object> row = key.get(0);
        assertThat(row.get("id")).asString().matches("CA\\d+");
        assertThat(row).containsEntry("payer", "镇江嘉创").containsEntry("bank", "工商银行")
                .containsEntry("acctNo", "1101 2340 0999 0001").containsEntry("kind", "普通账户");
        // 新建首条留痕: field=新建, to=「主体 · 银行 · 账号」, 操作人 = 会话昵称
        assertThat((List<?>) row.get("logs")).hasSize(1);
        assertThat(firstLog(row)).containsEntry("field", "新建")
                .containsEntry("from", "")
                .containsEntry("to", "镇江嘉创 · 工商银行 · 1101 2340 0999 0001")
                .containsEntry("who", SMOKE_NAME);
        // bootstrap 读键同形 (整键换水的源), 库侧 live 行
        assertThat(rowById("coAccounts", (String) row.get("id"))).isNotNull();
        String id = (String) row.get("id");
        Map<String, Object> db = jdbc.queryForMap(
                "select deleted, kind from co_account where id = ?", Long.valueOf(id.substring(2)));
        assertThat(db).containsEntry("deleted", false).containsEntry("kind", 1);
    }

    @Test
    void saveGuardsRequiredKindDupAndLeavesNoRowOnFailure() {
        // 必填三条 + 账户类型值域, 四句与前端逐字同
        assertThat(read(post(SAVE, """
                {"id":"","payer":"","bank":"工商银行","acctNo":"1","kind":"普通账户"}"""),
                "$.code", String.class)).isEqualTo("COA-0001");
        assertThat(read(post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"","acctNo":"1","kind":"普通账户"}"""),
                "$.code", String.class)).isEqualTo("COA-0002");
        assertThat(read(post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"工商银行","acctNo":"","kind":"普通账户"}"""),
                "$.code", String.class)).isEqualTo("COA-0003");
        assertThat(read(post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"工商银行","acctNo":"1","kind":"保证金户"}"""),
                "$.code", String.class)).isEqualTo("COA-0007");
        insertCoAcct(9201, "镇江嘉创", "工商银行", "1101 2340 0900 2231", 1);
        // 查重按归一化比: 空格/横线变体同拦 (前端 coAcctNorm 同函数)
        assertThat(read(post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"工商银行","acctNo":"1101-2340-0900-2231",
                 "kind":"普通账户"}"""), "$.code", String.class)).isEqualTo("COA-0004");
        assertThat(read(post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"工商银行","acctNo":"1101 2340 0900 2231",
                 "kind":"普通账户"}"""), "$.message", String.class)).isEqualTo("该银行账号已存在");
        // 失败腿一律不落行
        assertThat(count("co_account")).isEqualTo(1);
        assertThat(count("co_account_log")).isZero();
    }

    @Test
    void saveEditLogsChangedFieldsOnlyAndGuardsMissingRow() {
        insertCoAcct(9202, "镇江嘉创", "工商银行", "1101 2340 0988 0001", 2);
        // 编号对不上 → COA-0005 (拿着别处删掉的行再保存不该悄悄建单)
        assertThat(read(post(SAVE, """
                {"id":"CA9999","payer":"镇江嘉创","bank":"工商银行","acctNo":"1","kind":"普通账户"}"""),
                "$.code", String.class)).isEqualTo("COA-0005");
        // 只改类型与主体 → 恰两行留痕, 新在前 (id DESC); 未变字段不落
        String json = post(SAVE, """
                {"id":"CA9202","payer":"毕节嘉创","bank":"工商银行","acctNo":"1101 2340 0988 0001",
                 "kind":"普通账户"}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        @SuppressWarnings("unchecked")
        Map<String, Object> edited = ((List<Map<String, Object>>) (List<?>) read(json, "$.data", List.class))
                .stream().filter(r -> "CA9202".equals(r.get("id"))).findFirst().orElseThrow();
        assertThat(edited).isNotNull();
        assertThat(firstLog(edited)).containsEntry("field", "账户类型")
                .containsEntry("from", "还款账户").containsEntry("to", "普通账户");
        assertThat(logAt(edited, 1)).containsEntry("field", "公司主体").containsEntry("to", "毕节嘉创");
        assertThat(jdbc.queryForList(
                "select detail from co_account_log where account_id = 9202 order by id desc", String.class))
                .hasSize(2);
        // 无差异保存: 不落留痕行 (空留痕会被后人当成真口径变更去追)
        post(SAVE, """
                {"id":"CA9202","payer":"毕节嘉创","bank":"工商银行","acctNo":"1101 2340 0988 0001",
                 "kind":"普通账户"}""");
        assertThat(count("co_account_log")).isEqualTo(2);
    }

    @Test
    void removeSoftDeletesButFlowRefBlocksByPayerBank() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9301, 9101, "2026-07-12", 1, "231000", "上线探针引用档", "成都云标数据服务有限公司", null, false);
        insertCoAcct(9203, "镇江嘉创", "工商银行", "1101 2340 0777 0001", 1);
        insertCoAcct(9204, "毕节嘉创", "农商银行", "8100 2201 0099 0001", 1);
        // 有流水挂在 主体 · 银行 上 → 长句拦 (照前端 coAcctDeleteBlock 逐字, 动态段落拼句)
        String blocked = post(REMOVE, "{\"id\":\"CA9203\"}");
        assertThat(read(blocked, "$.code", String.class)).isEqualTo("COA-0006");
        assertThat(read(blocked, "$.message", String.class)).isEqualTo(
                "已有流水挂在这个 镇江嘉创 · 工商银行 上（本仓流水没有「对方账号」列，"
                        + "引用按 镇江嘉创 · 工商银行 判），不能删除");
        assertThat(count("co_account")).isEqualTo(2);
        // 无引用 → 软删 (deleted=true, 主数据禁物理删); 留痕历史行保留
        assertThat(read(post(REMOVE, "{\"id\":\"CA9204\"}"), "$.code", String.class)).isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select deleted from co_account where id = 9204", Boolean.class)).isTrue();
        assertThat(rows("coAccounts")).hasSize(1);
        // 编号不存在 → COA-0005
        assertThat(read(post(REMOVE, "{\"id\":\"CA9204\"}"), "$.code", String.class)).isEqualTo("COA-0005");
        assertThat(read(post(REMOVE, "{\"id\":\"野编号\"}"), "$.code", String.class)).isEqualTo("COA-0005");
    }

    @Test
    void reAddingDeletedAccountSucceedsAsLiveUniqueFreesSoftDeletedNo() {
        insertCoAcct(9205, "镇江嘉创", "工商银行", "1101 2340 0666 0001", 1);
        assertThat(read(post(REMOVE, "{\"id\":\"CA9205\"}"), "$.code", String.class)).isEqualTo("OK");
        // V224 起 uk_co_account_no 是 live 行部分唯一索引: 软删行不占号, 删后重录同号成功
        // (2026-11-07 拍板; 原全表唯一下此处折 COA-0004, 软删行占号列表里却看不到的历史坑已修)
        String again = post(SAVE, """
                {"id":"","payer":"镇江嘉创","bank":"工商银行","acctNo":"1101 2340 0666 0001",
                 "kind":"普通账户"}""");
        assertThat(read(again, "$.code", String.class)).isEqualTo("OK");
        // 软删旧行保留 (主数据禁物理删) + live 新行一条; 读键只出 live 行
        assertThat(jdbc.queryForObject(
                "select count(*) from co_account where acct_no = '1101 2340 0666 0001' and deleted",
                Long.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from co_account where acct_no = '1101 2340 0666 0001' and not deleted",
                Long.class)).isEqualTo(1);
        assertThat((List<?>) read(again, "$.data", List.class)).hasSize(1);
    }

    private String post(String path, String body) {
        return postJson(path, body);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> firstLog(Map<String, Object> row) {
        return ((List<Map<String, Object>>) row.get("logs")).get(0);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> logAt(Map<String, Object> row, int i) {
        return ((List<Map<String, Object>>) row.get("logs")).get(i);
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("select count(*) from " + table, Long.class);
        return value == null ? 0 : value;
    }
}
