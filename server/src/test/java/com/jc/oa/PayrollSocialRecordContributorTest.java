package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollSocialRecordContributor;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 社保台账聚合贡献器单测 (1a 刀 V248): 险类归并 + 组覆写口径 + 未参保零条。
 * 钉两条易漂口径: ①公积金按项目名关键词归 2 类 ②比例走 rateFor(组) 与引擎同源。
 */
class PayrollSocialRecordContributorTest {

    private static final long SI_BASE = 20;
    private static final long FUND_BASE = 21;
    private static final long GROUP_ID = 1L;

    private final PayrollSocialRecordContributor contributor = new PayrollSocialRecordContributor();

    @Test
    @DisplayName("养老个人 8% + 养老单位 16% 合成一条社保条, 个人/单位分桶")
    void socialBucket() {
        List<PayrollSocialRecordContributor.Contribution> rows = contributor.apply(
                List.of(item("养老", PayrollItemCategoryEnum.DEDUCTION, SI_BASE, "0.08", null),
                        item("养老（单位）", PayrollItemCategoryEnum.GROSS, SI_BASE, "0.16", null)),
                Map.of(SI_BASE, new BigDecimal("5025")), GROUP_ID);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).fundKind()).isEqualTo(1);
        assertThat(rows.get(0).baseAmount()).isEqualByComparingTo("5025");
        assertThat(rows.get(0).personalAmount()).isEqualByComparingTo("402.00");
        assertThat(rows.get(0).companyAmount()).isEqualByComparingTo("804.00");
    }

    @Test
    @DisplayName("公积金项目名归 2 类, 与社保分两条")
    void fundBucket() {
        List<PayrollSocialRecordContributor.Contribution> rows = contributor.apply(
                List.of(item("养老", PayrollItemCategoryEnum.DEDUCTION, SI_BASE, "0.08", null),
                        item("公积金", PayrollItemCategoryEnum.DEDUCTION, FUND_BASE, "0.12", null)),
                Map.of(SI_BASE, new BigDecimal("5025"), FUND_BASE, new BigDecimal("5000")), GROUP_ID);
        assertThat(rows).extracting(PayrollSocialRecordContributor.Contribution::fundKind)
                .containsExactly(1, 2);
        assertThat(rows.get(1).personalAmount()).isEqualByComparingTo("600.00");
    }

    private static PayrollItemEntity item(String name, PayrollItemCategoryEnum category,
            long baseItemId, String rate, List<PayrollItemCalcConfig.GroupRate> overrides) {
        PayrollItemEntity entity = new PayrollItemEntity();
        entity.setName(name);
        entity.setCategory(category.code());
        entity.setValueKind(PayrollItemValueKindEnum.RATE_BASE.code());
        entity.setCalcConfig(new PayrollItemCalcConfig(List.of(), null, null, null, null, null, null,
                List.of(), List.of(), baseItemId, new BigDecimal(rate),
                overrides == null ? List.of() : overrides, null, null, null).write());
        return entity;
    }
}
