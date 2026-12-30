package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.accounting.ProjectAccountingConstants;
import com.jc.oa.accounting.service.ProjectAccountingWriteService;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseInternalSettleDeleteLineRequest;
import com.jc.oa.baseoperating.dto.BaseInternalSettleSaveLineRequest;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementLineEntity;
import com.jc.oa.baseoperating.factory.BaseOperatingInternalSettleFactory;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementLineMapper;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementLogMapper;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingInternalSettleRefMapper.MountedDetailRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.ProjectRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingInternalSettleMapping.InternalSettleDetailView;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地内部结算月单写服务:
 * 1) 首行保存原子自动创建唯一月单（INSERT ... ON CONFLICT DO NOTHING + SELECT ... FOR UPDATE）;
 * 2) 严格复用 OaMoneyUtils.settleLine 计算入账金额，零容差汇总到月单主表;
 * 3) 支持追加、编辑与软删除，编辑/软删除原因必填，同事务写入 append-only 更正留痕;
 * 4) 软删除最后一行保留月单主表与历史，再次录入沿用原月单。
 */
@Service
@RequiredArgsConstructor
public class BaseOperatingInternalSettleWriteService {

    private final BaseOperatingInternalSettleValidator validator;
    private final BaseOperatingInternalSettleAccessValidator accessValidator;
    private final BaseOperatingInternalSettleSupport settleSupport;
    private final BaseOperatingInternalSettleFactory factory;
    private final BaseInternalSettlementMapper settlementMapper;
    private final BaseInternalSettlementLineMapper lineMapper;
    private final BaseInternalSettlementLogMapper logMapper;
    private final BaseOperatingInternalSettleQueryService queryService;
    private final ProjectAccountingWriteService accounting;

    @Transactional
    public InternalSettleDetailView saveLine(BaseInternalSettleSaveLineRequest req) {
        if (req.lineId() == null) {
            return createLine(req);
        }
        return updateLine(req);
    }

    @Transactional
    public InternalSettleDetailView deleteLine(BaseInternalSettleDeleteLineRequest req) {
        String reason = validator.requireReason(req.reason());
        BaseInternalSettlementLineEntity line = validator.requireActiveLine(req.lineId());
        BaseInternalSettlementEntity header = validator.requireSettlementForUpdate(line.getSettlementId());
        ProjectRow project = validator.requireProjectById(header.getProjectId());
        accessValidator.assertCanWrite(project, header.getBaseId());

        BigDecimal totalBefore = OaMoneyUtils.cents(header.getAmountTotal());
        String beforeSnap = BaseOperatingInternalSettleMapping.lineSnapshotJson(line);
        lineMapper.deleteById(line.getId());

        BigDecimal totalAfter = refreshHeaderTotals(header);
        logMapper.insert(factory.log(
                header.getId(), line.getId(), BaseOperatingConstants.INTERNAL_SETTLE_ACTION_DELETE,
                reason, beforeSnap, null, totalBefore, totalAfter,
                ActorUtils.idOrNull(), ActorUtils.nicknameOrSystem()));
        accounting.recompute(header.getProjectId(),
                ProjectAccountingConstants.TRIGGER_BASE_INTERNAL_SETTLE);
        return queryService.detail(header.getId(), null, null, null);
    }

    private InternalSettleDetailView createLine(BaseInternalSettleSaveLineRequest req) {
        ProjectRow project = validator.requireProjectByCode(req.projectCode());
        BaseRow base = validator.requireOperatingBase(req.baseId());
        accessValidator.assertCanWrite(project, base.id());
        YearMonth ym = validator.parseMonth(req.attributionMonth());
        validator.validateLineNumbers(req.approvedQty(), req.unitPrice(), req.coef(), req.bonus());
        MountedDetailRow detail = validator.requireMountedDetail(
                project.id(), base.id(), req.pricingDetailId());

        BaseInternalSettlementEntity header = upsertAndLockHeader(project, base, ym.toString());
        BigDecimal totalBefore = OaMoneyUtils.cents(header.getAmountTotal());
        BigDecimal refDailyQty = settleSupport.refDailyQty(
                project.id(), base.id(), detail.detailId(), ym);
        OaMoneyUtils.LineCalc calc = calculateLine(req);

        BaseInternalSettlementLineEntity line = factory.newLine(
                header.getId(), detail, ym.toString(), refDailyQty, calc, req.remark());
        lineMapper.insert(line);

        BigDecimal totalAfter = refreshHeaderTotals(header);
        String afterSnap = BaseOperatingInternalSettleMapping.lineSnapshotJson(line);
        String reason = OaTexts.firstNonBlank(
                OaTexts.trim(req.reason()), BaseOperatingConstants.INTERNAL_SETTLE_DEFAULT_CREATE_REASON);
        logMapper.insert(factory.log(
                header.getId(), line.getId(), BaseOperatingConstants.INTERNAL_SETTLE_ACTION_CREATE,
                reason, null, afterSnap, totalBefore, totalAfter,
                ActorUtils.idOrNull(), ActorUtils.nicknameOrSystem()));
        accounting.recompute(project.id(), ProjectAccountingConstants.TRIGGER_BASE_INTERNAL_SETTLE);
        return queryService.detail(header.getId(), null, null, null);
    }

