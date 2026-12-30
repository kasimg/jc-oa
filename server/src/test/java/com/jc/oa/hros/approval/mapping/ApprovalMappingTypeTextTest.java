package com.jc.oa.hros.approval.mapping;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 类型名解析唯一口 (D6 名称全局单源): 内置型 (code &lt; 2000) 恒读枚举词面 (V278 六改名后新词),
 * 自建型 (2000+) 读库行 name, 缺行折空串; null / 未登记码空串不炸展示。
 */
class ApprovalMappingTypeTextTest {

    @Test
    @DisplayName("内置型读枚举 (10=外出 / 2=转正申请); 自建型读库行; 缺行与未知码空串")
    void typeTextOfResolvesBySource() {
        Map<Integer, String> customNames = Map.of(2001, "合同会签", 2100, "报销");
        assertThat(ApprovalMapping.typeTextOf(10, customNames)).isEqualTo("外出");
        assertThat(ApprovalMapping.typeTextOf(2, customNames)).isEqualTo("转正申请");
        assertThat(ApprovalMapping.typeTextOf(2001, customNames)).isEqualTo("合同会签");
        assertThat(ApprovalMapping.typeTextOf(2002, customNames)).isEmpty();
        assertThat(ApprovalMapping.typeTextOf(null, customNames)).isEmpty();
    }
}