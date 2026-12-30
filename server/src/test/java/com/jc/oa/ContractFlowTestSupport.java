package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 合同族集成测试夹具: 类型/主体 id 反查、签订造行、概况取数。
 * 员工桩沿用 {@link PersonnelFlowTestSupport} 的 FLOW- 段与 @BeforeEach 物理清。
 */
public abstract class ContractFlowTestSupport extends PersonnelFlowTestSupport {

    protected long typeId(int typeNumber) {
        Long id = jdbc.queryForObject("select id from hros_contract_type "
                + "where type_number = ? and deleted = false", Long.class, typeNumber);
        assertThat(id).isNotNull();
        return id;
    }

    protected long companyId() {
        return idOf("select id from hros_contract_company where deleted = false limit 1");
    }

    protected String signRaw(long employeeId, long typeId, String no, LocalDate start,
            LocalDate end) {
        Map<String, Object> body = end == null
                ? Map.of("employeeId", String.valueOf(employeeId),
                        "contractTypeId", String.valueOf(typeId),
                        "contractCompanyId", String.valueOf(companyId()),
                        "contractNo", no, "startDate", OaTime.DATE.format(start))
                : Map.of("employeeId", String.valueOf(employeeId),
                        "contractTypeId", String.valueOf(typeId),
                        "contractCompanyId", String.valueOf(companyId()),
                        "contractNo", no, "startDate", OaTime.DATE.format(start),
                        "endDate", OaTime.DATE.format(end));
        return post("/api/personnel/contract/sign", body);
    }

    protected long signId(long employeeId, long typeId, String no, LocalDate start, LocalDate end) {
        String body = signRaw(employeeId, typeId, no, start, end);
        assertThat(code(body)).isEqualTo("OK");
        return Long.parseLong(dataValue(body, "id"));
    }

    protected Map<String, Object> stats() {
        @SuppressWarnings("unchecked")
        Map<String, Object> row = (Map<String, Object>) JsonPath.parse(
                get("/api/personnel/contract/stats")).read("$.data.rows", Object.class);
        return row;
    }

    protected static long statOf(Map<String, Object> stats, String key) {
        Object value = stats.get(key);
        if (value == null) {
            return 0;
        }
        return value instanceof Number number ? number.longValue()
                : Long.parseLong(String.valueOf(value));
    }
}
