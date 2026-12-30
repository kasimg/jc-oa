package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 组件字段能力表纯枚举钉 (零 Spring; 读口注入端到端见 ApprovalComponentPresetFlowTest ——
 * 该件顶 300 行闸, 调班字段钉落本件; 断链修复刀 2026-12-03)。
 */
class ApprovalComponentEnumTest {

    @Test
    @DisplayName("调班字段能力表: 调班日期/目标班次锁名锁必填 (替换 startDate 单字段, 零迁移)")
    void shiftSwapFieldsLocked() {
        assertThat(ApprovalComponentEnum.SHIFT_SWAP.fields())
                .extracting("key", "name", "renameable", "requiredLocked", "input")
                .containsExactly(
                        tuple("workDate", "调班日期", false, true, true),
                        tuple("targetShiftId", "目标班次", false, true, true));
    }
}