package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.trim;
import static com.jc.oa.settle.SettleConstants.SEP_BAR;

import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleLineRequest;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算申请计价数据完整性闸 (STL-0020 / STL-0025 / STL-0074): 项目未配置自身计价行 (prj_pricing 无
 * supplier_id IS NULL 的行) → /settle/create 拒 (STL-0020); 明细组合不落在该供应商在该项目的
 * 计价条目里 → 拒 (STL-0025, 一闸两用 —— 组合集为空即供应商未绑定项目, 同闸拒)。
 * 停用项 (父客户计价行停用或执行明细自身停用) 不进入新结算候选: 新建/草稿/提交均拒并点名行
 * (STL-0025 同码带行文案, 与 ticket 02 停用口径兼容; 草稿直提/重提由 SettleEntryValidator 报
 * STL-0074)。不做 admin 基线豁免; 只拦 create/提交入口, 不拦审批与历史事实。
 * 判据通道照 BizApproveGate 跨域先例 (SettleProjectRefMapper 跨域只读投影, 禁写)。
 */
@Component
@RequiredArgsConstructor
public class SettlePricingGate {

    private final SettleProjectRefMapper projectMapper;

    /** 项目无自身计价行 = 未配置计价, 即拒 (文案指路「项目详情 → 编辑 → 计价配置」补录) */
    public void requireConfigured(Long projectId) {
        if (!projectMapper.selfPricingExists(projectId)) {
            throw SettleErrorCode.PRICING_NOT_CONFIGURED.of();
        }
    }

    /** STL-0025 明细组合闸: 逐行 (type,unit,stage) trim 后必须命中该供应商在该项目的可用计价条目
     *  (project 域 assertCombosInSelf 三键同源, 环节空串也是合法键值); 停用项点名需核对的行 */
    public void requireLineCombos(Long projectId, Long supplierId, List<SettleLineRequest> lines) {
        Map<String, Boolean> byId = new LinkedHashMap<>();
        Map<String, Boolean> byKey = new LinkedHashMap<>();
        for (SettleProjectRefMapper.SupComboRef c : projectMapper.supplierCombos(projectId, supplierId)) {
            if (c.combinationRowId() != null) {
                byId.put(String.valueOf(c.combinationRowId()), c.available());
            }
            byKey.merge(legacyKey(c.dataType(), c.unit(), c.stage()), c.available(), Boolean::logicalOr);
        }
        List<SettleLineRequest> safe = SettleMapping.safe(lines);
        for (int i = 0; i < safe.size(); i++) {
            requireLine(safe.get(i), i, byId, byKey);
        }
    }

    private static void requireLine(SettleLineRequest line, int idx, Map<String, Boolean> byId,
            Map<String, Boolean> byKey) {
        String comboId = trim(line.comboId());
        Boolean available = comboId.isEmpty()
                ? byKey.get(legacyKey(line.type(), line.unit(), line.stage())) : byId.get(comboId);
        if (Boolean.TRUE.equals(available)) {
            return;
        }
        if (Boolean.FALSE.equals(available)) {
            throw SettleErrorCode.LINE_COMBO_DISABLED.of(idx + 1, labelOf(line));
        }
        throw SettleErrorCode.LINE_COMBO_NOT_IN_PRICING.of(comboId.isEmpty() ? trim(line.type()) : comboId);
    }

    private static String legacyKey(String type, String unit, String stage) {
        return String.join(SEP_BAR, trim(type), trim(unit), trim(stage));
    }

    private static String labelOf(SettleLineRequest line) {
        return trim(line.type()) + " · " + trim(line.unit());
    }
}
