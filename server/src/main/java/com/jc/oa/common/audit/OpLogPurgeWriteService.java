package com.jc.oa.common.audit;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.audit.entity.SysOpLogEntity;
import com.jc.oa.common.base.OaTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 操作日志保留期治理写服务 (2026-11-14 定时任务刀)。
 *
 * <p>append-only 表的删除是红线 18 的点名例外 (V260 迁移头注登记): 审计流水只增不减会撑爆库,
 * 保留期外到期直接删。本类是唯一的删除入口, 定时任务 Handler 只做接线。</p>
 */
@Service
@RequiredArgsConstructor
public class OpLogPurgeWriteService {

    private final SysOpLogMapper opLogMapper;

    /** 删除 created_at 早于 now − retainDays 的行, 返回删除条数 */
    @Transactional
    public int purgeOlderThan(int retainDays) {
        // append-only-ok: 保留期治理点名例外 (V260 迁移头注登记; 本类是唯一删除入口)
        return opLogMapper.delete(Wrappers.<SysOpLogEntity>lambdaQuery()
                .lt(SysOpLogEntity::getCreatedAt, OaTime.now().minusDays(retainDays)));
    }
}
