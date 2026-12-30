package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ProjectDetailBaseMountRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.project.mapper.PrjPricingBaseMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.service.ProjectBasePricingValidator.PlannedBaseMount;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目执行计价明细挂载基地与参考价写服务 (ticket 03):
 * 支持同明细同时挂载多个基地与供应商, 按基地独立维护执行参考价;
 * 首次报价免原因, 修改/清空/取消挂载已有报价必填原因并写调价历史。
 */
@Service
@RequiredArgsConstructor
public class ProjectBasePricingWriteService {

    private final PrjPricingBaseMapper pricingBaseMapper;
    private final PrjPricingLineMapper lineMapper;
    private final ProjectTouchScopeValidator touchScope;
    private final ProjectBasePricingValidator validator;
    private final ProjectPricingChangeValidator changeValidator;
    private final ProjectPricingHistoryHook pricingHistoryHook;
    private final ProjectLogWriter logs;
    private final ProjectQueryService queryService;

    @Transactional
    public ProjectRowView saveDetailBases(ProjectDetailBaseMountRequest req) {
        PrjProjectEntity project = touchScope.require(req.id());
        PrjPricingEntity detail = validator.requireDetail(project.getId(), req.detailId());
        List<PrjPricingBaseEntity> existing = pricingBaseMapper.selectList(
                Wrappers.<PrjPricingBaseEntity>lambdaQuery()
                        .eq(PrjPricingBaseEntity::getProjectId, project.getId())
                        .eq(PrjPricingBaseEntity::getExecutionDetailId, detail.getId())
                        .orderByAsc(PrjPricingBaseEntity::getSortNo)
                        .orderByAsc(PrjPricingBaseEntity::getId));
        Set<Long> existingBaseIds = existing.stream()
                .map(PrjPricingBaseEntity::getBaseId).collect(Collectors.toSet());
        List<PlannedBaseMount> planned = validator.parseAndValidate(req.items(), existingBaseIds);
        List<PricingHistoryInput.BaseLine> beforeHistory =
                pricingHistoryHook.captureBaseDetail(project.getId(), detail.getId());
        syncRows(project.getId(), detail, existing, planned);
        List<PricingHistoryInput.BaseLine> afterHistory =
                pricingHistoryHook.captureBaseDetail(project.getId(), detail.getId());
        changeValidator.requireBaseReason(beforeHistory, afterHistory, req.reason());
        writeLogs(project.getId(), detail, beforeHistory, afterHistory);
        pricingHistoryHook.recordBaseChanges(project.getId(), beforeHistory, afterHistory,
                OaTexts.trim(req.reason()), null, "base_pricing_save");
        return queryService.rowOf(project.getId());
    }

    private void syncRows(long projectId, PrjPricingEntity detail,
            List<PrjPricingBaseEntity> existing, List<PlannedBaseMount> planned) {
        Map<Long, PrjPricingBaseEntity> byBase = new LinkedHashMap<>();
        for (PrjPricingBaseEntity row : existing) {
            byBase.put(row.getBaseId(), row);
        }
        Set<Long> kept = planned.stream().map(PlannedBaseMount::baseId).collect(Collectors.toSet());
        for (PrjPricingBaseEntity old : existing) {
            if (!kept.contains(old.getBaseId())) {
                pricingBaseMapper.deleteById(old.getId());
            }
        }
        for (int i = 0; i < planned.size(); i++) {
            PlannedBaseMount item = planned.get(i);
            PrjPricingBaseEntity old = byBase.get(item.baseId());
            if (old == null) {
                insertMount(projectId, detail, item, i);
            } else {
                updateMount(old, detail.getCustomerPricingId(), item.apPrice(), i);
            }
        }
    }

    private void insertMount(long projectId, PrjPricingEntity detail, PlannedBaseMount item, int sortNo) {
        PrjPricingBaseEntity row = new PrjPricingBaseEntity();
        row.setProjectId(projectId);
        row.setExecutionDetailId(detail.getId());
        row.setBaseId(item.baseId());
        row.setCustomerPricingId(detail.getCustomerPricingId());
        row.setApPrice(item.apPrice());
        row.setSortNo(sortNo);
        pricingBaseMapper.insert(row);
    }

    private void updateMount(PrjPricingBaseEntity old, Long customerPricingId,
            BigDecimal apPrice, int sortNo) {
        PrjPricingBaseEntity patch = new PrjPricingBaseEntity();
        patch.setId(old.getId());
        pricingBaseMapper.update(patch, Wrappers.<PrjPricingBaseEntity>lambdaUpdate()
                .eq(PrjPricingBaseEntity::getId, old.getId())
                .set(PrjPricingBaseEntity::getCustomerPricingId, customerPricingId)
                .set(PrjPricingBaseEntity::getApPrice, apPrice)
                .set(PrjPricingBaseEntity::getSortNo, sortNo));
    }

    private void writeLogs(long projectId, PrjPricingEntity detail,
            List<PricingHistoryInput.BaseLine> before, List<PricingHistoryInput.BaseLine> after) {
        String stage = detailStage(detail);
        String combo = ProjectMapping.combo(detail.getDataType(), detail.getUnit(), stage);
        Map<Long, PricingHistoryInput.BaseLine> oldByBase = byBaseId(before);
        Map<Long, PricingHistoryInput.BaseLine> newByBase = byBaseId(after);
        for (PricingHistoryInput.BaseLine line : after) {
            PricingHistoryInput.BaseLine old = oldByBase.get(line.baseId());
            if (old == null) {
                logs.change(projectId, ProjectLogActionEnum.BASE_MOUNT, line.baseName(), null, combo,
                        String.format(ProjectConstants.FMT_PRICING_ENTRY, line.baseName(), combo,
                                ProjectMapping.apText(line.apPrice())));
            } else if (!sameDecimal(old.apPrice(), line.apPrice())) {
                logs.change(projectId, ProjectLogActionEnum.BASE_PRICE_CHANGE, line.baseName(),
                        ProjectMapping.apText(old.apPrice()),
                        combo + " @" + ProjectMapping.apText(line.apPrice()), null);
            }
        }
        for (PricingHistoryInput.BaseLine old : before) {
            if (!newByBase.containsKey(old.baseId())) {
                logs.change(projectId, ProjectLogActionEnum.BASE_UNMOUNT, old.baseName(), combo, null,
                        PricingHistoryConstants.REASON_BASE_UNMOUNT + "：" + old.baseName() + " · " + combo);
            }
        }
    }

    private String detailStage(PrjPricingEntity detail) {
        if (detail.getParentLineId() != null) {
            PrjPricingLineEntity line = lineMapper.selectById(detail.getParentLineId());
            if (line != null && OaTexts.hasText(line.getStage())) {
                return line.getStage();
            }
        }
        return OaTexts.text(detail.getStage());
    }

    private static Map<Long, PricingHistoryInput.BaseLine> byBaseId(
            List<PricingHistoryInput.BaseLine> lines) {
        Map<Long, PricingHistoryInput.BaseLine> out = new LinkedHashMap<>();
        for (PricingHistoryInput.BaseLine line : lines) {
            out.put(line.baseId(), line);
        }
        return out;
    }

    private static boolean sameDecimal(BigDecimal left, BigDecimal right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.compareTo(right) == 0;
    }
}
