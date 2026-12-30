package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.service.PersonnelLifecycleWriteService;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 人事流程层集成测试夹具: 真 HTTP + Session Cookie, 冒烟账号挂 admin 基线 (写闸恒通);
 * 员工桩统一 FLOW- 工号段, @BeforeEach 物理清人事域子表再清主档 (测试库每 JVM 一库, 重跑幂等)。
 * 部门/岗位取 V101 演示种子 (SEED-TECH / SEED-MKT / SEED-JOB-01 / SEED-JOB-04), 不另造维表桩。
 */
public abstract class PersonnelFlowTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "personnel_flow_smoke";
    protected static final String SMOKE_NAME = "人事流程冒烟账号";
    protected static final String SMOKE_PASSWORD = "PersonnelFlow123";

    @Autowired
    protected PersonnelLifecycleWriteService lifecycle;

    protected long deptTech;
    protected long deptMkt;
    protected long posDev;
    protected long posMkt;

    private static volatile long[] cachedSeedIds;

    @BeforeEach
    void establishFlowSession() {
        purgeFlowFixtures();
        long[] seeds = loadSeedIds();
        deptTech = seeds[0];
        deptMkt = seeds[1];
        posDev = seeds[2];
        posMkt = seeds[3];
        authSmokeAdmin(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        // 公出 10 型 V269 起 apply_hidden=true (发起侧收摊): 本套件多数用例把 10 当
        // 「无定义/通用内置型」夹具, 例前放开停发闸; 停发口径由 ApprovalFormFlowTest 专测
        // (该用例自己置 true 再断言拒因)
        jdbc.update("update hros_approval_custom_type set apply_hidden = false "
                + "where form_type = 10");
    }

    private long[] loadSeedIds() {
        long[] ids = cachedSeedIds;
        if (ids != null) {
            return ids;
        }
        ids = new long[] {
            idOf("select id from hros_department where serial_no = 'SEED-TECH' and deleted = false"),
            idOf("select id from hros_department where serial_no = 'SEED-MKT' and deleted = false"),
            idOf("select id from hros_position where job_title_number = 'ROLE-POST-05' and deleted = false"),
            idOf("select id from hros_position where job_title_number = 'ROLE-POST-15' and deleted = false")
        };
        cachedSeedIds = ids;
        return ids;
    }

    /** 工号 FLOW- 段的员工连同人事域子表物理清 (先子后主, 单次多语句往返, 重跑幂等) */
    private void purgeFlowFixtures() {
        String sub = "select id from hros_employee where emp_no like 'FLOW-%'";
        StringBuilder sql = new StringBuilder();
        for (String table : List.of("hros_emp_history", "hros_emp_career", "hros_emp_field_value",
                "hros_employee_leave", "hros_employee_transfer", "hros_emp_recycle",
                "hros_emp_contract", "hros_entry_token", "hros_emp_education",
                "hros_emp_work_exp", "hros_emp_emergency", "hros_emp_family")) {
            sql.append("delete from ").append(table).append(" where employee_id in (").append(sub).append("); ");
        }
        sql.append("delete from hros_employee where emp_no like 'FLOW-%'");
        jdbc.execute(sql.toString());
    }

    /** $.data.&lt;path&gt; 取标量并转字符串 (null 保持 null) */
    protected static String dataValue(String json, String path) {
        Object value = JsonPath.parse(json).read("$.data." + path, Object.class);
        return value == null ? null : String.valueOf(value);
    }

    /** $.data.&lt;path&gt; 取整数 (缺省 / null 记 0) */
    protected static int number(String json, String path) {
        Number value = JsonPath.parse(json).read("$.data." + path, Number.class);
        return value == null ? 0 : value.intValue();
    }

    /** 分页读端点: $.data.rows.rows 行列表 */
    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> rows(String json) {
        return JsonPath.parse(json).read("$.data.rows.rows", List.class);
    }

    /** 列表读端点: $.data.rows 直接是数组 */
    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> plainRows(String json) {
        return JsonPath.parse(json).read("$.data.rows", List.class);
    }

    protected long idOf(String sql) {
        Long id = jdbc.queryForObject(sql, Long.class);
        assertThat(id).isNotNull();
        return id;
    }

    /** 建档 + 确认入职 (probation=0 → 2 正式; >0 → 1 试用), 返回员工 id */
    protected long onboard(String empNo, String name, int probationMonths, LocalDate hireDate) {
        String hire = OaTime.DATE.format(hireDate);
        String saved = post("/api/personnel/employee/save", Map.of(
                "empNo", empNo, "empName", name, "sex", 1,
                "departmentId", String.valueOf(deptTech),
                "positionId", String.valueOf(posDev),
                "hireDate", hire, "probationMonths", probationMonths));
        assertThat(code(saved)).isEqualTo("OK");
        long id = Long.parseLong(dataValue(saved, "id"));
        String confirmed = post("/api/personnel/employee/confirm-entry", Map.of(
                "id", String.valueOf(id), "hireDate", hire,
                "probationMonths", probationMonths));
        assertThat(code(confirmed)).isEqualTo("OK");
        return id;
    }

    protected int workStatusOf(long id) {
        return jdbc.queryForObject("select work_status from hros_employee where id = ?",
                Integer.class, id);
    }

    protected boolean deletedOf(long id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select deleted from hros_employee where id = ?", Boolean.class, id));
    }

}
