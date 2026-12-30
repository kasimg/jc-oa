package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.dto.SettleCustomerPricingOptionView;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户结算模板单源 (V346): 优先项目客户计价行 (prj_customer_pricing); 存量无客户计价行项目回退
 * 旧客户侧组合行按 5 元组归并。模板行 = 客户对账主行, 带归属首条执行计价明细 (兼容快照列)。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SettleCustomerTemplateQuery {

    private final SettleProjectRefMapper projectMapper;

    /** 客户计价行模板 (disabled 供候选过滤与历史更正补录判断) */
    public record Row(Long customerPricingId, Long customerStageId, String customerStageName,
            String stage, String dataType, String unit, String queue, String remark,
            BigDecimal arPrice, String pricingKey, Long firstDetailId, boolean disabled) {
    }

    /** 新录入/模板候选: 仅启用项 */
    public List<Row> rows(SettleProjectRefMapper.CustomerProjRef project) {
        return rows(project, false);
    }

    /** 全部项目计价行 (含停用, 供历史更正补录与选项展示) */
    public List<Row> allRows(SettleProjectRefMapper.CustomerProjRef project) {
        return rows(project, true);
    }

    /** 客户计价行当前配置选项 (含停用项, 供添加计价项默认启用/更正显式查看停用) */
    public static List<SettleCustomerPricingOptionView> options(List<Row> rows) {
        List<SettleCustomerPricingOptionView> out = new ArrayList<>();
        for (Row row : rows) {
            out.add(new SettleCustomerPricingOptionView(
                    row.customerPricingId() == null ? "" : String.valueOf(row.customerPricingId()),
                    row.pricingKey(),
                    row.customerStageId() == null ? "" : String.valueOf(row.customerStageId()),
                    OaTexts.text(row.customerStageName()), OaTexts.text(row.stage()),
                    OaTexts.text(row.dataType()), OaTexts.text(row.unit()),
                    OaTexts.text(row.queue()), OaTexts.text(row.remark()),
                    row.arPrice() == null ? "" : SettleMapping.decOut(row.arPrice()),
                    row.disabled(), !row.disabled()));
        }
        return out;
    }

    private List<Row> rows(SettleProjectRefMapper.CustomerProjRef project, boolean includeDisabled) {
        Map<Long, SettleProjectRefMapper.CustStageRef> dict =
                SettleCustomerMapping.stageDict(projectMapper.customerStages());
        List<String> csIds = SettleCustomerMapping.customerStageIds(project.pcss(), project.pcs());
        Map<String, String> stageToCs = SettleCustomerMapping.stageToCs(csIds, dict);
        List<SettleProjectRefMapper.CustPricingRef> cps = projectMapper.customerPricingRows(project.pid());
        if (!cps.isEmpty()) {
            return fromCustomerRows(cps, project, dict, includeDisabled);
        }
        return fromLegacyCombos(project, dict, stageToCs);
    }

    private List<Row> fromCustomerRows(List<SettleProjectRefMapper.CustPricingRef> cps,
            SettleProjectRefMapper.CustomerProjRef project,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, boolean includeDisabled) {
        Map<Long, List<SettleProjectRefMapper.ExecDetailRef>> byCp = new LinkedHashMap<>();
        for (SettleProjectRefMapper.ExecDetailRef d : projectMapper.execDetails(project.pid())) {
            if (d.customerPricingId() != null) {
                byCp.computeIfAbsent(d.customerPricingId(), k -> new ArrayList<>()).add(d);
            }
        }
        List<Row> out = new ArrayList<>();
        for (SettleProjectRefMapper.CustPricingRef cp : cps) {
            if (cp.disabled() && !includeDisabled) {
                continue;
            }
            List<SettleProjectRefMapper.ExecDetailRef> details = byCp.getOrDefault(cp.id(), List.of());
            String stage = details.isEmpty() ? EMPTY_STAGE : OaTexts.text(details.get(0).stage());
            String csId = cp.customerStageId() == null ? "" : String.valueOf(cp.customerStageId());
            out.add(new Row(cp.id(), cp.customerStageId(),
                    SettleCustomerMapping.customerStageName(csId, dict), stage,
                    OaTexts.text(cp.dataType()), OaTexts.text(cp.unit()),
                    OaTexts.blankToNull(cp.queue()), OaTexts.blankToNull(cp.remark()), cp.arPrice(),
                    SettleCustomerMapping.pricingKey(csId, cp.dataType(), cp.unit(), cp.queue(), cp.remark()),
                    details.isEmpty() ? null : details.get(0).cid(), cp.disabled()));
        }
        return out;
    }

    private List<Row> fromLegacyCombos(SettleProjectRefMapper.CustomerProjRef project,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, Map<String, String> stageToCs) {
        Map<String, SettleProjectRefMapper.CustComboRef> groups = SettleCustomerMapping.firstComboByKey(
                projectMapper.customerCombos(project.pid()), stageToCs);
        List<Row> out = new ArrayList<>();
        for (Map.Entry<String, SettleProjectRefMapper.CustComboRef> entry : groups.entrySet()) {
            SettleProjectRefMapper.CustComboRef combo = entry.getValue();
            String csId = stageToCs.getOrDefault(OaTexts.text(combo.stage()), "");
            Long csLong = OaTexts.longOr(csId, null);
            out.add(new Row(null, csLong, SettleCustomerMapping.customerStageName(csId, dict),
                    OaTexts.text(combo.stage()), OaTexts.text(combo.dataType()), OaTexts.text(combo.unit()),
                    OaTexts.blankToNull(combo.queue()), OaTexts.blankToNull(combo.remark()),
                    combo.arPrice(), entry.getKey(), combo.cid(), false));
        }
        return out;
    }

    private static final String EMPTY_STAGE = "";

    /** 模板定位键 (新行 customerPricingId 优先, 兼容 pricingKey) */
    public static String keyOf(Row row) {
        return row.customerPricingId() == null ? row.pricingKey() : String.valueOf(row.customerPricingId());
    }

    /** 提交键 → 模板 (客户计价行 id 或 5 元组 pricingKey 都能定位) */
    static Map<String, Row> index(List<Row> rows) {
        Map<String, Row> out = new LinkedHashMap<>();
        for (Row row : rows) {
            if (row.customerPricingId() != null) {
                out.put(String.valueOf(row.customerPricingId()), row);
            }
            out.putIfAbsent(row.pricingKey(), row);
        }
        return out;
    }
}
