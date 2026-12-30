package com.jc.oa.supplier.service;

import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.service.ApprovalApplyWriteService;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.dto.SupplierDeleteApplyRequest;
import com.jc.oa.supplier.dto.SupplierDeleteApplyResult;
import com.jc.oa.supplier.entity.SupBankAccountEntity;
import com.jc.oa.supplier.entity.SupChangeReqEntity;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.entity.SupExpEntity;
import com.jc.oa.supplier.entity.SupExtDataEntity;
import com.jc.oa.supplier.entity.SupFileEntity;
import com.jc.oa.supplier.entity.SupInviteEntity;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.supplier.mapper.SupBankAccountMapper;
import com.jc.oa.supplier.mapper.SupChangeReqMapper;
import com.jc.oa.supplier.mapper.SupContactMapper;
import com.jc.oa.supplier.mapper.SupExpMapper;
import com.jc.oa.supplier.mapper.SupExtDataMapper;
import com.jc.oa.supplier.mapper.SupFileMapper;
import com.jc.oa.supplier.mapper.SupInviteMapper;
import com.jc.oa.supplier.mapper.SupSupplierMapper;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.system.sysadmin.service.SysPortalAccountWriteService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 供应商删除申请与执行写服务:
 * ① applyDelete: 按 S-code 定位 → 校验 (在途/停用/原因/引用闸) → 审批窄门面建 2130 单;
 * ② executeDelete: 审批通过同事务 → 重校 → 停用门户账号 (SysPortalAccountWriteService 窄口) +
 *    逻辑删联系人/银行账户/附件/经历/变更单/扩展载体 + sup_invite 未用 token 置 used_at +
 *    sup_change_log 删除留痕 + 主档逻辑删。留痕表不动。
 */
@Service
@RequiredArgsConstructor
public class SupplierDeleteWriteService {

    private final SupSupplierMapper supplierMapper;
    private final SupContactMapper contactMapper;
    private final SupBankAccountMapper accountMapper;
    private final SupFileMapper fileMapper;
    private final SupExpMapper expMapper;
    private final SupChangeReqMapper changeReqMapper;
    private final SupExtDataMapper extDataMapper;
    private final SupInviteMapper inviteMapper;
    private final SupplierQueryService queryService;
    private final SupplierLogWriter logs;
    private final SupplierAccountQuery accountQuery;
    private final SysPortalAccountWriteService portalAccountWriteService;
    private final SupplierDeleteValidator deleteValidator;
    private final ApprovalApplyWriteService approvalApplyWriteService;

    @Transactional
    public SupplierDeleteApplyResult applyDelete(SupplierDeleteApplyRequest req) {
        SupSupplierEntity current = queryService.requireRow(req.id());
        String reason = OaTexts.trim(OaTexts.text(req.reason()));
        deleteValidator.assertApply(current, reason);
        ApprovalDetailView detail = approvalApplyWriteService.apply(new ApprovalApplyRequest(
                MasterDeleteSupport.FORM_TYPE, null, null, reason, null, null, null, null, null,
                null, MasterDeleteSupport.rawExt(MasterDeleteSupport.TARGET_SUPPLIER,
                        String.valueOf(current.getId()), displayName(current), reason),
                null, null, null, null, null));
        return new SupplierDeleteApplyResult(String.valueOf(detail.form().id()));
    }

    /** 审批通过执行: 重校可删性 → 停账号 → 子表随删 + token 作废 + 留痕 + 主档逻辑删 */
    @Transactional
    public void executeDelete(long supplierId, String rawReason) {
        SupSupplierEntity current = SupplierErrorCode.NOT_FOUND.require(
                supplierMapper.selectById(supplierId));
        String reason = OaTexts.trim(OaTexts.text(rawReason));
        deleteValidator.assertDeletable(current, reason);
        disablePortalAccounts(supplierId);
        contactMapper.delete(Wrappers.<SupContactEntity>lambdaQuery()
                .eq(SupContactEntity::getSupplierId, supplierId));
        accountMapper.delete(Wrappers.<SupBankAccountEntity>lambdaQuery()
                .eq(SupBankAccountEntity::getSupplierId, supplierId));
        fileMapper.delete(Wrappers.<SupFileEntity>lambdaQuery()
                .eq(SupFileEntity::getSupplierId, supplierId));
        expMapper.delete(Wrappers.<SupExpEntity>lambdaQuery()
                .eq(SupExpEntity::getSupplierId, supplierId));
        changeReqMapper.delete(Wrappers.<SupChangeReqEntity>lambdaQuery()
                .eq(SupChangeReqEntity::getSupplierId, supplierId));
        extDataMapper.delete(Wrappers.<SupExtDataEntity>lambdaQuery()
                .eq(SupExtDataEntity::getBizObject, SupplierConstants.EXT_BIZ)
                .eq(SupExtDataEntity::getBizId, supplierId));
        inviteMapper.update(null, new LambdaUpdateWrapper<SupInviteEntity>()
                .eq(SupInviteEntity::getSupplierId, supplierId)
                .isNull(SupInviteEntity::getUsedAt)
                .set(SupInviteEntity::getUsedAt, OaTime.now()));
        logs.change(supplierId, SupplierConstants.LOG_DELETE,
                SupplierMapping.stateText(current.getStatus()), reason);
        supplierMapper.deleteById(supplierId);
    }

    private void disablePortalAccounts(long supplierId) {
        List<Long> userIds = accountQuery.accountUserIds(supplierId);
        for (Long userId : userIds) {
            portalAccountWriteService.disable(userId);
        }
    }

    private static String displayName(SupSupplierEntity s) {
        return String.format("%s（%s）", SupplierMapping.code(s.getId()), OaTexts.text(s.getName()));
    }
}