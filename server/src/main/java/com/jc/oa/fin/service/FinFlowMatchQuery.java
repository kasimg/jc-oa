package com.jc.oa.fin.service;

import com.jc.oa.fin.dto.FinMatchedTotalsView;
import com.jc.oa.fin.mapper.FinRefMapper;
import java.math.BigDecimal;
import java.util.Collection;
import org.springframework.util.CollectionUtils;
import java.util.stream.Collectors;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * fin 按单核销合计只读窄窗口 (看板后台化同批, 2026-11-07): 消费域 settle 结算单行挂
 * {@code flowMatched} (该单被流水核销的合计) —— 归属域 fin 单源 (核销关系与流水表都在 fin,
 * 有业务口径: 「这单实际出了多少钱」= E4 核销语义), 窄窗口只放按单合计一读,
 * 不开放流水行集 (bankFlows 已收五档名单)。
 *
 * <p>判据与 web docMatchedAmt 同源: 已核销 (live 关系在场) + writeOffTo 指向该单,
 * 方向不限、已剔除行不进 (剔除与核销互斥)。一笔流水最多一条 live 关系 (uk 兜底)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class FinFlowMatchQuery {

    private final FinRefMapper refMapper;

    /** 单号 → 该单被核销合计 (入参单号之外的条目不回; 出参 = dto 具名 record, A-1 禁 service 层 Map 出参) */
    public FinMatchedTotalsView matchedTotalsByDoc(Collection<String> docCodes) {
        if (CollectionUtils.isEmpty(docCodes)) {
            return new FinMatchedTotalsView(Map.of());
        }
        // docTotals 已按 doc_code group by (键唯一), toMap 无合并分支
        return new FinMatchedTotalsView(refMapper.docTotals().stream()
                .filter(row -> row.doc() != null && docCodes.contains(row.doc()))
                .collect(Collectors.toMap(FinRefMapper.DocTotal::doc,
                        row -> row.total() == null ? BigDecimal.ZERO : row.total(), (a, b) -> a)));
    }
}
