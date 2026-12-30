package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 行政+人事七条流程码位词值钉 (刀5 纯 seed 刀): V240 种子的模板码位 2120~2126 与
 * 名称、三套字典类型键逐字钉库 (照 FinFlowsSeedVocabularyTest 先例; 无 Java 常量
 * 单源, 期望值即词值单源本体现 —— 种子被改/迁移被删时本测试红)。
 */
class AdminHrFlowsSeedVocabularyTest extends OaIntegrationTest {

    /** V240 种入模板幂等补缺 (2026-11-12 跨类污染同债: 清 form_type>=2000 夹具类同 fork 先跑即卷走 2120~2126) */
    @BeforeEach
    void reseedV240() throws Exception {
        reseedFrom("db/reseed/admin-hr-flows.sql");
    }


    /** 七条流程码位 → 模板名逐字 (原站口径, V240 段二同源) */
    private static final Map<Integer, String> FORM_TYPES = Map.of(
            2120, "招聘需求",
            2121, "人事部绩效",
            2122, "用章",
            2123, "用车",
            2124, "图书借还",
            2125, "合同审批",
            2126, "绩效方案");

    /** 三套新字典类型键 → 首选项字典标签 (V240 段一同源; 值存选项文本快照) */
    private static final Map<String, String> DICT_TYPES = Map.of(
            "recruit_priority", "常规招聘",
            "seal_type", "公章",
            "vehicle_type", "车型1");

    @Test
    @DisplayName("七条行政人事流程码位与模板名逐字钉库 (V240 段二)")
    void adminHrFormTypesMatchSeed() {
        FORM_TYPES.forEach((formType, name) -> {
            String seeded = jdbc.queryForObject(
                    "select name from hros_approval_custom_type "
                            + "where form_type = ? and deleted = false",
                    String.class, formType);
            assertThat(seeded).as("模板 %s 名称", formType).isEqualTo(name);
        });
    }

    @Test
    @DisplayName("三套行政人事字典类型键与首选项钉库 (V240 段一)")
    void adminHrDictTypesMatchSeed() {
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
