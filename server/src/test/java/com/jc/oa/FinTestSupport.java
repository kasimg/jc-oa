package com.jc.oa;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * fin 域集成测试公共夹具 (D-fin 读契约 + E4 银行流水写链) —— 照 ArTestSupport 模式:
 * 真 HTTP + Session Cookie, MockMvc=0。
 * 显式 id 造数用 9100+ 段, @BeforeEach 清 fin 域五表 + 两张配置表 + 载体行 + 复位 identity 序列
 * (他域测试显式 id 插桩不推进序列, 不复位则首个 insert 撞主键 → ar/reim 同款坑)。
 * 沙箱口径 (2026-10-22 存量债刀): jc-oa 域自带 seed {@code db/seed/fin.sql} 未随骨架拷入
 * (README「冒烟与复位」), 原 loadSeed 重放装载与 FinDomainTest 的 seed 幂等验收同批摘除,
 * 数据供给一律走本类 jdbc 直插桩。
 */
public abstract class FinTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "fin_smoke";
    protected static final String SMOKE_NAME = "财务计算冒烟账号";
    protected static final String SMOKE_PASSWORD = "FinSmoke123";

    @Autowired
    protected ObjectMapper json;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        // 先子表后主表清本域表 + 载体行 (bank_account 含 V20 占位账户, fin 域接管;
        //  E4 起再加规则/批次两张配置表与其行表、留痕表)
        cleanTables("fin_expense_voucher", "fin_expense_log", "fin_expense",
                "bank_flow_match", "bank_flow", "bank_account", "cost",
                "bank_parse_rule_log", "bank_pull_batch_row", "bank_pull_batch", "bank_parse_rule",
                "co_account_log", "co_account");
        jdbc.update("delete from sys_field_data "
                + "where biz_object in ('bank_account', 'bank_flow', 'bank_pull_batch')");
        jdbc.update("delete from prj_project where id between 9100 and 9199");
        // 复位 identity 序列到 max(id) (显式 id 桩防撞)
        resetSequence("fin_expense");
        resetSequence("fin_expense_log");
        resetSequence("fin_expense_voucher");
        resetSequence("cost");
        resetSequence("bank_account");
        resetSequence("bank_flow");
        resetSequence("bank_parse_rule");
        resetSequence("bank_pull_batch");
        resetSequence("co_account");
        resetSequence("sys_field_data");
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /** 动作式写端点: 原始 JSON 直发 (不经 Jackson 反序列化, 抓得住字段名漂移与形状错误) */
    protected String postJson(String path, String rawBody) {
        HttpHeaders headers = cookieHeader(cookie);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(rawBody.getBytes(StandardCharsets.UTF_8), headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** GET 端点原始响应 (L19 会计科目起有非 bootstrap 的专用 GET 读端点; 带会话 Cookie) */
    protected String getJson(String path) {
        return get(path);
    }

    /** envelope 取值 (code/message/data.*) */
    protected <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null → 空列表, 缺键语义与聚合缺键同判) */
    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> rows(String key) {
        Object value = TestTableReader.rows(rest, cookieHeader(cookie), key);
        return value == null ? List.of() : (List<Map<String, Object>>) value;
    }

    /** 读端点按键取原形 (costHook 等复合键 rows=对象; 行数组键请用 rows(key)) */
    protected Object rawObject(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** 按 id 取读键里的某一行 (找不到返回 null) */
    protected Map<String, Object> rowById(String key, String id) {
        return rows(key).stream().filter(r -> id.equals(r.get("id"))).findFirst().orElse(null);
    }


    /** 直插成本桩 (source: 1 结算 2 报销 3 补认 5 工资; nodeId 由 E 编码反查) */
    protected long insertCost(long id, String period, String nodeCode, String amount, int source) {
        jdbc.update("""
                insert into cost (id, node_id, period, amount, source)
                OVERRIDING SYSTEM VALUE
                values (?, (select id from exp_node where code = ?), ?::char(7), ?::numeric, ?)
                """, id, nodeCode, period, amount, source);
        return id;
    }

    /** 直插账户桩 (rule/monthIn/monthOut 无列, 由载体补) */
    protected long insertAccount(long id, String payer, String bank, String shortName, String balance) {
        jdbc.update("""
                insert into bank_account (id, payer, bank, short_name, balance)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, ?::numeric)
                """, id, payer, bank, shortName, balance);
        return id;
    }

    /** 直插流水桩 (dir 1 支出 2 收入; nodeCode 可空; corrected 可空) */
    protected long insertFlow(long id, long accountId, String date, int dir, String amount,
            String summary, String payer, String nodeCode, Boolean corrected) {
        jdbc.update("""
                insert into bank_flow (id, bank_account_id, trade_date, direction, amount, summary,
                    counterparty, node_id, src, corrected)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?::date, ?, ?::numeric, ?, ?,
                    (select id from exp_node where code = ?), ?, ?)
                """, id, accountId, date, dir, amount, summary, payer, nodeCode,
                nodeCode == null ? 0 : 1, corrected);
        return id;
    }

    /** 直插导入批次桩 (state 0 待确认 1 已落表 2 已剔除; rule/主体用常量, 读侧不输出) */
    protected long insertBatch(long id, String code, String acctShort, String fileName, int state) {
        jdbc.update("""
                insert into bank_pull_batch (id, code, rule_id, rule_name, acct_short, payer,
                    file_name, state, operator_name)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, '测规则', ?, '镇江嘉创', ?, ?, '冒烟账号')
                """, id, code, acctShort, fileName, state);
        return id;
    }

    /** 直插解析规则桩 (date_col/payee_col/match_cols 三列 NOT NULL 用占位值, 读侧不输出) */
    protected long insertRule(long id, String name, String bank, String payer, String acctShort,
            String fmt, int skipRows, boolean enabled) {
        jdbc.update("""
                insert into bank_parse_rule (id, name, bank, payer, acct_short, fmt, skip_rows,
                    date_col, payee_col, match_cols, enabled)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, ?, ?, ?, '交易日期', '对方户名', '[]'::jsonb, ?)
                """, id, name, bank, payer, acctShort, fmt, skipRows, enabled);
        return id;
    }

    /** 写载体行 (biz_object 圈定; data 原样 JSONB) */
    protected void insertCarrier(String bizObject, long bizId, String data) {
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) values (?, ?, ?::jsonb)",
                bizObject, bizId, data);
    }

    /** 直插 live 核销关系 (kind 1 结算 2 报销 3 无单据; alloc 照契约 [{projectId,projectName,amount}]) */
    protected void insertMatch(long flowId, int kind, String docCode, String alloc) {
        insertMatch(flowId, kind, docCode, alloc, null);
    }

    /** 带 note 的重载 (L13/批2·4: kind=3 的表态备注落 note 列, 读侧 matchNote 只对该 kind 出值) */
    protected void insertMatch(long flowId, int kind, String docCode, String alloc, String note) {
        jdbc.update("""
                insert into bank_flow_match (flow_id, kind, doc_id, doc_code, mode, alloc, note, operator_name)
                values (?, ?, 0, ?, '单号直配', ?::jsonb, ?, '冒烟账号')
                """, flowId, kind, docCode, alloc, note);
    }

    /** 直插公司账户桩 (kind 1 普通 2 还款; L07 写链用) */
    protected long insertCoAcct(long id, String payer, String bank, String acctNo, int kind) {
        jdbc.update("""
                insert into co_account (id, payer, bank, acct_no, kind)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, ?)
                """, id, payer, bank, acctNo, kind);
        return id;
    }

    /** 直插项目桩 (核销 alloc 反查项目 code 用; V178 闸: 项目必属客户+负责人必填,
     *  空挂 91880003 兜底客户) */
    protected long insertProject(long id, String code, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880003, '财务兜底客户', 'FIN-C9188', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 1, 91880003, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员')
                """, id, code, name);
        return id;
    }

}
