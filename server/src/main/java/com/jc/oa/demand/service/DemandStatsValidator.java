package com.jc.oa.demand.service;

import com.jc.oa.demand.DemandErrorCode;
import org.springframework.stereotype.Component;

/**
 * 需求统计范围闸 (红线 I 节 24: 多行规则外置, 与写链规则闸分件): 管理点持有人 = handlerId
 * 原样 (null = 全员); 非管理点只认本人 (我的统计 = 该员工作为受理人的单), 指名他人/全员
 * 拒 DEMAND-1011。门面判定单行调用由 DemandStatsService 做。
 */
@Component
public class DemandStatsValidator {

    /** 统计范围归依 (返回生效的 handler 过滤 id; null = 全员) */
    public Long scopeOf(Long actorId, Long handlerId, boolean manager) {
        if (manager) {
            return handlerId;
        }
        if (handlerId != null && !handlerId.equals(actorId)) {
            throw DemandErrorCode.MANAGE_DENIED.of();
        }
        return actorId;
    }
}