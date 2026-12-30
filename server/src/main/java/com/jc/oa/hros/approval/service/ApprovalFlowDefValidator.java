package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.ApprovalErrorCode;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalComponentEnum;
import com.jc.oa.hros.approval.enums.ApprovalConditionDimEnum;
import com.jc.oa.hros.approval.enums.ApprovalDedupModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalEmptyNodeModeEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.mapping.ApprovalCustomTypeMapping;
import com.jc.oa.hros.approval.mapper.ApprovalCustomTypeMapper;
import com.jc.oa.hros.approval.util.ApprovalFlowTreeParser.FlowItem;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 流程模板保存规则闸 (红线 I 节 24: 多行规则判断外置): 类型放行/名/条件维度/链级配置闸。
 * 错误出口全走 ApprovalErrorCode, 闸序与原 service 方法体内判断顺序一致 —— 保存口全部
 * 显式拒 (APR-1093 族), 配置错不静默折默认。变体体系与发起范围双退役 (刀2), 对应闸已删。
 *
 * <p>发起申请节点 (刀3) 的位置闸 (至多一个 + 须首位 + 三型/values 载荷) 单点在
 * {@code ApprovalInitiatorNodeParser} (树解析期执行, 保存口经 {@code ApprovalFlowDefWriteService.save}
 * 的 parse 必经), 本类不重复 —— 此处只闸「树内条件维 × 类型」元数据。</p>
 */
@Component
@RequiredArgsConstructor
public class ApprovalFlowDefValidator {

    private final ApprovalCustomTypeMapper customTypeMapper;

    /** 类型放行闸: 内置枚举码 ∪ 自定义型 (2000+ 且类型行存在 —— 停用型也允许存定义,
     *  停用只闸发起) */
    public void checkTypeAllowed(Integer formType) {
        if (ApprovalTypeEnum.ofCode(formType) != null) {
            return;
        }
        if (formType == null || formType < ApprovalConstants.CUSTOM_TYPE_BASE
                || customTypeMapper.byType(formType) == null) {
            throw ApprovalErrorCode.TYPE_INVALID.of();
        }
    }

    /** 名闸: 保存口必填 */
    public void checkNameRequired(String name) {
        if (!OaTexts.hasText(name)) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_DEF_NAME_REQUIRED);
        }
    }

    /** 条件维度元数据闸 (F2): 树内每条条件的 dim ∈ 预设集 (按类型/控件/组件推导,
     *  越维显式拒 —— 维度随表单形状走, 失效条件人话拒不自动清理) */
    public void checkDims(Integer formType, List<FlowItem> tree) {
        walkDims(tree, presetOf(formType));
    }

    /** 链级配置码闸: 去重/空节点模式给值时须在枚举集 (缺省在 applyCommon 折默认) */
    public void checkChainModes(Integer dedupMode, Integer emptyNodeMode) {
        if (dedupMode != null && ApprovalDedupModeEnum.ofCode(dedupMode) == null) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_COND_UNKNOWN_DEDUP);
        }
        if (emptyNodeMode != null
                && ApprovalEmptyNodeModeEnum.ofCode(emptyNodeMode) == null) {
            throw ApprovalErrorCode.FLOW_DEF_INVALID.of(ApprovalConstants.TEXT_COND_UNKNOWN_EMPTY_MODE);
        }
    }

    /** 预设集 (条件维刀口径): 内置型 = 组件自带维; 自定义型按行折 —— 金额挂金额控件**或明细
     *  金额列** (2026-11-13 金额维度贯通: 运行时金额 = 明细合计回填, 控件被互斥闸挤掉不等于
     *  没金额), 假种挂假期类型供给 (绑 LEAVE 组件或池挂 leaveType; resign 同名键是离职类型不算);
     *  缺类型行 = 存量兜底有金额无假种 */
    private Set<ApprovalConditionDimEnum> presetOf(Integer formType) {
        if (formType < ApprovalConstants.CUSTOM_TYPE_BASE) {
            return ApprovalConditionDimEnum.availableDims(formType);
        }
        ApprovalCustomTypeEntity type = customTypeMapper.byType(formType);
        String ext = type == null ? null : type.getExt();
        List<String> controls = type == null
                ? List.of() : ApprovalCustomTypeMapping.controlsOf(ext);
        boolean amountControl = type == null
                || controls.contains(ApprovalConstants.CUSTOM_CONTROL_AMOUNT)
                || ApprovalCustomTypeMapping.linesAmountOn(ext);
        boolean leaveSupplied = ApprovalComponentEnum.LEAVE.key().equals(
                type == null ? null : type.getComponent())
                || controls.contains(ApprovalConstants.CUSTOM_CONTROL_LEAVE_TYPE);
        return ApprovalConditionDimEnum.customDims(amountControl, leaveSupplied);
    }

    /** 维度闸递归步进: 分支条件逐条过闸, 子树续走 */
    private void walkDims(List<FlowItem> items, Set<ApprovalConditionDimEnum> allowed) {
        for (FlowItem item : items) {
            if (!item.isBranch()) {
                continue;
            }
            for (var branch : item.branches()) {
                for (var condition : branch.conditions()) {
                    if (!allowed.contains(condition.dimEnum())) {
                        throw ApprovalErrorCode.FLOW_DEF_INVALID.of(String.format(
                                ApprovalConstants.TEXT_COND_DIM_GONE,
                                condition.dimEnum().text()));
                    }
                }
                walkDims(branch.nodes(), allowed);
            }
            walkDims(item.defaultNodes(), allowed);
        }
    }
}
