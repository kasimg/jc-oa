package com.jc.oa.permission;

import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RowMasker;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * RowMasker 纯函数单测: FA2 末刀起类中只剩别名提取 (maskMoney/maskCustomer 两路递归脱敏
 * 随 Map 收窄链⑤⑥退役, 字段级语义在 MaskParityTest/golden-face), 对应存留函数照单钉死。
 */
@Tag("data-safety")
class RowMaskerTest {

    @Test
    @DisplayName("别名源取自 customers 行的 name→code; 没有该键就是空表 (不是异常)")
    void aliasesComeFromCustomerRows() {
        Map<String, Object> tables = Map.of("customers", List.of(
                Map.of("name", "北京快手科技有限公司", "code", "C101"),
                Map.of("name", "无代号客户", "code", "")));
        assertThat(RowMasker.customerAliases(tables))
                .containsExactly(Map.entry("北京快手科技有限公司", "C101"));
        assertThat(RowMasker.customerAliases(Map.of("projects", List.of()))).isEmpty();
    }

    @Test
    @DisplayName("简称同样进别名源 (批 2): 只换代名不换简称 = 给真名留侧门")
    void shortNameIsAnAliasToo() {
        Map<String, Object> tables = Map.of("customers", List.of(
                Map.of("name", "北京快手科技有限公司", "short", "快手", "code", "C101")));
        assertThat(RowMasker.customerAliases(tables))
                .containsAllEntriesOf(Map.of("北京快手科技有限公司", "C101", "快手", "C101"))
                .hasSize(2);
    }

    @Test
    @DisplayName("policy 装载 fail-fast: 读不出来的 JSON 与非法 scope 都拒绝启动, 不退回空表")
    void badPolicyRefusesToStart() {
        assertThatThrownBy(() -> new PermissionPolicy("{ 不是 JSON"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("拒绝启动");
        assertThatThrownBy(() -> new PermissionPolicy(
                "{\"readAcl\":{\"projects\":{\"readRoles\":[\"*\"],\"denyBases\":[],"
                        + "\"scope\":\"whoKnows\"}},\"writeAcl\":{}}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("scope 非法");
    }
}
