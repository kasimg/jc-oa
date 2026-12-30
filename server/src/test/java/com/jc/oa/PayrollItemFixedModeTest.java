package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.common.web.BizException;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollItemValidator;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 固定值分类闸 (V281 方案 D13/D32/D39): PayrollItemValidator 纯方法单测, 不起 Spring 上下文;
 * resolveFixedValueMode 不触 DB, 两个协作件桩传 null 即可。
 */
class PayrollItemFixedModeTest {

    private final PayrollItemValidator validator = new PayrollItemValidator(null, null);

    @Test
    @DisplayName("固定值 + 按项目带出配置 + 每月手填 → SAL-1123")
    void prjFixedCannotBeMonthly() {
        assertThatThrownBy(() -> validator.resolveFixedValueMode(
                PayrollItemValueKindEnum.FIXED_VALUE, PayrollItemFixedModeEnum.MONTHLY.code(),
                prjFixedConfig(), null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code())
                        .isEqualTo("SAL-1123"));
    }

    @Test
    @DisplayName("固定值 + 非码值分类 → SAL-1127")
    void nonCodeModeRejected() {
        assertThatThrownBy(() -> validator.resolveFixedValueMode(
                PayrollItemValueKindEnum.FIXED_VALUE, 9, PayrollItemCalcConfig.EMPTY, null))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code())
                        .isEqualTo("SAL-1127"));
    }

    @Test
    @DisplayName("非固定值类型传每月手填 → 静默归基准值")
    void nonFixedKindAlwaysBase() {
        assertThat(validator.resolveFixedValueMode(PayrollItemValueKindEnum.SENIORITY,
                PayrollItemFixedModeEnum.MONTHLY.code(), PayrollItemCalcConfig.EMPTY, null))
                .isEqualTo(PayrollItemFixedModeEnum.BASE.code());
    }

    @Test
    @DisplayName("固定值普通项目每月手填 → 落 2")
    void plainFixedCanBeMonthly() {
        assertThat(validator.resolveFixedValueMode(PayrollItemValueKindEnum.FIXED_VALUE,
                PayrollItemFixedModeEnum.MONTHLY.code(), PayrollItemCalcConfig.EMPTY, null))
                .isEqualTo(PayrollItemFixedModeEnum.MONTHLY.code());
    }

    @Test
    @DisplayName("未传分类: 编辑保留原值 / 新增基准值")
    void nullModeKeepsCurrentOrDefaultBase() {
        PayrollItemEntity current = new PayrollItemEntity();
        current.setFixedValueMode(PayrollItemFixedModeEnum.MONTHLY.code());
        assertThat(validator.resolveFixedValueMode(PayrollItemValueKindEnum.FIXED_VALUE, null,
                PayrollItemCalcConfig.EMPTY, current)).isEqualTo(PayrollItemFixedModeEnum.MONTHLY.code());
        assertThat(validator.resolveFixedValueMode(PayrollItemValueKindEnum.FIXED_VALUE, null,
                PayrollItemCalcConfig.EMPTY, null)).isEqualTo(PayrollItemFixedModeEnum.BASE.code());
    }

    /** 带「按项目带出」配置形状: projectId 非空 + unitFixed 非空 (= hasPrjFixed) */
    private static PayrollItemCalcConfig prjFixedConfig() {
        return new PayrollItemCalcConfig(List.of(), null, null, null, null, 7L, "PRJ-X",
                List.of(), List.of(new PayrollItemCalcConfig.UnitFixed("小时", new BigDecimal("10"))));
    }
}