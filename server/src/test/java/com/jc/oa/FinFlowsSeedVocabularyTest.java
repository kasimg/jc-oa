package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 财务五条流程码位词值钉 (刀4 纯 seed 刀): V239 种子的模板码位 2110~2114 与名称、
 * 四套字典类型键逐字钉库 (照 ReimEngineVocabularyTest 先例; 无 Java 常量单源,
 * 期望值即词值单源本体现 —— 种子被改/迁移被删时本测试红)。
 */
class FinFlowsSeedVocabularyTest extends OaIntegrationTest {

    /** V239 种入模板/字典幂等补缺 (2026-11-12 跨类污染同债: 清 form_type>=2000 夹具类同 fork 先跑即卷走 2110~2114) */
    @BeforeEach
    void reseedV239() throws Exception {
        reseedFrom("db/reseed/fin-flows.sql");
    }


    /** 五条流程码位 → 模板名逐字 (原站口径, V239 段三同源) */
    private static final Map<Integer, String> FORM_TYPES = Map.of(
            2110, "费用",
            2111, "借款",
            2112, "付款",
            2113, "发票开具",
            2114, "采购");

    /** 四套新字典类型键 → 首选项字典标签 (V239 段一同源; 值存选项文本快照) */
    private static final Map<String, String> DICT_TYPES = Map.of(
            "expense_flow_type", "差旅费",
            "loan_method", "现金",
            "pay_method", "银行卡",
            "inv_head_type", "企业单位");

    @Test
    @DisplayName("五条财务流程码位与模板名逐字钉库 (V239 段三)")
    void finFormTypesMatchSeed() {
        FORM_TYPES.forEach((formType, name) -> {
            String seeded = jdbc.queryForObject(
                    "select name from hros_approval_custom_type "
                            + "where form_type = ? and deleted = false",
                    String.class, formType);
            assertThat(seeded).as("模板 %s 名称", formType).isEqualTo(name);
        });
    }

    @Test
    @DisplayName("四套财务字典类型键与首选项钉库 (V239 段一)")
    void finDictTypesMatchSeed() {
        DICT_TYPES.forEach((dictType, firstLabel) -> {
            String typeName = jdbc.queryForObject(
                    "select dict_name from sys_dict_type "
                            + "where dict_type = ? and deleted = false",
                    String.class, dictType);
            assertThat(typeName).as("字典类型 %s", dictType).isNotBlank();
            String firstOption = jdbc.queryForObject(
                    "select dict_label from sys_dict_data "
                            + "where dict_type = ? and deleted = false "
                            + "order by dict_sort asc, id asc limit 1",
                    String.class, dictType);
            assertThat(firstOption).as("字典 %s 首选项", dictType).isEqualTo(firstLabel);
        });
    }
}
