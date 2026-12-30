package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 银行流水写端点集成测试 (E4, 契约 fin.md §2) —— 真 PG + 真实 HTTP + Session Cookie, MockMvc=0。
 *
 * <p>覆盖五个动作与每个错误码: 规则增改启停 (FIN-0001/0002 + COMMON-0001 必填与格式)、
 * 导入批次生成与确认 (FIN-0002/0003/0004/0005 + 无启用规则/状态值域)、
 * 核销 (FIN-0006/0007 + 类型值域)。另钉两条本域硬事实:
 * ① 写返回体与 bootstrap 读键逐键同形 (前端拿它原地回灌);
 * ② 「确认落表」不造 bank_flow 行 (本仓导入从不解析文件内容, 契约 §2 已登记该偏离)。</p>
 */
public class BankWriteTest extends FinTestSupport {

    private static final String RULE = "/api/bank/rule-save";
    private static final String TOGGLE = "/api/bank/rule-toggle";
    private static final String BATCH_ADD = "/api/bank/batch-add";
    private static final String BATCH_SETTLE = "/api/bank/batch-settle";
    private static final String WRITE_OFF = "/api/bank/writeoff";

    // ---------- 解析规则 ----------

    @Test
    void ruleSaveCreatesWithBankAndPayerDerivedFromAccount() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        String json = post(RULE, """
                {"id":"","name":"测-工商银行","format":"csv","account":"测工商银行","headerRows":4,"enabled":true}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        String id = read(json, "$.data.id", String.class);
        assertThat(id).matches("PR-\\d+");
        // 返回体 = 前端 ParseRule 六键 (bootstrap bankRules 行同形)
        assertThat(read(json, "$.data.name", String.class)).isEqualTo("测-工商银行");
        assertThat(read(json, "$.data.format", String.class)).isEqualTo("csv");
        assertThat(read(json, "$.data.account", String.class)).isEqualTo("测工商银行");
        assertThat(read(json, "$.data.headerRows", Integer.class)).isEqualTo(4);
        assertThat(read(json, "$.data.enabled", Boolean.class)).isTrue();
        // 表单没有 bank/payer/列映射输入: 前两列从账户带出, 后三列落占位 (V19 NOT NULL 无默认)
        Map<String, Object> row = jdbc.queryForMap(
                "select bank, payer, date_col, payee_col, match_cols::text as mc from bank_parse_rule where id = ?",
                Long.valueOf(id.substring(3)));
        assertThat(row).containsEntry("bank", "工商银行").containsEntry("payer", "镇江嘉创")
                .containsEntry("date_col", "交易日期").containsEntry("payee_col", "对方户名")
                .containsEntry("mc", "[]");
        assertThat(rows("bankRules")).extracting(r -> r.get("id")).containsExactly(id);
    }

    @Test
    void ruleSaveEditsWholeRowAndToggleFlipsOnlyEnabled() {
        insertAccount(9101, "镇江嘉创", "建设银行", "测建设银行", "100");
        String id = read(post(RULE, """
                {"name":"测-建设银行","format":"xls","account":"测建设银行","headerRows":6,"enabled":true}"""),
                "$.data.id", String.class);
        // 编辑: 整表单覆盖 (改格式/表头行/停用), 且编号不在 body 里的规则不会被复制成第二条
        String edited = post(RULE, """
                {"id":"%s","name":"测-建设银行改","format":"csv","account":"测建设银行","headerRows":0,"enabled":false}"""
                .formatted(id));
        assertThat(read(edited, "$.data.id", String.class)).isEqualTo(id);
        assertThat(read(edited, "$.data.name", String.class)).isEqualTo("测-建设银行改");
        assertThat(read(edited, "$.data.format", String.class)).isEqualTo("csv");
        assertThat(read(edited, "$.data.headerRows", Integer.class)).isZero();
        assertThat(read(edited, "$.data.enabled", Boolean.class)).isFalse();
        assertThat(rows("bankRules")).hasSize(1);
        // 翻转只动 enabled 一列 (六键其余不回流也要保持)
        String flipped = post(TOGGLE, "{\"id\":\"%s\"}".formatted(id));
        assertThat(read(flipped, "$.data.enabled", Boolean.class)).isTrue();
        assertThat(read(flipped, "$.data.name", String.class)).isEqualTo("测-建设银行改");
        assertThat(read(flipped, "$.data.account", String.class)).isEqualTo("测建设银行");
    }

    @Test
    void ruleWritesGuardStaleIdUnknownAccountAndBadShape() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        // 账户简称对不上 (V19 bank/payer NOT NULL 无源) → FIN-0002
        assertThat(read(post(RULE, """
                {"name":"野规则","format":"csv","account":"不存在的账户","headerRows":1,"enabled":true}"""),
                "$.code", String.class)).isEqualTo("FIN-0002");
        // 带不存在的编号保存 → FIN-0001 (不静默建单, 与合同域 E3 同口径); id 非数字同码
        assertThat(read(post(RULE, """
                {"id":"PR-999999","name":"野规则","format":"csv","account":"测工商银行","headerRows":1,"enabled":true}"""),
                "$.code", String.class)).isEqualTo("FIN-0001");
        assertThat(read(post(TOGGLE, "{\"id\":\"xx\"}"), "$.code", String.class)).isEqualTo("FIN-0001");
        assertThat(read(post(TOGGLE, "{\"id\":\"PR-999999\"}"), "$.code", String.class)).isEqualTo("FIN-0001");
        // 必填与格式值域 (bean validation → COMMON-0001, 文案即前端表单提示)
        assertThat(read(post(RULE, "{\"name\":\"\",\"format\":\"csv\",\"account\":\"测工商银行\"}"),
                "$.code", String.class)).isEqualTo("COMMON-0001");
        assertThat(read(post(RULE, "{\"name\":\"测\",\"format\":\"pdf\",\"account\":\"测工商银行\"}"),
                "$.code", String.class)).isEqualTo("COMMON-0001");
        assertThat(rows("bankRules")).isEmpty();
    }

    // ---------- 导入批次 ----------

    @Test
    void batchAddThenSettleReadsBackAndCreatesNoFlows() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertRule(9401, "测-工商银行", "工商银行", "镇江嘉创", "测工商银行", "csv", 4, true);
        String first = post(BATCH_ADD, "{\"account\":\"测工商银行\",\"file\":\"工行202609.csv\",\"rows\":47}");
        assertThat(read(first, "$.code", String.class)).isEqualTo("OK");
        String code = read(first, "$.data.id", String.class);
        // 批次号服务端生成 IB-YYMM-NNN (前端行 id 直接用它), 状态待确认, 行数走载体
        assertThat(code).matches("IB-\\d{4}-001");
        assertThat(read(first, "$.data.account", String.class)).isEqualTo("测工商银行");
        assertThat(read(first, "$.data.file", String.class)).isEqualTo("工行202609.csv");
        assertThat(read(first, "$.data.rows", Integer.class)).isEqualTo(47);
        assertThat(read(first, "$.data.state", String.class)).isEqualTo("待确认");
        assertThat(read(first, "$.data.at", String.class)).matches("\\d{4}-\\d{2}-\\d{2}");
        // 同月第二条续号 002, 读键最新在前
        String secondCode = read(post(BATCH_ADD, "{\"account\":\"测工商银行\",\"file\":\"第二份.csv\",\"rows\":3}"),
                "$.data.id", String.class);
        assertThat(secondCode).endsWith("-002");
        assertThat(rows("bankBatches")).extracting(r -> r.get("id")).containsExactly(secondCode, code);
        // 确认落表: 只翻状态, 不造流水 (无行级数据可落, 契约 §2)
        long flowsBefore = count("bank_flow");
        String settled = post(BATCH_SETTLE, "{\"id\":\"%s\",\"state\":\"已落表\"}".formatted(code));
        assertThat(read(settled, "$.data.state", String.class)).isEqualTo("已落表");
        assertThat(count("bank_flow")).isEqualTo(flowsBefore);
        assertThat(jdbc.queryForObject("select posted_at from bank_pull_batch where code = ?",
                LocalDateTime.class, code)).isNotNull();
    }

    @Test
    void batchSettleGuardsHandledUnknownCodeAndBadState() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertRule(9401, "测-工商银行", "工商银行", "镇江嘉创", "测工商银行", "csv", 4, true);
        String code = read(post(BATCH_ADD, "{\"account\":\"测工商银行\",\"file\":\"工行.csv\",\"rows\":2}"),
                "$.data.id", String.class);
        // 落表不可撤销 (V19 BR-FLOW-2) → FIN-0004; 缺号 → FIN-0003; 状态值域外 → COMMON-0001
        assertThat(read(post(BATCH_SETTLE, "{\"id\":\"%s\",\"state\":\"已落表\"}".formatted(code)),
                "$.code", String.class)).isEqualTo("OK");
        assertThat(read(post(BATCH_SETTLE, "{\"id\":\"%s\",\"state\":\"已剔除\"}".formatted(code)),
                "$.code", String.class)).isEqualTo("FIN-0004");
        assertThat(read(post(BATCH_SETTLE, "{\"id\":\"IB-9999-999\",\"state\":\"已落表\"}"),
                "$.code", String.class)).isEqualTo("FIN-0003");
        assertThat(read(post(BATCH_SETTLE, "{\"id\":\"%s\",\"state\":\"已作废\"}".formatted(code)),
                "$.code", String.class)).isEqualTo("COMMON-0001");
        // 剔除分支同样终态, 且不写 posted_at
        String second = read(post(BATCH_ADD, "{\"account\":\"测工商银行\",\"file\":\"另一份.csv\",\"rows\":5}"),
                "$.data.id", String.class);
        String voided = post(BATCH_SETTLE, "{\"id\":\"%s\",\"state\":\"已剔除\"}".formatted(second));
        assertThat(read(voided, "$.data.state", String.class)).isEqualTo("已剔除");
        assertThat(jdbc.queryForObject("select posted_at from bank_pull_batch where code = ?",
                LocalDateTime.class, second)).isNull();
    }

    @Test
    void batchAddRequiresAnEnabledRuleOnTheAccount() {
        insertAccount(9101, "镇江嘉创", "江苏银行", "测江苏银行", "100");
        // 无规则 → FIN-0005; 只有停用规则同样拒 (启用才可挂导入)
        assertThat(read(post(BATCH_ADD, "{\"account\":\"测江苏银行\",\"file\":\"a.csv\",\"rows\":1}"),
                "$.code", String.class)).isEqualTo("FIN-0005");
        insertRule(9402, "测-江苏银行停用", "江苏银行", "镇江嘉创", "测江苏银行", "xls", 0, false);
        assertThat(read(post(BATCH_ADD, "{\"account\":\"测江苏银行\",\"file\":\"a.csv\",\"rows\":1}"),
                "$.code", String.class)).isEqualTo("FIN-0005");
        insertRule(9403, "测-江苏银行", "江苏银行", "镇江嘉创", "测江苏银行", "csv", 2, true);
        insertRule(9404, "测-江苏银行后加", "江苏银行", "镇江嘉创", "测江苏银行", "xlsx", 9, true);
        // 多条启用规则取最近维护的那条 (id DESC) 并把名快照进批次
        String json = post(BATCH_ADD, "{\"account\":\"测江苏银行\",\"file\":\"b.csv\",\"rows\":1}");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select rule_name from bank_pull_batch where code = ?",
                String.class, read(json, "$.data.id", String.class))).isEqualTo("测-江苏银行后加");
        // 账户本身不存在 → FIN-0002 (规则挂在账户上, 先查账户)
        assertThat(read(post(BATCH_ADD, "{\"account\":\"野账户\",\"file\":\"b.csv\",\"rows\":1}"),
                "$.code", String.class)).isEqualTo("FIN-0002");
        assertThat(rows("bankBatches")).hasSize(1);
    }

    // ---------- 支出核销 ----------

    @Test
    void writeOffLandsInFlowReadKeyAndGuardsRepeat() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertProject(9101, "PRJ-W", "冒烟核销项目");
        insertFlow(9301, 9101, "2026-07-12", 1, "231000", "成都云标7月结算款", "成都云标数据服务有限公司",
                "E2-4", false);
        String json = post(WRITE_OFF, """
                {"flowId":"BF-9301","kind":"结算付款","docId":"SB-2607-S001","proj":"PRJ-W",
                 "basis":"对方户名匹配供应商「成都云标」","amount":"231000"}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        // 返回体 = bootstrap bankFlows 那一行的同形 (state/writeOffTo/proj 由 live 关系现算)
        assertThat(read(json, "$.data.id", String.class)).isEqualTo("BF-9301");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("已核销");
        assertThat(read(json, "$.data.writeOffTo", String.class)).isEqualTo("SB-2607-S001");
        // alloc 内须保 JSON number (全局 Jackson 的 Long→String 会让读侧 projectId 反查静默失效)
        assertThat(jdbc.queryForObject("select jsonb_typeof(alloc #> '{0,projectId}') from bank_flow_match",
                String.class)).isEqualTo("number");
        assertThat(read(json, "$.data.proj", String.class)).isEqualTo("PRJ-W");
        assertThat(rowById("bankFlows", "BF-9301")).containsEntry("state", "已核销").containsEntry("proj", "PRJ-W");
        // 核销不改流水本身 (金额/日期/分类原样, 一笔流水一活关系)
        assertThat(jdbc.queryForObject("select amount from bank_flow where id = 9301",
                BigDecimal.class)).isEqualByComparingTo("231000");
        assertThat(read(post(WRITE_OFF, """
                {"flowId":"BF-9301","kind":"报销付款","docId":"RS-OTHER","proj":"PRJ-W","amount":"1"}"""),
                "$.code", String.class)).isEqualTo("FIN-0007");
        assertThat(count("bank_flow_match")).isEqualTo(1);
    }

