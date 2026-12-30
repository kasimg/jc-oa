package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 框架协议号/签署日期写校验 (红线 I-24 外置组件): 号跨供应商唯一预检 + 签署日期非未来,
 * 三个写入口 (/save、/change-submit、confirm 回写) 共用一行委托。
 *
 * <p>空值语义与写侧归一一致: null/空白 = 未提供 = 跳过校验 (空白格的清空归 rewriteQuals;
 * 号按 trim 后比对, 与入库值同口径)。</p>
 */
@Component
@RequiredArgsConstructor
public class SupplierAgreementValidator {

    private final SupSupplierMapper supplierMapper;

    /** 号 (有值时) 不得被其他生效档占用; 日期 (有值时) 须可解析且不晚于今天 */
    public void check(Long supplierId, String agreementNo, String agreementSignedOn) {
        checkNo(supplierId, agreementNo);
        checkSignedOn(agreementSignedOn);
    }

    private void checkNo(Long supplierId, String agreementNo) {
        if (!OaTexts.hasText(agreementNo)) {
            return;
        }
        long count = supplierMapper.selectCount(Wrappers.<SupSupplierEntity>lambdaQuery()
                .eq(SupSupplierEntity::getAgreementNo, OaTexts.trim(agreementNo))
                .eq(SupSupplierEntity::getDeleted, false)
                .ne(SupSupplierEntity::getId, supplierId));
        if (count > 0) {
            throw SupplierErrorCode.AGREEMENT_NO_EXISTS.of();
        }
    }

    private void checkSignedOn(String agreementSignedOn) {
        if (!OaTexts.hasText(agreementSignedOn)) {
            return;
        }
        LocalDate signedOn = SupplierMapping.parseDate(OaTexts.trim(agreementSignedOn));
        if (signedOn == null) {
            throw SupplierErrorCode.FORMAT_BAD.of();
        }
        if (signedOn.isAfter(OaTime.today())) {
            throw SupplierErrorCode.AGREEMENT_SIGNED_FUTURE.of();
        }
    }
}