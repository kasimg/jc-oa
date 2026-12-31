package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 工单 08 Flyway V482 高频缺失索引真 PG 验证:
 * settle_bill_apply(bill_id) / sys_user_role(role_id) / sys_role_menu(menu_id)。
 */
class HotLookupIndexesMigrationTest extends OaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("V482 补齐三组高频缺失索引且定义匹配目标表与列")
    void hotLookupIndexesExist() {
        List<String> indexes = jdbc.queryForList(
                "SELECT indexname FROM pg_indexes "
                        + "WHERE schemaname = 'public' AND indexname IN ("
                        + "'idx_settle_bill_apply_bill_id', "
                        + "'idx_sys_user_role_role_id', "
                        + "'idx_sys_role_menu_menu_id') ORDER BY indexname",
                String.class);
        assertThat(indexes).containsExactly(
                "idx_settle_bill_apply_bill_id",
                "idx_sys_role_menu_menu_id",
                "idx_sys_user_role_role_id");

        String settleDef = jdbc.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' "
                        + "AND indexname = 'idx_settle_bill_apply_bill_id'", String.class);
        String userRoleDef = jdbc.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' "
                        + "AND indexname = 'idx_sys_user_role_role_id'", String.class);
        String roleMenuDef = jdbc.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' "
                        + "AND indexname = 'idx_sys_role_menu_menu_id'", String.class);
        assertThat(settleDef).contains("ON public.settle_bill_apply").contains("(bill_id)");
        assertThat(userRoleDef).contains("ON public.sys_user_role").contains("(role_id)");
        assertThat(roleMenuDef).contains("ON public.sys_role_menu").contains("(menu_id)");
    }
}
