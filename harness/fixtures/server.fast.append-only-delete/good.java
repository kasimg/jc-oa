package com.jc.oa.fin.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.job.entity.SysJobRunEntity;
import com.jc.oa.common.job.mapper.SysJobRunMapper;
import com.jc.oa.fin.entity.PrjPricingEntity;
import com.jc.oa.fin.mapper.PrjPricingMapper;

/** fixture good: ① 非 append-only 表随便删 ② append-only 表带行内登记 (两种放行形态)。 */
public class GoodFixture {

    private final PrjPricingMapper pricingMapper;
    private final SysJobRunMapper runMapper;

    public void dropPricing(Long id) {
        pricingMapper.delete(Wrappers.<PrjPricingEntity>lambdaQuery().eq(PrjPricingEntity::getId, id));
    }

    public void pruneRuns(Long jobId) {
        // append-only-ok: fixture 登记放行 (保留期治理点名例外)
        runMapper.delete(Wrappers.<SysJobRunEntity>lambdaQuery()
                .eq(SysJobRunEntity::getJobId, jobId)
                .lt(SysJobRunEntity::getStartedAt, OaTime.now().minusDays(30)));
    }
}