    private InternalSettleDetailView updateLine(BaseInternalSettleSaveLineRequest req) {
        String reason = validator.requireReason(req.reason());
        validator.validateLineNumbers(req.approvedQty(), req.unitPrice(), req.coef(), req.bonus());
        BaseInternalSettlementLineEntity line = validator.requireActiveLine(req.lineId());
        BaseInternalSettlementEntity header = validator.requireSettlementForUpdate(line.getSettlementId());
        ProjectRow project = validator.requireProjectById(header.getProjectId());
        accessValidator.assertCanWrite(project, header.getBaseId());

        MountedDetailRow detail = Objects.equals(req.pricingDetailId(), line.getPricingDetailId())
                ? null
                : validator.requireMountedDetail(header.getProjectId(), header.getBaseId(), req.pricingDetailId());

        BigDecimal totalBefore = OaMoneyUtils.cents(header.getAmountTotal());
        String beforeSnap = BaseOperatingInternalSettleMapping.lineSnapshotJson(line);
        YearMonth ym = YearMonth.parse(header.getAttributionMonth());
        long targetDetailId = detail != null ? detail.detailId() : line.getPricingDetailId();
        BigDecimal refDailyQty = settleSupport.refDailyQty(
                header.getProjectId(), header.getBaseId(), targetDetailId, ym);

        factory.applyUpdate(line, detail, refDailyQty, calculateLine(req), req.remark());
        lineMapper.updateById(line);

        BigDecimal totalAfter = refreshHeaderTotals(header);
        String afterSnap = BaseOperatingInternalSettleMapping.lineSnapshotJson(line);
        logMapper.insert(factory.log(
                header.getId(), line.getId(), BaseOperatingConstants.INTERNAL_SETTLE_ACTION_UPDATE,
                reason, beforeSnap, afterSnap, totalBefore, totalAfter,
                ActorUtils.idOrNull(), ActorUtils.nicknameOrSystem()));
        accounting.recompute(header.getProjectId(),
                ProjectAccountingConstants.TRIGGER_BASE_INTERNAL_SETTLE);
        return queryService.detail(header.getId(), null, null, null);
    }

    private BaseInternalSettlementEntity upsertAndLockHeader(ProjectRow project, BaseRow base, String ym) {
        settlementMapper.insertIgnoreConflict(
                ActorUtils.idOrNull(), OaTime.now(),
                project.id(), OaTexts.text(project.code()), OaTexts.text(project.name()),
                base.id(), OaTexts.text(base.name()), ym);
        return settlementMapper.selectByKeyForUpdate(project.id(), base.id(), ym);
    }

    private BigDecimal refreshHeaderTotals(BaseInternalSettlementEntity header) {
        List<BaseInternalSettlementLineEntity> activeLines = lineMapper.selectList(
                Wrappers.<BaseInternalSettlementLineEntity>lambdaQuery()
                        .eq(BaseInternalSettlementLineEntity::getSettlementId, header.getId()));
        BigDecimal total = BigDecimal.ZERO;
        for (BaseInternalSettlementLineEntity item : activeLines) {
            total = OaMoneyUtils.sum(total, OaMoneyUtils.cents(item.getLineAmount()));
        }
        total = OaMoneyUtils.cents(total);
        int nextVersion = (header.getVersion() == null ? 1 : header.getVersion()) + 1;
        header.setActiveLineCount(activeLines.size());
        header.setAmountTotal(total);
        header.setVersion(nextVersion);
        settlementMapper.updateById(header);
        return total;
    }

    private static OaMoneyUtils.LineCalc calculateLine(BaseInternalSettleSaveLineRequest req) {
        return OaMoneyUtils.settleLine(new OaMoneyUtils.LineInput(
                req.approvedQty(), req.unitPrice(), null, false, req.coef(), req.bonus()));
    }
}
