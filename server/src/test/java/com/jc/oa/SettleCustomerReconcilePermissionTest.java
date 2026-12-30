package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 月度双侧对账权限沿用原范围 (ticket 12): 商务负责人/财务/管理员可读客户结算视图与月份对账;
 * 项目经理/普通员工不可读客户结算 (STL-0041), PM 聚合无客户字段; 供应商会话全部读口不发客户数据。
 */
@Tag("data-safety")
class SettleCustomerReconcilePermissionTest extends SettleCustomerTestSupport {

    private static final String CODE = "PRJ-REC-PERM";
    private static final String NAME = "对账权限项目";

    @Test
    void permissionsKeepExistingScopeForSupplierPmAndEmployee() {
        insertSup(9198, "对账供应商甲", "联系人甲", "4402****9198");
        fixtureProject(9102, CODE, NAME);
        String viewPath = "/api/settleCustomer?project=" + CODE + "&month=2026-12";
        String monthsPath = "/api/settleCustomerMonths?project=" + CODE;
        String bizSummary = "/api/settleBizSummary?project=" + CODE + "&month=2026-12";
        String projectSummary = "/api/settleProjectSummary?project=" + CODE + "&month=2026-12";
        String biz = bizCookie();
        assertThat(code(getAs(biz, viewPath))).isEqualTo("OK");
        assertThat(code(getAs(biz, monthsPath))).isEqualTo("OK");
        for (String denied : List.of(pmCookie(), employeeCookie())) {
            assertThat(code(getAs(denied, viewPath))).isEqualTo("STL-0041");
            assertThat(code(getAs(denied, monthsPath))).isEqualTo("STL-0041");
            assertThat(code(getAs(denied, bizSummary))).isEqualTo("STL-0041");
        }
        String pm = getAs(pmCookie(), projectSummary);
        assertThat(code(pm)).isEqualTo("OK");
        assertThat(pm).doesNotContain("customerEntered", "customerTotal", "customerAmount",
                "customerLines", "arPrice");
        String sup = supplierCookie(9198);
        for (String path : List.of(viewPath, monthsPath, projectSummary, bizSummary)) {
            String body = getAs(sup, path);
            assertThat(code(body)).isEqualTo("OK");
            assertThat(JsonPath.parse(body).read("$.data.rows", Object.class)).isNull();
        }
    }
}
