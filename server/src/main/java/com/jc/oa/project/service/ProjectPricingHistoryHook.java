package com.jc.oa.project.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.pricinghistory.service.PricingHistoryWriter;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.entity.PrjCustomerPricingEntity;
import com.jc.oa.project.entity.PrjPricingBaseEntity;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjPricingLineEntity;
import com.jc.oa.project.mapper.PrjBaseRefMapper;
import com.jc.oa.project.mapper.PrjCustomerPricingMapper;
import com.jc.oa.project.mapper.PrjPricingBaseMapper;
import com.jc.oa.project.mapper.PrjPricingLineMapper;
import com.jc.oa.project.mapper.PrjPricingMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 项目域历史计价台账钩子 (ticket 06): 捕获项目客户计价行/执行计价明细与供应商参考价的前后快照,
 * 调用历史计价域写入口自动沉淀 (重复保存无变化不产生新行; 调价另记前后值与原因).
 */
@Component
@RequiredArgsConstructor
public class ProjectPricingHistoryHook {

    private final PrjCustomerPricingMapper customerPricingMapper;
    private final PrjPricingLineMapper lineMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjPricingBaseMapper pricingBaseMapper;
    private final PrjBaseRefMapper baseRefMapper;
    private final PricingHistoryWriter historyWriter;

    /** 项目计价快照 (客户计价行 + 执行计价明细) */
    public record Snapshot(List<PricingHistoryInput.CustomerLine> customerLines,
            List<PricingHistoryInput.ExecDetail> execDetails) {

        public static Snapshot empty() {
            return new Snapshot(List.of(), List.of());
        }
    }

