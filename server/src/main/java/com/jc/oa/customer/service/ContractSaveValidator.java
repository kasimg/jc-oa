package com.jc.oa.customer.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.entity.CusContractEntity;
import com.jc.oa.customer.mapper.CusContractMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 合同写校验 (红线 I-24 外置组件): 编号唯一性预检, service 一行委托。
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 多行规则校验形状照此 —— 规则外置 *Validator @Component
 * (可查库, 抛域 ErrorCode), service 里禁 if-throw 规则块堆。</p>
 */
@Component
@RequiredArgsConstructor
public class ContractSaveValidator {

    private final CusContractMapper contractMapper;

    /** BR-CUS-合同: 编号全局唯一 (更新排除自身; @TableLogic 自动排除已删行) */
    public void assertNoUnique(String no, CusContractEntity self) {
        LambdaQueryWrapper<CusContractEntity> q = Wrappers.<CusContractEntity>lambdaQuery()
                .eq(CusContractEntity::getNo, no);
        if (self != null) {
            q.ne(CusContractEntity::getId, self.getId());
        }
        if (contractMapper.selectCount(q) > 0) {
            // 文案逐字照 SRC ContractForm 前端自查重（带编号），与前端 mock 轨同源
            throw CustomerErrorCode.CONTRACT_NO_EXISTS.of(no);
        }
    }
}