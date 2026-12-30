package com.jc.oa.common.web.tablefilter;

import com.jc.oa.common.permission.BootstrapNarrower;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.web.BizException;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * TableFilterGate 与 ReadGate / FieldAclRules 联动纯单测:
 * 验证基于真实 PermissionPolicy 的字段 ACL 隐藏列在筛选、排序、分面三入口统一拒绝。
 */
class TableFilterGateTest {

    private static final TableFilterRegistry REGISTRY = TableFilterRegistry.builder()
            .textCol("empName", "e.emp_name")
            .textCol("mobile", "e.mobile", Set.of("mobile"))
            .numberCol("amount", "e.amount", Set.of("amount"))
            .build();

    @Test
    @DisplayName("employee 基线对 FieldAcl HIDE 列不可筛选、不可排序、不可分面; admin 可正常通过")
    void enforcesFieldAclFromReadGate() {
        String policyJson = """
                {
                  "readAcl": {"projects": {"readRoles": ["*"], "denyBases": [], "scope": "all"}},
                  "writeAcl": {},
                  "moneyExempt": [],
                  "projectScopeKeys": [],
                  "fieldAcl": {"projects": {"hide": ["amount"], "mask": [], "visible": []}}
                }
                """;
        PermissionPolicy policy = new PermissionPolicy(policyJson);
        ReadGate readGate = new ReadGate(new BootstrapNarrower(policy), List::of);
        RoleView employeeRole = new RoleView("employee", "employee", false, "all", List.of(), "员工");
        RoleView adminRole = new RoleView("admin", "admin", true, "all", List.of(), "管理员");

        TableFilterGate employeeGate = new TableFilterGate(
                readGate, () -> employeeRole, (NamedParameterJdbcTemplate) null);
        assertThat(employeeGate.hiddenColumns("projects")).containsExactly("amount");
        assertThatThrownBy(() -> employeeGate.parseAndValidate(
                "projects", REGISTRY, "{\"amount\":{\"min\":\"1\"}}", null, null))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode().code())
                .isEqualTo("TF-1003");
        assertThatThrownBy(() -> employeeGate.parseAndValidate(
                "projects", REGISTRY, null, "amount", "asc"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode().code())
                .isEqualTo("TF-1003");
        assertThatThrownBy(() -> employeeGate.validateFacetCol("projects", REGISTRY, "amount"))
                .isInstanceOf(BizException.class)
                .extracting(e -> ((BizException) e).getErrorCode().code())
                .isEqualTo("TF-1003");

        TableFilterGate adminGate = new TableFilterGate(
                readGate, () -> adminRole, (NamedParameterJdbcTemplate) null);
        // 即使未传 baselineStates, 显式覆盖/无隐藏列集验证正常放行
        assertThat(adminGate.parseAndValidate(
                "projects", REGISTRY, "{\"empName\":{\"contains\":\"张\"}}", "empName", "asc").hasSort())
                .isTrue();
    }
}
