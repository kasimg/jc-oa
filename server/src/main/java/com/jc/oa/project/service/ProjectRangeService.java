package com.jc.oa.project.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryInput;
import com.jc.oa.project.ProjectConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.dto.ProjectRangeDelRequest;
import com.jc.oa.project.dto.ProjectRangeSaveRequest;
import com.jc.oa.project.dto.ProjectRowView;
import com.jc.oa.project.entity.PrjPricingEntity;
import com.jc.oa.project.entity.PrjProjectEntity;
import com.jc.oa.project.mapper.PrjPricingMapper;
import com.jc.oa.project.mapper.PrjSupplierRefMapper;
import com.jc.oa.project.mapper.PrjProjectMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.project.service.support.ProjectPricingSupport;
import com.jc.oa.project.mapping.ProjectMapping;
import com.jc.oa.project.factory.ProjectFactory;
import com.jc.oa.project.enums.ProjectLogActionEnum;
import com.jc.oa.common.base.OaTexts;

/**
 * 项目写服务 · 价格区间面 (契约 §2 range-save / range-del)。
 * 区间时间线口径 (AGENTS.md pricing-ranges 定稿): 价格只存在于区间行, 闭区间日粒度
 * 不重叠、首尾相接合法; 条目 ap 是派生展示值, 删空区间 ap=null (价未定)。
 */
@Service
@RequiredArgsConstructor
public class ProjectRangeService {

    private final PrjProjectMapper projectMapper;
    private final PrjPricingMapper pricingMapper;
    private final PrjSupplierRefMapper supplierRefMapper;
    private final ProjectLogWriter logs;
    private final ProjectQueryService queryService;
    private final ProjectFactory factory;
    private final ProjectPricingHistoryHook pricingHistoryHook;
    private final ProjectPricingChangeValidator changeValidator;
    private final ProjectTouchScopeValidator touchScope;

    /** 新增/编辑区间: from≤to 且与其他区间不重叠 (首尾相接合法, PRJ-0004); pricingLogs「新增/编辑价格区间」 */
    @Transactional
    public ProjectRowView rangeSave(ProjectRangeSaveRequest req) {
        PrjProjectEntity project = touchScope.require(req.id());
        Long supId = ProjectPricingSupport.parseSup(req.sup());
        PrjPricingEntity item = findItem(project.getId(), supId, req.combo().type(), req.combo().unit(), req.combo().stage(), req.combo().comboId());
        String reason = OaTexts.trim(req.reason());
        changeValidator.requireExistingPriceReason(changeValidator.hasReferencePrice(item), reason);
        List<PricingHistoryInput.SupplierLine> historyBefore = pricingHistoryHook.captureSupplier(project.getId(), supId);
        List<Map<String, Object>> ranges = editableRanges(item);
        LocalDate from = ProjectMapping.parseDate(req.range().from());
        LocalDate to = ProjectMapping.parseDate(req.range().to());
        if (from == null || to == null || from.isAfter(to)) {
            throw ProjectErrorCode.RANGE_DATE_BAD.of();
        }
        int idx = appendOrLocate(ranges, rangeMap(req.range()), req.idx());
        assertNoOverlap(ranges, idx, from, to);
        saveRanges(item, ranges);
        String combo = ProjectMapping.combo(item.getDataType(), item.getUnit(), item.getStage());
        String toText = String.format(ProjectConstants.FMT_RANGE_TO, combo, req.range().from(),
                req.range().to(), ProjectMapping.apText(ProjectMapping.num(req.range().ap())));
        logs.change(project.getId(), req.idx() == null ? ProjectLogActionEnum.PRICE_RANGE_ADD : ProjectLogActionEnum.PRICE_RANGE_EDIT,
                ProjectPricingSupport.supName(supplierRefMapper, supId), null, toText, null);
        recordRangeHistory(project.getId(), supId, historyBefore,
                OaTexts.hasText(reason) ? reason
                        : (req.idx() == null ? PricingHistoryConstants.REASON_RANGE_ADD
                                : PricingHistoryConstants.REASON_RANGE_EDIT), from);
        return queryService.rowOf(project.getId());
    }

    /** 删除区间: 删空 ap=null (价未定, wrapper .set 置空); pricingLogs「删除价格区间」 */
    @Transactional
    public ProjectRowView rangeDel(ProjectRangeDelRequest req) {
        PrjProjectEntity project = touchScope.require(req.id());
        Long supId = ProjectPricingSupport.parseSup(req.sup());
        PrjPricingEntity item = findItem(project.getId(), supId, req.combo().type(), req.combo().unit(), req.combo().stage(), req.combo().comboId());
        List<PricingHistoryInput.SupplierLine> historyBefore = pricingHistoryHook.captureSupplier(project.getId(), supId);
        List<Map<String, Object>> ranges = editableRanges(item);
        // legacy 单一价伪区间 (ranges=[] 且 ap 非 null, 前端展示 1970~2099) 占 idx=0 一位
        boolean legacy = ranges.isEmpty() && item.getApPrice() != null;
        int size = legacy ? 1 : ranges.size();
        if (req.idx() == null || req.idx() < 0 || req.idx() >= size) {
            throw ProjectErrorCode.PRICE_INDEX_BAD.of();
        }
        changeValidator.requireExistingPriceReason(changeValidator.hasReferencePrice(item), req.reason());
        if (legacy) {
            clearAp(item);
            logDel(project, item, supId, ProjectConstants.RANGE_LEGACY_FROM, ProjectConstants.RANGE_LEGACY_TO);
            recordRangeHistory(project.getId(), supId, historyBefore,
                    OaTexts.trim(req.reason()), OaTime.today());
            return queryService.rowOf(project.getId());
        }
        Map<String, Object> removed = ranges.remove(req.idx().intValue());
        saveRanges(item, ranges);
        if (ranges.isEmpty()) {
            clearAp(item);
        }
        logDel(project, item, supId, removed.get(ProjectConstants.FROM), removed.get(ProjectConstants.TO));
        recordRangeHistory(project.getId(), supId, historyBefore,
                OaTexts.trim(req.reason()), OaTime.today());
        return queryService.rowOf(project.getId());
    }

