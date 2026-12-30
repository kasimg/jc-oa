package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 甲方 v7 细则算薪端到端 (总计划 §5 矩阵逐人逐项; 夹具口径见 PayrollEngineTestSupport)。
 * 2026-11-09 组件化刀改写: v7 公式改由计算类型引擎按项目配置绑定算, 不再按模板列名命中。
 */
class PayrollV7RulesFlowTest extends PayrollEngineTestSupport {

    @Test
    @DisplayName("§5 矩阵: #1 全勤 / #2 事假1.5 扣678.57+全勤全扣 / #3 迟到1次 扣30 (实发只扣一次) / #5 病假289.52 / #7 加班90+事假60.17")
    void v7MatrixScenarios() {
        long e1 = member(2024, 1, 5);
        seed(e1, 21, 0, 0, "0", "0", 0);
        long e2 = member(2024, 1, 5);
        seed(e2, 21, 0, 0, "1.500", "0", 0);
        long e3 = member(2024, 1, 5);
        seed(e3, 21, 1, 0, "0", "0", 0);
        long e5 = member(2024, 1, 5);
        seed(e5, 21, 0, 0, "0", "1.600", 0);
        long e7 = member(2024, 1, 5);
        seed(e7, 21, 0, 0, "0.133", "0", 180);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");

        Map<String, BigDecimal> c1 = columnsOf(e1);
        assertThat(c1.get(FULL_ATT)).isEqualByComparingTo("300");
        assertThat(c1.get(LATE)).isEqualByComparingTo("0");
        assertThat(c1.get(SENIORITY)).isEqualByComparingTo("100");
        assertThat(netOf(e1)).as("9500 + 全勤 300 + 工龄 100 (模板无个税列不代扣)").isEqualByComparingTo("9900");

        Map<String, BigDecimal> c2 = columnsOf(e2);
        assertThat(c2.get(PERSONAL)).isEqualByComparingTo("678.57");
        assertThat(c2.get(FULL_ATT)).as("全勤列不打折 (单扣)").isEqualByComparingTo("300");
        assertThat(c2.get(LATE)).as("事假超 1 天全勤全扣").isEqualByComparingTo("300");

        Map<String, BigDecimal> c3 = columnsOf(e3);
        assertThat(c3.get(LATE)).isEqualByComparingTo("30");
        assertThat(netOf(e3)).as("迟到 1 次实发只少 30").isEqualByComparingTo("9870");

        Map<String, BigDecimal> c5 = columnsOf(e5);
        assertThat(c5.get(SICK)).isEqualByComparingTo("289.52");
        assertThat(c5.get(LATE)).isEqualByComparingTo("0");

        Map<String, BigDecimal> c7 = columnsOf(e7);
        assertThat(c7.get(OT)).isEqualByComparingTo("90");
        assertThat(c7.get(PERSONAL)).isEqualByComparingTo("60.17");
        assertThat(c7.get(LATE)).isEqualByComparingTo("0");
        assertThat(basisOf(e7, OT)).contains("180 分钟");
    }

    @Test
    @DisplayName("§5 #8 当月 15 日入职: 工龄 0; #9 工龄 3 年 2 个月 = 150")
    void seniorityAndMidMonthJoin() {
        long e8 = member(2026, 10, 15);
        seed(e8, 12, 0, 0, "0", "0", 0);
        long e9 = member(2023, 8, 15);
        seed(e9, 21, 0, 0, "0", "0", 0);
        assertThat(code(generateAndCalculate(v7GroupId))).isEqualTo("OK");
        assertThat(columnsOf(e8).get(SENIORITY)).isEqualByComparingTo("0");
        assertThat(columnsOf(e9).get(SENIORITY)).isEqualByComparingTo("150");
    }

    }
