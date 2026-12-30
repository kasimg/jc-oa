package com.jc.oa.ar.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.entity.FinCustMapEntity;
import com.jc.oa.ar.mapper.FinCustMapMapper;
import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.approval.event.ApprovalApprovedInput;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackHandler;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户删除回写·财务名称映射清理 (V327 主数据删除): 审批通过后同事务逻辑删
 * fin_cust_map 中该客户的映射行 (客户名称对照表随客户删除清理; 行有 deleted 走 @TableLogic)。
 * 仅承接 formType=2130 + 目标类型=customer; 其它自定义型/表单静默放行。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class ArCustMapDeleteHandler implements ApprovalWritebackHandler {

    private final FinCustMapMapper custMapMapper;

    @Override
    public Collection<Integer> supports() {
        return List.of();
    }

    @Override
    public boolean supportsCustomType() {
        return true;
    }

    @Override
    public void onApproved(ApprovalApprovedInput event) {
        if (event.formType() == null || event.formType() != MasterDeleteSupport.FORM_TYPE) {
            return;
        }
        if (!MasterDeleteSupport.TARGET_CUSTOMER.equals(MasterDeleteSupport.targetTypeOf(event.ext()))) {
            return;
        }
        Long customerId = OaTexts.longOr(OaTexts.trim(OaTexts.text(
                MasterDeleteSupport.targetIdOf(event.ext()))), null);
        if (customerId == null) {
            return;
        }
        custMapMapper.delete(Wrappers.<FinCustMapEntity>lambdaQuery()
                .eq(FinCustMapEntity::getCustomerId, customerId));
    }
}