    private void recordRangeHistory(long projectId, Long supId,
            List<PricingHistoryInput.SupplierLine> before, String reason, LocalDate effectiveFrom) {
        pricingHistoryHook.recordSupplierChanges(projectId, supId, before,
                pricingHistoryHook.captureSupplier(projectId, supId), reason, effectiveFrom, "range");
    }

    /** wrapper .set 置空 (updateById 会把 null 列跳过, 必须显式 set) */
    private void clearAp(PrjPricingEntity item) {
        pricingMapper.update(null, new LambdaUpdateWrapper<PrjPricingEntity>()
                .eq(PrjPricingEntity::getId, item.getId())
                .set(PrjPricingEntity::getApPrice, null));
    }

    private void logDel(PrjProjectEntity project, PrjPricingEntity item, Long supId, Object from, Object to) {
        String combo = ProjectMapping.combo(item.getDataType(), item.getUnit(), item.getStage());
        logs.change(project.getId(), ProjectLogActionEnum.PRICE_RANGE_DEL, ProjectPricingSupport.supName(supplierRefMapper, supId),
                null, String.format(ProjectConstants.FMT_RANGE_REMOVED, combo, from, to), null);
    }

    // ---------------------------------------------------------------- 内部

    /** 按组合 (type|unit|stage) 定位该供应商的计价条目; 找不到属前端异常, 走 COMMON-0001 */
    private PrjPricingEntity findItem(long projectId, Long supId, String type, String unit,
            String stage, String rawComboId) {
        String key = ProjectPricingSupport.comboKey(type, unit, stage);
        String comboId = OaTexts.trim(rawComboId);
        for (PrjPricingEntity row : pricingMapper.selectList(Wrappers.<PrjPricingEntity>lambdaQuery()
                .eq(PrjPricingEntity::getProjectId, projectId)
                .eq(PrjPricingEntity::getSupplierId, supId)
                .orderByAsc(PrjPricingEntity::getId))) {
            if (!comboId.isEmpty() && comboId.equals(String.valueOf(row.getCombinationRowId()))) {
                return row;
            }
            if (comboId.isEmpty() && ProjectPricingSupport.rowKey(row).equals(key)) {
                return row;
            }
        }
        throw ProjectErrorCode.PRICING_NOT_FOUND.of();
    }

    /** 条目 ranges → 可编辑副本 (JSONB 解析, Map 泛型归一) */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> editableRanges(PrjPricingEntity item) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object o : ProjectMapping.parseList(item.getRanges())) {
            if (o instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    /** 请求区间 → 存储行 (数值归一 BigDecimal, JSONB 序列化后读侧出 JSON number) */
    private static Map<String, Object> rangeMap(ProjectRangeSaveRequest.Range range) {
        Map<String, Object> rg = new LinkedHashMap<>();
        rg.put(ProjectConstants.AP, ProjectMapping.num(range.ap()));
        rg.put(ProjectConstants.AR, ProjectMapping.num(range.ar()));
        rg.put(ProjectConstants.FROM, OaTexts.trim(range.from()));
        rg.put(ProjectConstants.TO, OaTexts.trim(range.to()));
        rg.put(ProjectConstants.NOTE, range.note() == null ? EMPTY : range.note());
        return rg;
    }

    /** idx 空 = 追加; 有值 = 定位替换, 返回被写位置下标 */
    private static int appendOrLocate(List<Map<String, Object>> ranges, Map<String, Object> next, Integer idx) {
        if (idx == null) {
            ranges.add(next);
            return ranges.size() - 1;
        }
        if (idx < 0 || idx >= ranges.size()) {
            throw ProjectErrorCode.PRICE_INDEX_BAD.of();
        }
        ranges.set(idx, next);
        return idx;
    }

    /** 闭区间两两不重叠 (严格 < 判交, 首尾相接合法); 跳过被编辑位自身 */
    private static void assertNoOverlap(List<Map<String, Object>> ranges, int self, LocalDate from, LocalDate to) {
        for (int i = 0; i < ranges.size(); i++) {
            if (i == self) {
                continue;
            }
            LocalDate of = ProjectMapping.parseDate((String) ranges.get(i).get(ProjectConstants.FROM));
            LocalDate ot = ProjectMapping.parseDate((String) ranges.get(i).get(ProjectConstants.TO));
            if (of != null && ot != null && from.isBefore(ot) && of.isBefore(to)) {
                throw ProjectErrorCode.RANGE_OVERLAP.of(of, ot);
            }
        }
    }

    /** 区间回写 (值恒非 null, updateById 即可; wrapper .set 不走 typeHandler) */
    private void saveRanges(PrjPricingEntity item, List<Map<String, Object>> ranges) {
        pricingMapper.updateById(factory.rangesPatch(item.getId(), ProjectMapping.toJson(ranges)));
    }
}
