package com.jc.oa.permission;

import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.annotation.Masked;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SYSTEM 类字段锁定直测 (B1b, bootstrap退役计划 §七-5): 二级分类 = system 的登记格
 * 登记默认折算 VISIBLE —— 主键/编号/时间是渲染骨架不是业务信息, Q-1「能力不强制」唯一例外
 * (运行时建覆盖另有 SYS-0115 写闸, {@code SysadminFieldAclService.validated})。
 * 独立成类避 MaskParityTest 超 300 行 (HiddenColumnsTest 同款拆法)。
 */
class FieldAclSystemLockTest {

    /** 折叠专用 policy: id 登记为 HIDE 但分类 = system */
    private static final PermissionPolicy SYSTEM_LOCK_POLICY = new PermissionPolicy("""
            {"readAcl":{"customers":{"readRoles":["*"],"denyBases":[],"scope":"all"}},
             "writeAcl":{},
             "moneyExempt":[],
             "projectScopeKeys":[],
             "fieldAcl":{"customers":{"hide":["id"],"mask":[],"visible":[],
                 "categories":{"id":"system"}}}}
            """);

    /** 无基线快照身份 (与 MaskParityTest.role 同构, 三参版) */
    private static RoleView role(Map<String, Masked.Mode> states) {
        return new RoleView("finance", "finance", false, "all", List.of(), "赵一凡", null, states);
    }

    @Test
    @DisplayName("SYSTEM 类: 登记默认折算 VISIBLE; 层序不动 —— 覆盖/基线条目照常赢, 非 SYSTEM 照旧")
    void systemCategoryFoldedToVisible() {
        assertThat(SYSTEM_LOCK_POLICY.resolve("customers", "id", role(Map.of())))
                .isEqualTo(Masked.Mode.VISIBLE);
        // fold 只折登记默认层: 基线条目仍压得过 (seed 是代码级配置, 与运行时覆盖 SYS-0115 闸两回事)
        assertThat(SYSTEM_LOCK_POLICY.resolve("customers", "id",
                role(Map.of("customers.id", Masked.Mode.HIDE)))).isEqualTo(Masked.Mode.HIDE);
        // 非 SYSTEM 的 HIDE 登记照旧 HIDE (折算只认 system 分类)
        assertThat(new PermissionPolicy().resolve("receivables", "amount", role(Map.of())))
                .isEqualTo(Masked.Mode.HIDE);
    }
}
