package com.jc.oa;

import java.util.Map;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 银行流水写链 L06 集成测试 (契约 fin.md §2) —— 手工录入 / 退款剔除 / 无单据核销三枚新腿,
 * 真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>E4 五端点的错误码覆盖仍在 {@link BankWriteTest}; 本类只管 L06 落的三件事:
 * ① flow-add 返回体与 bootstrap bankFlows 行逐键同形, 且库侧 batch_id 为空 (读侧「手工录入」判据);
 * ② flow-exclude 翻 excluded 列后 state 由读侧现算成「已剔除」(优先于核销态) 且一次性;
 * ③ writeoff 收空 docId 的「无单据」轨 (kind=3, alloc 金额取流水额) 与剔除互斥。</p>
 */
public class BankFlowWriteTest extends FinTestSupport {

    private static final String WRITE_OFF = "/api/bank/writeoff";
    private static final String FLOW_ADD = "/api/bank/flow-add";
    private static final String FLOW_EXCLUDE = "/api/bank/flow-exclude";

    // ---------- 手工录入 ----------

    @Test
    void flowAddLandsReadKeyShapeAndDbDefaults() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        String json = post(FLOW_ADD, """
                {"date":"2026-10-02","dir":"支出","amount":5200,"payer":"上线探针户名",
                 "account":"测工商银行","summary":"上线探针录入"}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String id = read(json, "$.data.id", String.class);
        assertThat(id).matches("BF-\\d+");
        // 返回体 = bootstrap bankFlows 行同形: 分类留空 (v14「流水不定类」) → 未归类池
        assertThat(read(json, "$.data.date", String.class)).isEqualTo("2026-10-02");
        assertThat(read(json, "$.data.dir", String.class)).isEqualTo("支出");
        assertThat(read(json, "$.data.amount", Integer.class)).isEqualTo(5200);
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("待核销");
        assertThat(read(json, "$.data.detailNode", String.class)).isEmpty();
        assertThat(read(json, "$.data.source", String.class)).isEmpty();
        assertThat(read(json, "$.data.writeOffTo", String.class)).isEmpty();
        assertThat(read(json, "$.data.account", String.class)).isEqualTo("测工商银行");
        assertThat(read(json, "$.data.payer", String.class)).isEqualTo("上线探针户名");
        assertThat(rowById("bankFlows", id)).isNotNull();
        // 库侧: 挂到真实账户、无批次 (读侧「手工录入」占位判据), excluded/src 走列默认
        Map<String, Object> row = jdbc.queryForMap(
                "select bank_account_id, batch_id, excluded, src, node_id from bank_flow where id = ?",
                Long.valueOf(id.substring(3)));
        assertThat(row).containsEntry("bank_account_id", 9101L).containsEntry("batch_id", null)
                .containsEntry("excluded", 0).containsEntry("src", 0).containsEntry("node_id", null);
    }

    @Test
    void flowAddGuardsRequiredFormatAmountAccountAndDate() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        // 守卫: 必填 FIN-0010 / 方向值域 FIN-0011 / 金额>0 FIN-0012 / 日期格式 FIN-0013; 账户反解不到 折 FIN-0002
        assertThat(read(post(FLOW_ADD, """
                {"date":"","dir":"支出","amount":1,"payer":"x","account":"测工商银行","summary":"y"}"""),
                "$.code", String.class)).isEqualTo("FIN-0010");
        assertThat(read(post(FLOW_ADD, """
                {"date":"2026-10-02","dir":"转入","amount":1,"payer":"x","account":"测工商银行","summary":"y"}"""),
                "$.code", String.class)).isEqualTo("FIN-0011");
        assertThat(read(post(FLOW_ADD, """
                {"date":"2026-10-02","dir":"支出","amount":0,"payer":"x","account":"测工商银行","summary":"y"}"""),
                "$.code", String.class)).isEqualTo("FIN-0012");
        assertThat(read(post(FLOW_ADD, """
                {"date":"2026-10-02","dir":"支出","amount":1,"payer":"x","account":"野账户","summary":"y"}"""),
                "$.code", String.class)).isEqualTo("FIN-0002");
        assertThat(read(post(FLOW_ADD, """
                {"date":"2026/10/02","dir":"支出","amount":1,"payer":"x","account":"测工商银行","summary":"y"}"""),
                "$.code", String.class)).isEqualTo("FIN-0013");
        // 失败腿一律不落行
        assertThat(count("bank_flow")).isZero();
    }

    // ---------- 退款剔除 ----------

    @Test
    void flowExcludeTurnsStateReadSideAndIsOneShot() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9301, 9101, "2026-07-12", 1, "231000", "成都云标7月标注款", "成都云标数据服务有限公司", "E2-1", false);
        insertFlow(9302, 9101, "2026-07-13", 2, "231000", "退款到账", "成都云标数据服务有限公司", null, false);
        String json = post(FLOW_EXCLUDE, "{\"flowId\":\"BF-9301\"}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.id", String.class)).isEqualTo("BF-9301");
        // L06 读侧新态: excluded≠0 优先出「已剔除」(前端 flowStats 支出合计/核销池随之退出该行)
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("已剔除");
        assertThat(jdbc.queryForObject("select excluded from bank_flow where id = 9301", Integer.class)).isEqualTo(2);
        assertThat(rowById("bankFlows", "BF-9301")).containsEntry("state", "已剔除");
        // 一次性: 再剔 → FIN-0009; 收入行不可剔 → FIN-0009; 缺号 → FIN-0006
        assertThat(read(post(FLOW_EXCLUDE, "{\"flowId\":\"BF-9301\"}"), "$.code", String.class)).isEqualTo("FIN-0009");
        assertThat(read(post(FLOW_EXCLUDE, "{\"flowId\":\"BF-9302\"}"), "$.code", String.class)).isEqualTo("FIN-0009");
        assertThat(read(post(FLOW_EXCLUDE, "{\"flowId\":\"BF-9999\"}"), "$.code", String.class)).isEqualTo("FIN-0006");
    }

    @Test
    void flowExcludeRejectsWrittenOffFlowAndWriteOffRejectsExcluded() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9303, 9101, "2026-07-14", 1, "96000", "Q3 房租", "镇江保利物业", "E3-1", false);
        insertFlow(9304, 9101, "2026-07-15", 1, "100", "上线探针剔除档", "某户", null, false);
        // 剔除与核销互斥, 两个方向都拦
        insertMatch(9303, 1, "SB-9303", "[]");
        assertThat(read(post(FLOW_EXCLUDE, "{\"flowId\":\"BF-9303\"}"), "$.code", String.class)).isEqualTo("FIN-0009");
        assertThat(read(post(FLOW_EXCLUDE, "{\"flowId\":\"BF-9304\"}"), "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9304\",\"kind\":\"无单据\"}"),
                "$.code", String.class)).isEqualTo("FIN-0008");
        // 互斥拦下的那条不写关系: 只有 9303 的活关系一行
        assertThat(count("bank_flow_match")).isEqualTo(1);
    }

    // ---------- 无单据核销 ----------

    @Test
    void writeOffNoDocBindsProjectWithFlowAmount() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertProject(9101, "PRJ-W", "冒烟核销项目");
        insertFlow(9305, 9101, "2026-08-01", 1, "2000", "上线探针无单据档", "国网江苏电力", null, false);
        // 指定项目: kind=3 + mode=财务补挂, alloc 金额取流水额 (无单据可对), doc_code 空 → writeOffTo ''
        String json = post(WRITE_OFF, """
                {"flowId":"BF-9305","kind":"无单据","docId":"","proj":"PRJ-W","basis":"手工表态指定项目","amount":""}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("已核销");
        assertThat(read(json, "$.data.writeOffTo", String.class)).isEmpty();
        assertThat(read(json, "$.data.proj", String.class)).isEqualTo("PRJ-W");
        // L13/批2·4: 表态备注写后即回读 (返回行与读键同形), 刷新后随 bankFlows 重读
        assertThat(read(json, "$.data.matchNote", String.class)).isEqualTo("手工表态指定项目");
        Map<String, Object> match = jdbc.queryForMap(
                "select kind, mode, doc_code, (alloc #>> '{0,projectId}')::bigint as pid, "
                        + "(alloc #>> '{0,amount}')::numeric as amt, note from bank_flow_match where flow_id = 9305");
        assertThat(match).containsEntry("kind", 3).containsEntry("mode", "财务补挂")
                .containsEntry("pid", 9101L).containsEntry("note", "手工表态指定项目");
        assertThat(match.get("doc_code")).isNull();
        assertThat((BigDecimal) match.get("amt")).isEqualByComparingTo("2000");
        // 重复核销仍 FIN-0007 (uk_bank_flow_match_live 应用层先拦)
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9305\",\"kind\":\"无单据\"}"),
                "$.code", String.class)).isEqualTo("FIN-0007");
    }

    @Test
    void writeOffNoDocBareHangsNonProjectBucket() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9306, 9101, "2026-08-02", 1, "3000", "上线探针非项目档", "国网江苏电力", null, false);
        // 空挂: mode=兜底·非项目支出, alloc=[] → 项目归属留空
        String bare = post(WRITE_OFF, "{\"flowId\":\"BF-9306\",\"kind\":\"无单据\",\"basis\":\"非项目支出表态\"}");
        assertThat(read(bare, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(bare, "$.data.proj", String.class)).isEmpty();
        assertThat(read(bare, "$.data.matchNote", String.class)).isEqualTo("非项目支出表态");
        assertThat(jdbc.queryForObject("select mode from bank_flow_match where flow_id = 9306", String.class))
                .isEqualTo("兜底·非项目支出");
        // 无单据轨不消费 amount (alloc 金额取流水额), 三项都缺也不撞必填
        assertThat(count("bank_flow_match")).isEqualTo(1);
    }

    @Test
    void writeOffMatchChainRequiresDocIdBeforeLiveMatchGuard() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9307, 9101, "2026-08-03", 1, "500", "上线探针docId必填档", "国网江苏电力", null, false);
        // 两链 kind 的空 docId 折 FIN-0014 (只有「无单据」放行), 且不落核销关系
        String miss = post(WRITE_OFF, "{\"flowId\":\"BF-9307\",\"kind\":\"结算付款\",\"docId\":\"\","
                + "\"proj\":\"\",\"basis\":\"\",\"amount\":\"10\"}");
        assertThat(read(miss, "$.code", String.class)).isEqualTo("FIN-0014");
        assertThat(read(miss, "$.message", String.class)).isEqualTo("关联单据编号为必填");
        assertThat(count("bank_flow_match")).isZero();
        // 无单据轨先落一行; 之后同一行再挂别的 kind 先撞活关系闸 FIN-0007 (早于 docId 校验)
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9307\",\"kind\":\"无单据\",\"basis\":\"表态\"}"),
                "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9307\",\"kind\":\"报销付款\",\"docId\":\"\","
                + "\"proj\":\"\",\"basis\":\"\",\"amount\":\"1\"}"), "$.code", String.class)).isEqualTo("FIN-0007");
    }

    private String post(String path, String body) {
        return postJson(path, body);
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("select count(*) from " + table, Long.class);
        return value == null ? 0 : value;
    }
}
