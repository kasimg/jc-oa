package com.jc.oa.settle.service.support;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.GroupRow;
import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.StageAcc;
import com.jc.oa.settle.service.support.SettleCustomerSummarySupport.StageRow;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 结算汇总按可核实来源客户计价行归属工具:
 * 双侧模型严格按 customerPricingId / combinationRowId 归属, 不可核实历史记录落「未归类」;
 * 旧模型 (无 prj_customer_pricing) 仅在环节归属唯一时映射, 多预设重叠时不推断。
 */
public final class SettleCustomerSummarySourceSupport {

    private SettleCustomerSummarySourceSupport() {
    }

    /** 组内行键: 来源客户计价行 id (空串 = 未归类/历史快照) + 执行环节 */
    public record StageKey(String sourceId, String stage) {
    }

    /** 来源索引 (含软删记录, 保证改预设/删报价后历史归属不变; 内部 Map 私有封装防越层裸露) */
    public static final class SourceIndex {
        private final Map<Long, SettleProjectRefMapper.CustPricingSourceRef> cpById;
        private final Map<Long, Long> detailToCp;
        private final Map<Long, Integer> cpRank;
        private final Map<Long, String> bizLabelByCp;
        private final Map<Long, String> pmLabelByCp;

        private SourceIndex(
                Map<Long, SettleProjectRefMapper.CustPricingSourceRef> cpById,
                Map<Long, Long> detailToCp,
                Map<Long, Integer> cpRank,
                Map<Long, String> bizLabelByCp,
                Map<Long, String> pmLabelByCp) {
            this.cpById = cpById;
            this.detailToCp = detailToCp;
            this.cpRank = cpRank;
            this.bizLabelByCp = bizLabelByCp;
            this.pmLabelByCp = pmLabelByCp;
        }

        public static SourceIndex build(
                List<SettleProjectRefMapper.CustPricingSourceRef> cpSources,
                List<SettleProjectRefMapper.ExecDetailSourceRef> detailSources) {
            Map<Long, SettleProjectRefMapper.CustPricingSourceRef> cpById = new LinkedHashMap<>();
            Map<Long, Integer> cpRank = new LinkedHashMap<>();
            Map<Long, Integer> activeOrdByCs = new LinkedHashMap<>();
            Map<Long, Integer> histOrdByCs = new LinkedHashMap<>();
            Map<Long, String> bizLabels = new LinkedHashMap<>();
            Map<Long, String> pmLabels = new LinkedHashMap<>();
            int rank = 0;
            for (SettleProjectRefMapper.CustPricingSourceRef cp : cpSources) {
                cpById.put(cp.id(), cp);
                cpRank.put(cp.id(), rank++);
                Long csKey = cp.customerStageId() == null ? -1L : cp.customerStageId();
                if (cp.deleted()) {
                    int hOrd = histOrdByCs.merge(csKey, 1, Integer::sum);
                    bizLabels.put(cp.id(), formatBizSourceLabel("历史#" + hOrd, cp) + "（已移除）");
                    pmLabels.put(cp.id(), "历史来源 #" + hOrd);
                } else {
                    int ord = activeOrdByCs.merge(csKey, 1, Integer::sum);
                    bizLabels.put(cp.id(), formatBizSourceLabel("#" + ord, cp));
                    pmLabels.put(cp.id(), "来源 #" + ord);
                }
            }
            Map<Long, Long> detailToCp = new LinkedHashMap<>();
            for (SettleProjectRefMapper.ExecDetailSourceRef d : detailSources) {
                if (d.cid() != null && d.customerPricingId() != null) {
                    detailToCp.put(d.cid(), d.customerPricingId());
                }
            }
            return new SourceIndex(cpById, detailToCp, cpRank, bizLabels, pmLabels);
        }

        private static String formatBizSourceLabel(String prefix,
                SettleProjectRefMapper.CustPricingSourceRef cp) {
            List<String> dims = new ArrayList<>();
            if (OaTexts.hasText(cp.dataType())) {
                dims.add(OaTexts.trim(cp.dataType()));
            }
            if (OaTexts.hasText(cp.unit())) {
                dims.add(OaTexts.trim(cp.unit()));
            }
            if (OaTexts.hasText(cp.queue())) {
                dims.add(OaTexts.trim(cp.queue()));
            }
            return dims.isEmpty() ? prefix : prefix + " · " + String.join(" / ", dims);
        }

        public Long resolveCpId(Long directCpId, Long combinationRowId) {
            if (directCpId != null && cpById.containsKey(directCpId)) {
                return directCpId;
            }
            if (combinationRowId != null) {
                Long fromDetail = detailToCp.get(combinationRowId);
                if (fromDetail != null && cpById.containsKey(fromDetail)) {
                    return fromDetail;
                }
            }
            return null;
        }

        String customerStageIdOf(Long cpId) {
            SettleProjectRefMapper.CustPricingSourceRef cp = cpById.get(cpId);
            return cp == null || cp.customerStageId() == null ? EMPTY : String.valueOf(cp.customerStageId());
        }

        int rankOf(Long cpId) {
            return cpId == null ? Integer.MAX_VALUE : cpRank.getOrDefault(cpId, Integer.MAX_VALUE - 1);
        }

