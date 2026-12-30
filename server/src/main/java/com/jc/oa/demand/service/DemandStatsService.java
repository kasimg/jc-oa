package com.jc.oa.demand.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandStatsView;
import com.jc.oa.demand.entity.DemandMainEntity;
import com.jc.oa.demand.mapper.DemandMainMapper;
import com.jc.oa.demand.service.support.DemandMonthSupport;
import com.jc.oa.demand.service.support.DemandStatsSupport;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度统计读服务 (GET /api/demand/stats, 读键 demandStats)。
 *
 * <p>本人 = 我的统计: 范围 = 该员工作为受理人的单 (域绩效视角, 照任务计划 §3.2
 * 「stats=本人或 admin」); 管理点持有人可看全员 (handlerId 空) 或按受理人筛选。
 * 非管理点指名他人/全员 → DEMAND-1011 (与「全部需求」列表同口径)。月份缺省 = 当月,
 * 非法值 COMMON-0001。公式本体在 {@link DemandStatsSupport} (纯函数, 零 IO)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class DemandStatsService {

    private final DemandMainMapper mainMapper;
    private final DemandStatsValidator validator;
    private final PointGate points;

    /** 月内统计 (handlerId 仅管理点有效; 其余只认本人) */
    public DemandStatsView monthly(String monthText, Long handlerId) {
        LoginPrincipal actor = ActorUtils.require();
        Long scope = validator.scopeOf(actor.userId(), handlerId,
                points.holds(DemandConstants.MANAGE_POINT));
        YearMonth month = DemandMonthSupport.of(monthText);
        return DemandStatsSupport.of(month, rows(scope, month));
    }

    /** 月窗口候选行: 提交/完成/关闭任一落在月内 (各指标按各自锚点再分组) */
    private List<DemandMainEntity> rows(Long handlerId, YearMonth month) {
        LocalDateTime start = DemandMonthSupport.start(month);
        LocalDateTime end = DemandMonthSupport.end(month);
        return mainMapper.selectList(Wrappers.<DemandMainEntity>lambdaQuery()
                .eq(handlerId != null, DemandMainEntity::getHandlerUserId, handlerId)
                .and(w -> w.ge(DemandMainEntity::getSubmittedAt, start)
                        .lt(DemandMainEntity::getSubmittedAt, end)
                        .or().ge(DemandMainEntity::getFinishedAt, start)
                        .lt(DemandMainEntity::getFinishedAt, end)
                        .or().ge(DemandMainEntity::getClosedAt, start)
                        .lt(DemandMainEntity::getClosedAt, end)));
    }
}