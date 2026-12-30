package com.jc.oa.hros.approval.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.dto.ApprovalCtrlProps;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.util.CollectionUtils;

/**
 * 领用型 (40) 发起口 ext 单源 (刀5 表单改版 2026-11-15): 模板行 controls/meta 提取 (与
 * {@code ApprovalFactory.applyCustomControls} 同式, 领用无 leaveType 头插特例) → 委托
 * {@link ApprovalCustomCtrlSupport#writeInstanceExt} 权威化 → 领用行闸 (lines 至少一行 +
 * 逐行资产已选 + 数量 ≥1; 硬闸不看模板必填位 —— 管理员改列不漏发起闸)。
 * ext 形状与自定义型同构 ({ctrls?, lines}); 行键 asset/number 与 asset 域回写契约
 * (AssetConstants.FIELD_ASSET / ApprovalConstants.CUSTOM_CONTROL_NUMBER 同字面) 由
 * 集成测试 ApprovalAssetIssueLinesFlowTest 钉。数量仅单据记录 —— qty>1 不拆流转
 * (asset_log 一物一码每行一条, 回写侧消费)。
 */
public final class ApprovalAssetIssueCtrlSupport {

    private ApprovalAssetIssueCtrlSupport() {
    }

    /**
     * 领用落库 ext (Factory 领用分叉委托; 模板行缺失折空上下文 = 行闸拒「至少一行」, 不放行)。
     *
     * @param typeEntity 预设模板行 (V267 起 ext = 单 lines 控件; null 安全折空)
     * @param rawExt     请求 ext 原文 ({ctrls?, lines: [{k, rows}]}, 与自定义型同形)
     * @param binding    绑定控件存在性闸 (dictPick 子件查库)
     * @return 落库 ext 原文 (领用行闸恒非空)
     */
    public static String writeExt(ApprovalCustomTypeEntity typeEntity, String rawExt,
            ApprovalCustomCtrlSupport.BindingChecker binding) {
        List<String> controls = typeEntity == null ? List.of()
                : new ArrayList<>(ApprovalCustomTypeMapping.controlsOf(typeEntity.getExt()));
        Map<String, ApprovalCtrlProps> meta = new LinkedHashMap<>();
        if (typeEntity != null) {
            ApprovalComponentEnum component = ApprovalComponentEnum.ofKey(typeEntity.getComponent());
            if (component != null) {
                meta.putAll(ApprovalCustomTypeMapping.componentMetaOf(typeEntity.getExt(), component));
            }
            meta.putAll(ApprovalCustomTypeMapping.metaOf(typeEntity.getExt(), controls));
        }
        String ext = ApprovalCustomCtrlSupport.writeInstanceExt(rawExt, controls, meta, binding);
        checkIssueLines(ext, meta);
        return ext;
    }

    /** 领用行闸: 至少一行明细 → 逐行资产已选 + 数量 ≥1 (行号按落库 rows 序, 单 lines 实例) */
    private static void checkIssueLines(String ext, Map<String, ApprovalCtrlProps> meta) {
        List<Map<String, Object>> rows = issueRows(ext);
        if (CollectionUtils.isEmpty(rows)) {
            throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                    ApprovalCtrlConstants.TEXT_LINES_EMPTY, linesName(meta)));
        }
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> row = rows.get(i);
            if (cellText(row.get(ApprovalCtrlConstants.LINES_CHILD_ASSET)).isEmpty()) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalCtrlConstants.TEXT_LINES_CELL_REQUIRED, linesName(meta), i + 1,
                        ApprovalCtrlConstants.TEXT_CTRL_NAME_ASSET));
            }
            String qty = cellText(row.get(ApprovalConstants.CUSTOM_CONTROL_NUMBER));
            if (qty.isEmpty() || underOne(qty)) {
                throw ApprovalErrorCode.CTRL_INVALID.of(String.format(
                        ApprovalCtrlConstants.TEXT_ASSET_QTY_UNDER_ONE, linesName(meta), i + 1));
            }
        }
    }

    /** 落库 ext → 领用明细行拍平 (单 lines 实例的 rows; 脏形状折空 = 行闸拒) */
    private static List<Map<String, Object>> issueRows(String ext) {
        if (!OaTexts.hasText(ext)) {
            return List.of();
        }
        Object lines = OaJsonb.readMap(ext).get(ApprovalCtrlConstants.FORM_EXT_KEY_LINES);
        if (!(lines instanceof List<?> blocks)) {
            return List.of();
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Object block : blocks) {
            if (block instanceof Map<?, ?> entry
                    && entry.get(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_ROWS) instanceof List<?> list) {
                for (Object row : list) {
                    if (row instanceof Map<?, ?> cells) {
                        @SuppressWarnings("unchecked")
                        Map<String, Object> cast = (Map<String, Object>) cells;
                        rows.add(cast);
                    }
                }
            }
        }
        return rows;
    }

    /** 数量 <1 判 (数字格式已过 writeRow 的 number 闸; 防御脏值按 <1 拒) */
    private static boolean underOne(String raw) {
        try {
            return new BigDecimal(raw).compareTo(BigDecimal.ONE) < 0;
        } catch (NumberFormatException e) {
            // swallow-ok: 落库值写侧已过数字闸, 防御脏数据折 <1 拒
            return true;
        }
    }

    /** 行内取格 (字符串修剪; 数字载荷折串; 其余 = 未填) */
    private static String cellText(Object v) {
        if (v instanceof String s) {
            return OaTexts.text(OaTexts.trim(s));
        }
        if (v instanceof Number n) {
            return String.valueOf(n);
        }
        return OaConstants.EMPTY;
    }

    /** lines 控件名 (缺设置折默认名, 与快照 n 同源) */
    private static String linesName(Map<String, ApprovalCtrlProps> meta) {
        ApprovalCtrlProps m = meta.get(ApprovalCtrlConstants.CUSTOM_CONTROL_LINES);
        return m == null ? ApprovalCustomTypeMapping.defaultName(ApprovalCtrlConstants.CUSTOM_CONTROL_LINES)
                : m.name();
    }
}
