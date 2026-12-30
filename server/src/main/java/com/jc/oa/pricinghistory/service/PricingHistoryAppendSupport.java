package com.jc.oa.pricinghistory.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.pricinghistory.entity.PricingHistoryEntity;
import com.jc.oa.pricinghistory.mapper.PricingHistoryMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 历史计价台账追加落库唯一出口: 按 dedup_key 幂等跳过, 只 insert 不 update/delete (历史只追加).
 */
@Component
@Transactional
@RequiredArgsConstructor
public class PricingHistoryAppendSupport {

    private final PricingHistoryMapper mapper;

    /** 追加一行; 已存在同 dedup_key 返回 false (重复保存/重试幂等) */
    public boolean append(PricingHistoryEntity entity) {
        normalize(entity);
        Long exists = mapper.selectCount(Wrappers.<PricingHistoryEntity>lambdaQuery()
                .eq(PricingHistoryEntity::getDedupKey, entity.getDedupKey()));
        if (exists != null && exists > 0) {
            return false;
        }
        mapper.insert(entity);
        return true;
    }

    private static void normalize(PricingHistoryEntity e) {
        if (e.getConditions() == null) {
            e.setConditions("[]");
        }
        if (e.getCalcBasis() == null) {
            e.setCalcBasis("{}");
        }
        if (e.getSnapshot() == null) {
            e.setSnapshot("{}");
        }
        if (e.getMissing() == null) {
            e.setMissing("[]");
        }
        if (e.getSourceVersion() == null) {
            e.setSourceVersion(1);
        }
        if (e.getManualOverride() == null) {
            e.setManualOverride(Boolean.FALSE);
        }
    }
}