        String bizLabelOf(Long cpId) {
            return cpId == null ? EMPTY : bizLabelByCp.getOrDefault(cpId, EMPTY);
        }

        String pmLabelOf(Long cpId) {
            return cpId == null ? EMPTY : pmLabelByCp.getOrDefault(cpId, EMPTY);
        }
    }

    /** 旧模型 (无 prj_customer_pricing): 仅在环节归属唯一时映射, 多预设重叠时不推断 */
    public static void fillUniqueStageToCs(List<String> csIds,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, Map<String, String> out) {
        Set<String> ambiguous = new HashSet<>();
        for (String id : SettleMapping.safe(csIds)) {
            Long cid = OaTexts.longOr(id, null);
            SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
            if (row == null) {
                continue;
            }
            for (String stage : SettleCustomerMapping.stages(row)) {
                if (ambiguous.contains(stage)) {
                    continue;
                }
                String prev = out.get(stage);
                if (prev != null && !prev.equals(id)) {
                    out.remove(stage);
                    ambiguous.add(stage);
                } else {
                    out.put(stage, id);
                }
            }
        }
    }

    public static StageAcc stageAcc(Map<String, Map<StageKey, StageAcc>> grouped,
            String csId, String sourceId, String stage) {
        return grouped.computeIfAbsent(csId, k -> new LinkedHashMap<>())
                .computeIfAbsent(new StageKey(sourceId, stage), k -> new StageAcc());
    }

    private static StageAcc resolveBucket(Long directCpId, Long combinationRowId,
            String fallbackCsId, String stage, SourceIndex index,
            Map<String, Map<StageKey, StageAcc>> grouped) {
        Long cpId = index.resolveCpId(directCpId, combinationRowId);
        if (cpId != null) {
            return stageAcc(grouped, index.customerStageIdOf(cpId), String.valueOf(cpId), stage);
        }
        return stageAcc(grouped, fallbackCsId, EMPTY, stage);
    }

    public static StageAcc resolveSupplierBucket(SettleApplyLineEntity line, String stage,
            SourceIndex index, Map<String, Map<StageKey, StageAcc>> grouped) {
        return resolveBucket(line.getCustomerPricingId(), line.getCombinationRowId(),
                EMPTY, stage, index, grouped);
    }

    public static void addLineLessBySource(boolean settled, BigDecimal eff,
            Map<String, Map<StageKey, StageAcc>> grouped) {
        StageAcc sa = stageAcc(grouped, EMPTY, EMPTY, EMPTY);
        if (settled) {
            sa.supplierAmount = sa.supplierAmount.add(eff);
        } else {
            sa.pendingAmount = sa.pendingAmount.add(eff);
        }
    }

    public static StageAcc resolveCustomerBucket(SettleCustomerLineEntity line, SourceIndex index,
            Map<String, Map<StageKey, StageAcc>> grouped) {
        return resolveBucket(line.getCustomerPricingId(), line.getCombinationRowId(),
                OaTexts.trim(line.getCustomerStageId()), OaTexts.text(line.getStage()), index, grouped);
    }

    public static List<GroupRow> classifyBySource(List<String> csIds,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, SourceIndex index,
            Map<String, Map<StageKey, StageAcc>> grouped) {
        List<GroupRow> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String csId : csIds) {
            appendSourceGroup(csId, dict, index, grouped, seen, out);
        }
        for (String csId : grouped.keySet()) {
            if (!csId.isEmpty() && !seen.contains(csId)) {
                appendSourceGroup(csId, dict, index, grouped, seen, out);
            }
        }
        Map<StageKey, StageAcc> looseMap = grouped.get(EMPTY);
        if (looseMap != null && !looseMap.isEmpty()) {
            out.add(new GroupRow(EMPTY, SettleConstants.UNCLASSIFIED, toSourceRows(looseMap, index)));
        }
        return out;
    }

    private static void appendSourceGroup(String csId,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, SourceIndex index,
            Map<String, Map<StageKey, StageAcc>> grouped, Set<String> seen, List<GroupRow> out) {
        Map<StageKey, StageAcc> map = grouped.get(csId);
        if (map == null || map.isEmpty() || !seen.add(csId)) {
            return;
        }
        Long cid = OaTexts.longOr(csId, null);
        SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
        String name = row == null ? csId : OaTexts.text(row.name());
        out.add(new GroupRow(csId, name, toSourceRows(map, index)));
    }

    private static List<StageRow> toSourceRows(Map<StageKey, StageAcc> map, SourceIndex index) {
        List<Map.Entry<StageKey, StageAcc>> entries = new ArrayList<>(map.entrySet());
        entries.sort((a, b) -> Integer.compare(sourceRank(a.getKey().sourceId(), index),
                sourceRank(b.getKey().sourceId(), index)));
        List<StageRow> out = new ArrayList<>();
        for (Map.Entry<StageKey, StageAcc> e : entries) {
            String sourceId = e.getKey().sourceId();
            Long cpId = OaTexts.longOr(sourceId, null);
            out.add(new StageRow(e.getKey().stage(), e.getValue(), sourceId,
                    index.bizLabelOf(cpId), index.pmLabelOf(cpId)));
        }
        return out;
    }

    private static int sourceRank(String sourceId, SourceIndex index) {
        return index.rankOf(OaTexts.longOr(sourceId, null));
    }
}