    public Snapshot captureProject(long projectId) {
        List<PrjCustomerPricingEntity> cps = customerPricingMapper.selectList(
                Wrappers.<PrjCustomerPricingEntity>lambdaQuery()
                        .eq(PrjCustomerPricingEntity::getProjectId, projectId)
                        .orderByAsc(PrjCustomerPricingEntity::getSortNo)
                        .orderByAsc(PrjCustomerPricingEntity::getId));
        Map<Long, String> stages = lineStages(projectId);
        List<PrjPricingEntity> details = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId)
                .orderByAsc(PrjPricingEntity::getSortNo).orderByAsc(PrjPricingEntity::getId));
        Map<Long, Boolean> disabledByCp = new LinkedHashMap<>();
        for (PrjCustomerPricingEntity cp : cps) {
            disabledByCp.put(cp.getId(), Boolean.TRUE.equals(cp.getDisabled()));
        }
        return new Snapshot(customerLines(cps), execDetails(details, stages, disabledByCp));
    }

    public void recordProjectChanges(long projectId, Snapshot before, Snapshot after, String reason) {
        Snapshot b = before == null ? Snapshot.empty() : before;
        Snapshot a = after == null ? Snapshot.empty() : after;
        historyWriter.recordProject(new PricingHistoryInput.Project(projectId, b.customerLines(),
                a.customerLines(), b.execDetails(), a.execDetails(), OaTexts.trim(reason)));
    }

    public List<PricingHistoryInput.SupplierLine> captureSupplier(long projectId, long supplierId) {
        Map<Long, String> stages = lineStages(projectId);
        Map<Long, PrjPricingEntity> details = new LinkedHashMap<>();
        for (PrjPricingEntity detail : pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .isNull(PrjPricingEntity::getSupplierId))) {
            details.put(detail.getId(), detail);
        }
        List<PrjPricingEntity> rows = pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .eq(PrjPricingEntity::getSupplierId, supplierId)
                .orderByAsc(PrjPricingEntity::getId));
        List<PricingHistoryInput.SupplierLine> out = new ArrayList<>();
        for (PrjPricingEntity row : rows) {
            PrjPricingEntity detail = row.getCombinationRowId() == null ? null
                    : details.get(row.getCombinationRowId());
            out.add(supplierLine(row, detail, stages));
        }
        return out;
    }

    public void recordSupplierChanges(long projectId, long supplierId,
            List<PricingHistoryInput.SupplierLine> before, List<PricingHistoryInput.SupplierLine> after,
            String reason, LocalDate effectiveFrom, String event) {
        historyWriter.recordSupplier(new PricingHistoryInput.Supplier(projectId, supplierId,
                before == null ? List.of() : before, after == null ? List.of() : after, reason,
                effectiveFrom, event));
    }

    public List<PricingHistoryInput.BaseLine> captureBaseDetail(long projectId, long detailId) {
        PrjPricingEntity detail = pricingMapper.selectById(detailId);
        if (detail == null) {
            return List.of();
        }
        Map<Long, String> stages = lineStages(projectId);
        String stage = stages.getOrDefault(detail.getParentLineId(), OaTexts.text(detail.getStage()));
        Map<Long, String> baseNames = new LinkedHashMap<>();
        for (PrjBaseRefMapper.BaseRef ref : baseRefMapper.allBases()) {
            baseNames.put(ref.id(), OaTexts.text(ref.name()));
        }
        List<PrjPricingBaseEntity> rows = pricingBaseMapper.selectList(
                Wrappers.<PrjPricingBaseEntity>lambdaQuery()
                        .eq(PrjPricingBaseEntity::getProjectId, projectId)
                        .eq(PrjPricingBaseEntity::getExecutionDetailId, detailId)
                        .orderByAsc(PrjPricingBaseEntity::getSortNo)
                        .orderByAsc(PrjPricingBaseEntity::getId));
        List<PricingHistoryInput.BaseLine> out = new ArrayList<>();
        for (PrjPricingBaseEntity row : rows) {
            out.add(new PricingHistoryInput.BaseLine(row.getBaseId(),
                    baseNames.getOrDefault(row.getBaseId(), ""), detail.getId(),
                    detail.getCustomerPricingId(), stage, detail.getDataType(), detail.getUnit(),
                    detail.getQueue(), detail.getRemark(), row.getApPrice()));
        }
        return out;
    }

    public void recordBaseChanges(long projectId, List<PricingHistoryInput.BaseLine> before,
            List<PricingHistoryInput.BaseLine> after, String reason, LocalDate effectiveFrom, String event) {
        historyWriter.recordBase(new PricingHistoryInput.Base(projectId,
                before == null ? List.of() : before, after == null ? List.of() : after, reason,
                effectiveFrom, event));
    }

    private Map<Long, String> lineStages(long projectId) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (PrjPricingLineEntity line : lineMapper.selectList(Wrappers.<PrjPricingLineEntity>lambdaQuery()
                .eq(PrjPricingLineEntity::getProjectId, projectId))) {
            if (line.getId() != null) {
                out.put(line.getId(), OaTexts.text(line.getStage()));
            }
        }
        return out;
    }

    private static List<PricingHistoryInput.CustomerLine> customerLines(
            List<PrjCustomerPricingEntity> rows) {
        List<PricingHistoryInput.CustomerLine> out = new ArrayList<>();
        for (PrjCustomerPricingEntity row : rows) {
            out.add(new PricingHistoryInput.CustomerLine(row.getId(), row.getCustomerStageId(),
                    row.getDataType(), row.getUnit(), row.getQueue(), row.getRemark(), row.getArPrice(),
                    row.getEstQty(), row.getSupplierHeadcount(), Boolean.TRUE.equals(row.getDisabled())));
        }
        return out;
    }

    private static List<PricingHistoryInput.ExecDetail> execDetails(List<PrjPricingEntity> rows,
            Map<Long, String> stages, Map<Long, Boolean> disabledByCp) {
        List<PricingHistoryInput.ExecDetail> out = new ArrayList<>();
        for (PrjPricingEntity row : rows) {
            String stage = stages.getOrDefault(row.getParentLineId(), OaTexts.text(row.getStage()));
            boolean disabled = Boolean.TRUE.equals(row.getDisabled());
            boolean parentDisabled = Boolean.TRUE.equals(disabledByCp.get(row.getCustomerPricingId()));
            out.add(new PricingHistoryInput.ExecDetail(row.getId(), row.getCustomerPricingId(), stage,
                    row.getDataType(), row.getUnit(), row.getQueue(), row.getRemark(), row.getApPrice(),
                    row.getDoneQty(), row.getDoneManual(), row.getBaseDone(),
                    disabled, !parentDisabled && !disabled));
        }
        return out;
    }

    private static PricingHistoryInput.SupplierLine supplierLine(PrjPricingEntity row,
            PrjPricingEntity detail, Map<Long, String> stages) {
        String stage = detail == null ? OaTexts.text(row.getStage())
                : stages.getOrDefault(detail.getParentLineId(), OaTexts.text(detail.getStage()));
        String dataType = OaTexts.firstNonBlank(detail == null ? "" : detail.getDataType(), row.getDataType());
        String unit = OaTexts.firstNonBlank(detail == null ? "" : detail.getUnit(), row.getUnit());
        String queue = OaTexts.firstNonBlank(detail == null ? "" : detail.getQueue(), row.getQueue());
        String remark = OaTexts.firstNonBlank(detail == null ? "" : detail.getRemark(), row.getRemark());
        Long customerPricingId = row.getCustomerPricingId() != null ? row.getCustomerPricingId()
                : (detail == null ? null : detail.getCustomerPricingId());
        return new PricingHistoryInput.SupplierLine(row.getCombinationRowId(), customerPricingId,
                stage, dataType, unit, queue, remark, row.getApPrice(), ranges(row.getRanges()));
    }

    private static List<PricingHistoryInput.SupplierRange> ranges(String json) {
        List<PricingHistoryInput.SupplierRange> out = new ArrayList<>();
        for (Map<String, Object> map : OaJsonb.readList(json)) {
            out.add(new PricingHistoryInput.SupplierRange(
                    OaTexts.text(map.get(ProjectConstants.AP)),
                    OaTexts.text(map.get(ProjectConstants.AR)),
                    OaTexts.text(map.get(ProjectConstants.FROM)),
                    OaTexts.text(map.get(ProjectConstants.TO)),
                    OaTexts.text(map.get(ProjectConstants.NOTE))));
        }
        return out;
    }
}