    @Test
    void writeOffGuardsMissingFlowUnknownProjectAndBadKind() {
        insertAccount(9101, "镇江嘉创", "工商银行", "测工商银行", "100");
        insertFlow(9302, 9101, "2026-07-15", 1, "96000", "Q3 房租", "镇江保利物业", "E3-1", false);
        // 流水不存在 (编号非数字 / 缺行) → FIN-0006
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9999\",\"kind\":\"结算付款\",\"docId\":\"SB-1\"}"),
                "$.code", String.class)).isEqualTo("FIN-0006");
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"随便\",\"kind\":\"结算付款\",\"docId\":\"SB-1\"}"),
                "$.code", String.class)).isEqualTo("FIN-0006");
        // kind 值域折 bean validation COMMON-0001; docId 空 (值域内才进得到) → FIN-0014
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9302\",\"kind\":\"工资\",\"docId\":\"SB-1\"}"),
                "$.code", String.class)).isEqualTo("COMMON-0001");
        assertThat(read(post(WRITE_OFF, "{\"flowId\":\"BF-9302\",\"kind\":\"报销付款\",\"docId\":\"\"}"),
                "$.code", String.class)).isEqualTo("FIN-0014");
        // 项目 code 查不到: 核销照样成功, 只是项目归属留空 (alloc 出空数组)
        String json = post(WRITE_OFF, """
                {"flowId":"BF-9302","kind":"报销付款","docId":"RS-9302","proj":"PRJ-不存在","amount":"96000"}""");
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("已核销");
        assertThat(read(json, "$.data.writeOffTo", String.class)).isEqualTo("RS-9302");
        assertThat(read(json, "$.data.proj", String.class)).isEqualTo("");
        // 报销链 kind=2 + mode 文案照前端两链
        List<Map<String, Object>> match = jdbc.queryForList(
                "select kind, mode, doc_code, alloc::text as alloc, operator_name from bank_flow_match");
        assertThat(match).singleElement().satisfies(m -> {
            assertThat(((Number) m.get("kind")).intValue()).isEqualTo(2);
            assertThat(m).containsEntry("mode", "报销链").containsEntry("doc_code", "RS-9302")
                    .containsEntry("alloc", "[]").containsEntry("operator_name", SMOKE_NAME);
        });
    }

    private String post(String path, String body) {
        return postJson(path, body);
    }

    private long count(String table) {
        Long value = jdbc.queryForObject("select count(*) from " + table, Long.class);
        return value == null ? 0L : value;
    }
}
