package com.jc.oa.code;

import com.jc.oa.common.code.CodeNumbers;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 发号序号口径单测 (OPT-B2) —— 纯函数，不连库不启 Spring。
 * 尾巴取前导数字这一格跟的是 SRC {@code RowsController.leadingInt} +
 * {@code NextCodeTailTest}（0924-01 第 19 条），与本类初版「后缀必须全是数字」相反。
 */
class CodeNumbersTest {

    @Test
    void emptyPrefixStartsAtOne() {
        assertThat(CodeNumbers.next("SA-2609-", 3, List.of())).isEqualTo("SA-2609-001");
    }

    @Test
    void takesMaxSuffixAndPads() {
        assertThat(CodeNumbers.next("SA-2609-", 3, List.of("SA-2609-001", "SA-2609-007", "SA-2609-003")))
                .isEqualTo("SA-2609-008");
    }

    @Test
    void widthOneDoesNotPad() {
        assertThat(CodeNumbers.next("AR-2609-", 1, List.of("AR-2609-9"))).isEqualTo("AR-2609-10");
    }

    @Test
    void tailLeadingDigitsAlignWithSrc() {
        // 对齐 SRC NextCodeTailTest 的四例：001-B → 1 / 012-B → 12 / abc → 0 / 空尾巴 → 0
        assertThat(CodeNumbers.maxSuffix("UG-", List.of("UG-001-B"))).isEqualTo(1);
        assertThat(CodeNumbers.maxSuffix("UG-", List.of("UG-012-B"))).isEqualTo(12);
        assertThat(CodeNumbers.maxSuffix("UG-", List.of("UG-abc"))).isZero();
        assertThat(CodeNumbers.maxSuffix("UG-", List.of("UG-"))).isZero();
        // 数字出现在非首位不算（UG-b9 尾巴不是数字起头 → 0）
        assertThat(CodeNumbers.maxSuffix("UG-", List.of("UG-b9"))).isZero();
    }

    @Test
    void suffixedRowCountsTowardMax() {
        // 原「UG-007-B 跳过 ⇒ 最大 7」的期望翻转成「带后缀的号计入最大 ⇒ 12」：
        // 那个月只有带后缀的号时旧口径当 0 算 ⇒ 又发出同一张基础号，前端补 -B 正好撞上已存在的单
        // （0924-01 供应商自己发起补结算单撞出来的，SRC 注释直书该缺陷史；SB- 在 SRC 走通用发号，
        //  本仓结算单号按供应商主键派生不入册，这条断言测的是共用算法本身）
        assertThat(CodeNumbers.maxSuffix("UG-", Arrays.asList("UG-007", "UG-abc", "UG-", "UG-012-B", "AR-2609-01", null)))
                .isEqualTo(12);
        assertThat(CodeNumbers.next("SB-2612-", 3, List.of("SB-2612-001-B"))).isEqualTo("SB-2612-002");
    }

    @Test
    void hugeDirtyTailCapsAtNineDigitsInsteadOfBlowingUp() {
        // 旧口径「超过 9 位当没看见」→ 新口径取前 9 位：脏档照样发得出号、不抛异常
        assertThat(CodeNumbers.maxSuffix("UG-", List.of("UG-99999999999"))).isEqualTo(999999999);
        assertThat(CodeNumbers.next("UG-", 3, List.of("UG-99999999999"))).isEqualTo("UG-1000000000");
    }

    @Test
    void monthCodeKeepsLastFour() {
        assertThat(CodeNumbers.monthCode("2026-09")).isEqualTo("2609");
        assertThat(CodeNumbers.monthCode("202609")).isEqualTo("2609");
        assertThat(CodeNumbers.monthCode("26")).isEqualTo("26");
        assertThat(CodeNumbers.monthCode(null)).isEmpty();
        // 期间空串不越界：仍出得到一个号 (发号端点侧把这种入参判成参数校验失败，见 NextCodeTest)
        assertThat(CodeNumbers.next("SA-" + CodeNumbers.monthCode("") + "-", 3, List.of())).isEqualTo("SA--001");
    }
}
