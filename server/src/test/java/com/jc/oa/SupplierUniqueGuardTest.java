package com.jc.oa;

import com.jc.oa.common.web.BizException;
import com.jc.oa.supplier.service.SupplierUniqueGuard;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.assertj.core.api.InstanceOfAssertFactories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * F160 单测: 撞唯一位 → 人话业务码的映射表 —— 三枚约束名各归其码, 未知约束名
 * 与识别不出约束名的原样重抛 (保持 SYS-500 兜底), 正常路径透传。约束名取自
 * Spring 转译后的 message 链正则; 真库整链行为由 SupplierUniqueF160Test 集成覆盖。
 */
class SupplierUniqueGuardTest {

    private static BizException thrownBy(DuplicateKeyException e) {
        return assertThatThrownBy(() -> SupplierUniqueGuard.guard(() -> {
            throw e;
        })).isInstanceOf(BizException.class).asInstanceOf(
                InstanceOfAssertFactories.type(BizException.class)).actual();
    }

    @Test
    void nameConstraintMapsToSup0001() {
        BizException e = thrownBy(new DuplicateKeyException(
                "duplicate key value violates unique constraint \"uk_sup_supplier_name\""));
        assertThat(e.getErrorCode().code()).isEqualTo("SUP-0001");
        assertThat(e.getMessage()).isEqualTo("供应商名称已存在");
    }

    @Test
    void creditCodeConstraintMapsToSup0011() {
        BizException e = thrownBy(new DuplicateKeyException(
                "duplicate key value violates unique constraint \"uk_sup_supplier_credit_code\""));
        assertThat(e.getErrorCode().code()).isEqualTo("SUP-0011");
        assertThat(e.getMessage()).contains("已删除的供应商档也占用税号");
    }

    @Test
    void phoneConstraintMapsToSup0012() {
        BizException e = thrownBy(new DuplicateKeyException(
                "duplicate key value violates unique constraint \"uk_sup_contact_phone\""));
        assertThat(e.getErrorCode().code()).isEqualTo("SUP-0012");
        assertThat(e.getMessage()).isEqualTo("该手机号已被其他联系人使用");
    }

    @Test
    void unknownConstraintRethrowsOriginal() {
        DuplicateKeyException origin = new DuplicateKeyException(
                "duplicate key value violates unique constraint \"uk_sup_bank_account\"");
        assertThatThrownBy(() -> SupplierUniqueGuard.guard(() -> {
            throw origin;
        })).isSameAs(origin);
    }

    @Test
    void noConstraintHintRethrowsOriginal() {
        DuplicateKeyException origin = new DuplicateKeyException("could not execute statement");
        assertThatThrownBy(() -> SupplierUniqueGuard.guard(() -> {
            throw origin;
        })).isSameAs(origin);
    }

    @Test
    void plainActionPassesThrough() {
        int[] box = new int[1];
        SupplierUniqueGuard.guard(() -> box[0] = 41);
        assertThat(box[0]).isEqualTo(41);
    }
}
