package com.jc.oa.project.service;

import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectRecycleRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.project.mapper.PrjProjectMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目状态逆流转写服务 (2026-12-18): 只开「已收款 → 执行中」一条逆向边 (月度轮回重新执行)。
 * 只改项目当前状态; 状态留痕与变更留痕纯追加, 业务数据原样保留; AR 推进与结算域不受影响。
 */
@Service
@RequiredArgsConstructor
public class ProjectRecycleWriteService {

    private final PrjProjectMapper projectMapper;
    private final ProjectLogWriter logs;
    private final ProjectQueryService queryService;
    private final ProjectRecycleValidator validator;
    private final ProjectAccountingWriteService accounting;

    /** 已收款 → 执行中: 可见性 + 状态闸 + 原因必填; 原态条件更新 + 双写状态留痕/变更留痕后回读聚合行 */
    @Transactional
    public ProjectRowView recycle(ProjectRecycleRequest req) {
        PrjProjectEntity current = ProjectPricingSupport.require(projectMapper, req.id());
        validator.assertTouchable(current);
        validator.assertRecyclable(current);
        String reason = validator.requireReason(req.reason());
        int from = ProjectMapping.STATUS_PAID;
        int to = ProjectMapping.STATUS_RUNNING;
        validator.assertApplied(projectMapper.advanceStatus(current.getId(), from, to));
        logs.status(current.getId(), from, to, reason);
        logs.change(current.getId(), ProjectLogActionEnum.RECYCLE, null, null, null,
                String.format(ProjectConstants.FMT_STATE_CHANGE, ProjectMapping.stateText(from),
                        ProjectMapping.stateText(to), reason));
        accounting.recompute(current.getId(), ProjectAccountingConstants.TRIGGER_PROJECT_RECYCLE);
        return queryService.rowOf(current.getId());
    }
}