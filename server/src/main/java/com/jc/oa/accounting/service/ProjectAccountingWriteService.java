package com.jc.oa.accounting.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.dto.AccountingConfirmRequest;
import com.jc.oa.accounting.dto.ForecastOriginalRequest;
import com.jc.oa.accounting.dto.ForecastRemainingRequest;
import com.jc.oa.accounting.dto.ProjectForecastRowView;
import com.jc.oa.accounting.entity.AccountingConfirmEntity;
import com.jc.oa.accounting.entity.AccountingSnapshotEntity;
import com.jc.oa.accounting.factory.ProjectForecastFactory;
import com.jc.oa.accounting.mapper.AccountingConfirmMapper;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper;
import com.jc.oa.accounting.mapper.AccountingProjectRefMapper.ProjectRef;
import com.jc.oa.accounting.mapper.AccountingSnapshotMapper;
import com.jc.oa.accounting.mapper.ForecastAdjustmentMapper;
import com.jc.oa.accounting.mapper.ForecastOriginalMapper;
import com.jc.oa.accounting.mapping.ProjectForecastMapping;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目全期预估与经营核算写服务: 录入原始预估 (一次性)/调整剩余预估 (追加历史)/人工确认项;
 * 每次写入及跨域业务补录/更正/状态推进后同事务重算受影响项目, 比对快照并写业务时间线留痕。
 * 重算入口 {@link #recompute(Long, String)} 同时是 settle/reim/expense/project 域消费的窄门面。
 */
@Transactional
@Service
@RequiredArgsConstructor
public class ProjectAccountingWriteService {

    private final ProjectForecastValidator validator;
    private final ProjectForecastFactory factory;
    private final ProjectForecastQueryService queryService;
    private final ProjectAccountingTrailWriter trailWriter;
    private final AccountingProjectRefMapper projectRefMapper;
    private final ForecastOriginalMapper originalMapper;
    private final ForecastAdjustmentMapper adjustmentMapper;
    private final AccountingConfirmMapper confirmMapper;
    private final AccountingSnapshotMapper snapshotMapper;

    /** 录入原始预估 (每项目每类仅一次, 原始预估始终保留不被覆盖) */
    public ProjectForecastRowView saveOriginal(ForecastOriginalRequest req) {
        ProjectRef project = validator.requireProject(req == null ? null : req.project());
        ProjectForecastValidator.ForecastInput in = validator.originalInput(req);
        validator.requireOriginalAbsent(project.pid(), in.kind());
        originalMapper.insert(factory.original(project.pid(), in));
        recompute(project.pid(), originalTrigger(in));
        return queryService.rowOf(project.pid());
    }

    /** 调整剩余预估 (只覆盖尚未确认部分; 每次追加金额/时间/操作人/依据) */
    public ProjectForecastRowView adjustRemaining(ForecastRemainingRequest req) {
        ProjectRef project = validator.requireProject(req == null ? null : req.project());
        ProjectForecastValidator.ForecastInput in = validator.remainingInput(req);
        adjustmentMapper.insert(factory.adjustment(project.pid(), in));
        recompute(project.pid(), remainingTrigger(in));
        return queryService.rowOf(project.pid());
    }

    /** 人工确认经营核算项 (收入/供应商成本/其他费用; 幂等, 已确认不重复写入) */
    public ProjectForecastRowView confirmItem(AccountingConfirmRequest req) {
        ProjectRef project = validator.requireProject(req == null ? null : req.project());
        String item = validator.confirmItem(req);
        String basis = validator.confirmBasis(req);
        long existing = confirmMapper.selectCount(Wrappers.<AccountingConfirmEntity>lambdaQuery()
                .eq(AccountingConfirmEntity::getProjectId, project.pid())
                .eq(AccountingConfirmEntity::getItem, item));
        if (existing > 0) {
            return queryService.rowOf(project.pid());
        }
        confirmMapper.insert(factory.confirm(project.pid(), item, basis));
        recompute(project.pid(), "确认" + ProjectForecastMapping.itemText(item) + "：" + basis);
        return queryService.rowOf(project.pid());
    }

    /**
     * 重算受影响项目的已确认收支/最新预估/偏差/结余与经营核算状态 (跨域钩子同事务调用):
     * 与上次快照比对, 有变化才更新快照并写业务时间线留痕; 每次实时计算, 不依赖快照出数。
     */
    public void recompute(Long projectId, String trigger) {
        if (projectId == null) {
            return;
        }
        ProjectRef project = projectRefMapper.byId(projectId);
        if (project == null) {
            return;
        }
        ProjectAccountingResult result = queryService.compute(projectId);
        if (result == null) {
            return;
        }
        Map<String, Object> after = ProjectForecastMapping.snapshotMap(result);
        AccountingSnapshotEntity snapshot = snapshotOf(projectId);
        Map<String, Object> before = snapshot == null ? ProjectForecastMapping.emptySnapshotMap()
                : OaJsonb.readMap(snapshot.getResultJson());
        if (before.equals(after)) {
            return;
        }
        trailWriter.recordRecompute(project, before, after, OaTexts.trim(trigger));
        persistSnapshot(snapshot, projectId, after, result.accountingState());
    }

    private AccountingSnapshotEntity snapshotOf(Long projectId) {
        return snapshotMapper.selectOne(Wrappers.<AccountingSnapshotEntity>lambdaQuery()
                .eq(AccountingSnapshotEntity::getProjectId, projectId).last("limit 1"));
    }

    private void persistSnapshot(AccountingSnapshotEntity snapshot, Long projectId,
            Map<String, Object> after, String state) {
        if (snapshot == null) {
            snapshotMapper.insert(factory.snapshot(projectId, OaJsonb.write(after), state));
            return;
        }
        snapshot.setResultJson(OaJsonb.write(after));
        snapshot.setAccountingState(state);
        snapshotMapper.updateById(snapshot);
    }

    private static String originalTrigger(ProjectForecastValidator.ForecastInput in) {
        return "录入原始预估" + ProjectForecastMapping.kindCodeText(in.kind()) + "：" + in.basis();
    }

    private static String remainingTrigger(ProjectForecastValidator.ForecastInput in) {
        return "调整剩余预估" + ProjectForecastMapping.kindCodeText(in.kind()) + "：" + in.basis();
    }
}
