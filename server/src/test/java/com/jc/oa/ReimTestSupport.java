package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 报销域集成测试公共夹具 (D-reim) —— 照 SupplierTestSupport 模式: 真 HTTP + Session Cookie,
 * 冒烟账号不碰 admin 口令; checkstyle 300 行上限倒逼用例拆类 (读契约/读端点/错误码/账号 三+面)。
 */
public abstract class ReimTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "reim_smoke";
    protected static final String SMOKE_NAME = "报销域冒烟账号";
    protected static final String SMOKE_PASSWORD = "ReimSmoke123";

    @Autowired
    protected JdbcTemplate jdbc;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        // /mark-paid 挂 reim.pay 点, 冒烟账号挂 admin 基线过闸 (发起/审批走引擎链, 不经本夹具)
        grantAdminRole(SMOKE_USER);
        // 他域测试会用显式 id 插桩 (不推进 identity 序列), 不复位则引擎链回写建行撞主键 → 复位到 max(id)
        resetSequence("reim_reimbursement");
        resetSequence("reim_log");
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** tables.reimbursements 里按单号取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> reimRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("reimbursements");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** 信封取值简写 */
    protected static <T> T read(String json, String path, Class<T> type) {
        return JsonPath.parse(json).read(path, type);
    }

    /** 直插报销单桩 (identity 显式 id 需 OVERRIDING; NOT NULL 列全给值, inv_files 走 default '[]') */
    protected long insertReim(long id, String code, int state, int feeType, String person,
            String reason, Long projectId, Long nodeId, String payNote, int ver) {
        jdbc.update("""
                insert into reim_reimbursement (id, code, user_id, person_name, dept, amount,
                    reason, fee_type, project_id, node_id, pay_note, state, invoice_count, ver)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, '财务部', 100, ?, ?, ?, ?, ?, ?, 1, ?)
                """, id, code, smokeUserId, person, reason, feeType, projectId, nodeId,
                payNote, state, ver);
        return id;
    }

    /** 直插报销单桩简版 (非项目费用/待审批态常用) */
    protected long insertReim(long id, String code, int state) {
        return insertReim(id, code, state, 2, SMOKE_NAME, "测试报销事由", null, null, null, 1);
    }

    /** 直插留痕 (created_at 显式给值定序; action 照 V18 值域) */
    protected void insertReimLog(long reimId, String action, String detail, String who, String at) {
        jdbc.update("""
                insert into reim_log (reim_id, action, detail, operator_name, created_at)
                values (?, ?, ?, ?, ?::timestamptz)
                """, reimId, action, detail, who, at);
    }

    /** 直插项目桩 (proj code 反查用; on conflict 不带目标 → 同 code 重放也不炸 uk;
     *  V178 闸: 项目必属客户+负责人必填, 空挂 91880002 兜底客户) */
    protected long insertProject(long id, String code, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880002, '报销兜底客户', 'REIM-C9188', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 1, 91880002, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员')
                on conflict do nothing
                """, id, code, name);
        return id;
    }

    /** 发票项 (mock 形状 {id,name,size,type}; size int 与读侧 outNum 整数口径一致) */
    protected static Map<String, Object> invoice(String id, String name, int size, String type) {
        Map<String, Object> file = new LinkedHashMap<>();
        file.put("id", id);
        file.put("name", name);
        file.put("size", size);
        file.put("type", type);
        return file;
    }

}
