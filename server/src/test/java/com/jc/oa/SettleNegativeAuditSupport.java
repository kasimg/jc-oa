package com.jc.oa;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/** 负例审计测试共用夹具与登录/造单助手 (SettleNegativeAuditTest / SettleCustomerCoefBonusAuditTest)。 */
abstract class SettleNegativeAuditSupport extends SettleCustomerPeriodTestSupport {

    protected static final String PW = "NegAudit123";
    protected static final String PRJ_CODE = "PRJ-NEG-01";
    protected static final String PRJ_NAME = "负例验收项目";
    protected static final String PK1 = pricingKey("9201", "内容审核", "条", "Q-01", "首采");
    protected static final String PK2 = pricingKey("9202", "语音采集", "小时", "", "二采");

    protected long projectId;
    protected long nextApplyId = 9601;

    @BeforeEach
    void initNegativeFixtures() {
        cleanTables("pricing_history");
        resetSequence("pricing_history");
        insertSup(9101, "负例供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009601' where supplier_id = 9101");
        insertSup(9102, "负例供应商乙", "李四", "4402****9102");
        projectId = insertProject(9101, PRJ_CODE, PRJ_NAME);
    }

    protected long applyAt(String code, int status, String batch) {
        return applyAtPm(code, status, projectId, SMOKE_NAME, batch);
    }

    protected long applyAtPm(String code, int status, long pid, String pmName, String batch) {
        long id = nextApplyId++;
        insertApply(id, code, 9101, "负例供应商甲", pid, "2026-11", status, 1,
                "镇江嘉创", 3, "100", pmUserId(pmName), pmName);
        if (batch != null) {
            jdbc.update("update settle_apply set batch_code = ? where id = ?", batch, id);
        }
        insertLine(id, "内容审核", "条", "100", "1", "100", "0");
        jdbc.update("insert into settle_apply_step (apply_id, version, node, action, operator_name) "
                + "values (?, 1, 'PM 提交', 1, ?)", id, pmName);
        Long lineId = jdbc.queryForObject("select max(id) from settle_apply_line where apply_id = ?",
                Long.class, id);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                + "values ('settle_apply_line', ?, ?::jsonb)", lineId, OaJsonb.write(Map.of("stage", "标注")));
        return id;
    }

    protected Long pmUserId(String name) {
        if (SMOKE_NAME.equals(name)) {
            return smokeUserId;
        }
        List<Long> ids = jdbc.queryForList("select id from sys_user where nickname = ? limit 1", Long.class, name);
        return ids.isEmpty() ? smokeUserId : ids.get(0);
    }

    protected ResponseEntity<String> postAsRaw(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }

    @SuppressWarnings("unchecked")
    protected List<Map<String, Object>> rowsList(String json) {
        return JsonPath.parse(json).read("$.data.rows", List.class);
    }

    protected String loginWithPoints(String username, String roleKey, String... points) {
        return loginWithPointsAndBase(username, roleKey, "employee", points);
    }

    protected String loginWithPointsAndBase(String username, String roleKey, String base, String... points) {
        ensureUser(username, username, PW);
        List<Long> rids = jdbc.queryForList("select id from sys_role where role_key = ?", Long.class, roleKey);
        Long roleId = rids.isEmpty()
                ? jdbc.queryForObject("""
                        insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                        values (?, ?, 999, 5, 0, false) returning id
                        """, Long.class, roleKey + " 角色", roleKey)
                : rids.get(0);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, jsonb_build_object('base', ?, 'points', ?::jsonb))
                on conflict (biz_object, biz_id) do update set data = excluded.data, deleted = false
                """, roleId, base, OaJsonb.write(points));
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return loginSession(username, PW);
    }

    protected static Map<String, Object> detailBody(String proj, String startOn, String endOn,
            List<Map<String, Object>> lines) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", proj);
        body.put("month", startOn.substring(0, 7));
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        body.put("lines", lines);
        return body;
    }

    protected static Map<String, Object> line(String pricingKey, Object qty, Object coef, Object bonus) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("pricingKey", pricingKey);
        line.put("qty", qty);
        line.put("coef", coef);
        if (bonus != null) {
            line.put("bonus", bonus);
        }
        return line;
    }
}
