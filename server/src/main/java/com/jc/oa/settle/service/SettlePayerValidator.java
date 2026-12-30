package com.jc.oa.settle.service;

import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapper.SettleRefMapper;
import org.springframework.stereotype.Component;

/**
 * 打款公司规则校验 (外置, 照域内 *Validator 惯例):
 * 字典 payer 行是打款公司唯一维护入口 —— 提交的短名在 settle_payer 与字典都查无即拒 (STL-0036),
 * 无任何默认兜底 (打款公司全流程必填, 2026-12-17 刀 2)。
 */
@Component
public class SettlePayerValidator {

    /** 字典 payer 行必须存在 (查无 → STL-0036, {} = 提交的短名) */
    public void requireRegistered(SettleRefMapper.PayerDictRef row, String name) {
        if (row == null) {
            throw SettleErrorCode.PAYER_NOT_REGISTERED.of(name);
        }
    }

}
