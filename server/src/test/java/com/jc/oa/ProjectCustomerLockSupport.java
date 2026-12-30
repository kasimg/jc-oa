package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目所属客户锁定集成测试夹具 (ticket 02): 两个客户 (原客户/目标客户) + 一套平铺计价配置,
 * 公开 HTTP 造项目与生产记录; 直连 SQL 仅用于存量/并发测试造数.
 */
abstract class ProjectCustomerLockSupport extends ProjectPersonnelFixture {

    protected final String sfx = Long.toString(System.nanoTime(), 36);
    protected String pool;
    protected String altCustomer;
    protected String stage;
    protected String cs;

    @BeforeEach
    void seedLockFixtures() {
        pool = String.valueOf(personnelCustomerPool("林川", "周颖"));
        altCustomer = String.valueOf(upsertCustomer("PCL-ALT", "锁定测试客户乙", "林川,周颖"));
        jdbc.update("delete from sys_dict_data where dict_type = 'acceptStage'");
        stage = "锁环" + sfx;
        cs = saveStage("锁客户环节" + sfx, List.of(stage));
    }

    protected long upsertCustomer(String code, String name, String owners) {
        String first = owners.split(",")[0];
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner) "
                + "select ?, ?, ?, ? where not exists (select 1 from cus_customer where code = ?)",
                name, code, owners, first, code);
        jdbc.update("update cus_customer set name = ?, biz_owners = ?, biz_owner = ?, deleted = false "
                + "where code = ?", name, owners, first, code);
        return jdbc.queryForObject("select id from cus_customer where code = ?", Long.class, code);
    }

    protected String saveStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false",
                String.class, name);
    }

    protected String createFlat(String name, List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", name);
        body.put("customer", pool);
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        body.put("customerStages", List.of(cs));
        body.put("pricingRows", rows);
        return post("/api/project/create", body);
    }

    protected Map<String, Object> updateFlat(String code, String name, String customer,
            List<Map<String, Object>> rows) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("pm", "沈枭雄");
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        body.put("customer", customer);
        body.put("customerStages", List.of(cs));
        body.put("pricingRows", rows);
        body.put("confirmUnitPriceReset", true);
        body.put("reason", "锁定测试调价");
        return body;
    }

    protected Map<String, Object> updateBase(String code, String name, String customer) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("id", code);
        body.put("name", name);
        body.put("pm", "沈枭雄");
        body.put("pms", List.of("沈枭雄"));
        body.put("bizOwners", List.of("林川"));
        body.put("started", "2026-09-01");
        body.put("customer", customer);
        return body;
    }

    protected Map<String, Object> row(String type, String unit, String queue,
            Object ar, Object est, Integer people, String remark, List<Map<String, Object>> details) {
        return rowWithId(null, type, unit, queue, ar, est, people, remark, details);
    }

    protected Map<String, Object> rowWithId(String id, String type, String unit, String queue,
            Object ar, Object est, Integer people, String remark, List<Map<String, Object>> details) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) {
            map.put("id", id);
        }
        map.put("customerStage", cs);
        map.put("type", type);
        map.put("unit", unit);
        map.put("queue", queue);
        map.put("ar", ar);
        map.put("est", est);
        map.put("people", people);
        map.put("remark", remark);
        String st = String.valueOf(details.get(0).get("_stage"));
        map.put("stages", List.of(Map.of("stage", st, "details",
                details.stream().map(d -> {
                    Map<String, Object> c = new LinkedHashMap<>(d);
                    c.remove("_stage");
                    return c;
                }).toList())));
        return map;
    }

    protected static Map<String, Object> detail(String stage, String type, String unit,
            Object ap, Object doneManual) {
        return detailWithId(null, stage, type, unit, ap, doneManual);
    }

    protected static Map<String, Object> detailWithId(String id, String stage, String type, String unit,
            Object ap, Object doneManual) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) {
            map.put("id", id);
        }
        map.put("_stage", stage);
        map.put("type", type);
        map.put("unit", unit);
        map.put("ap", ap);
        map.put("doneManual", doneManual);
        return map;
    }

    protected long insertContact(long customerId, String name) {
        jdbc.update("insert into cus_customer_contact (customer_id, name) values (?, ?)", customerId, name);
        return jdbc.queryForObject("select id from cus_customer_contact where customer_id = ? and name = ? "
                + "and deleted = false order by id desc limit 1", Long.class, customerId, name);
    }

    protected long insertBaseInfo() {
        String code = "PCL-B-" + sfx;
        jdbc.update("insert into base_info (dept_id, code, name, status) values (null, ?, ?, 1)",
                code, "锁定测试基地" + sfx);
        return jdbc.queryForObject("select id from base_info where code = ?", Long.class, code);
    }

    protected long createBaseTask(String projectCode, String type, String unit, String stage) {
        String json = post("/api/base/task/save", Map.of("projectCode", projectCode,
                "baseId", insertBaseInfo(), "dataType", type, "unit", unit, "stage", stage));
        assertThat(read(json, "$.code", String.class)).as(json).isEqualTo("OK");
        return Long.parseLong(String.valueOf(read(json, "$.data.id", Object.class)));
    }

    protected String baseTaskDaily(long taskId, long empId, String date, Object qty) {
        jdbc.update("insert into base_task_member (task_id, emp_id, emp_name, join_date) "
                + "select ?, ?, '锁定测试成员', current_date where not exists "
                + "(select 1 from base_task_member where task_id = ? and emp_id = ? and deleted = false)",
                taskId, empId, taskId, empId);
        return post("/api/base/task/daily",
                Map.of("taskId", taskId, "empId", empId, "reportDate", date, "qty", qty));
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    @SuppressWarnings("unchecked")
    protected Map<String, Object> rowOf(String code) {
        return projectRowOf(code);
    }

    protected boolean locked(String code) {
        return Boolean.TRUE.equals(rowOf(code).get("customerLocked"));
    }

    @SuppressWarnings("unchecked")
    protected List<String> lockReasons(String code) {
        return (List<String>) rowOf(code).get("customerLockReasons");
    }
}
