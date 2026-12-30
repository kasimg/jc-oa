package com.jc.oa.customer.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.dto.CustomerDeleteApplyRequest;
import com.jc.oa.customer.dto.CustomerDeleteApplyResult;
import com.jc.oa.customer.entity.CusCustomerContactEntity;
import com.jc.oa.customer.entity.CusCustomerEntity;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import com.jc.oa.customer.entity.CusCustomerLogEntity;
import com.jc.oa.customer.mapper.CusCustomerContactMapper;
import com.jc.oa.customer.mapper.CusCustomerInvoiceMapper;
import com.jc.oa.customer.mapper.CusCustomerLogMapper;
import com.jc.oa.customer.mapper.CusCustomerMapper;
import com.jc.oa.customer.mapper.CustomerDeleteMapper;
import com.jc.oa.customer.mapping.CustomerMapping;
import com.jc.oa.hros.approval.dto.ApprovalApplyRequest;
import com.jc.oa.hros.approval.dto.ApprovalDetailView;
import com.jc.oa.hros.approval.service.ApprovalApplyWriteService;
import com.jc.oa.settle.service.SettleCustomerCycleWriteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户删除申请与执行写服务:
 * ① applyDelete: 校验 (在途/停用/原因/引用闸) → 经审批发起窄门面 (ApprovalApplyWriteService,
 *    04-11-07 门面清单已登记) 建 2130 审批单; 主档/子表即刻锁写 (在途判实测审批单 status=1);
 * ② executeDelete: 审批通过回写调 (同事务) → 重校 → 逻辑删主档 + 开票/对接人子表 +
 *    kb_doc 解绑 + 写 cus_customer_log(delete, 原因) ; fin_cust_map 清理由 ar 域回写 handler 同事务处理。
 */
@Service
@RequiredArgsConstructor
public class CustomerDeleteWriteService {

    private final CusCustomerMapper customerMapper;
    private final CusCustomerInvoiceMapper invoiceMapper;
    private final CusCustomerContactMapper contactMapper;
    private final CusCustomerLogMapper logMapper;
    private final CustomerDeleteMapper deleteMapper;
    private final CustomerDeleteValidator deleteValidator;
    private final ApprovalApplyWriteService approvalApplyWriteService;
    private final SettleCustomerCycleWriteService cycleWriteService;

    /** 申请删除: 校验通过后发起统一审批表单 2130, 回审批单 id */
    @Transactional
    public CustomerDeleteApplyResult applyDelete(CustomerDeleteApplyRequest req) {
        CusCustomerEntity current = require(parseId(req.id()));
        String reason = OaTexts.trim(OaTexts.text(req.reason()));
        deleteValidator.assertApply(current, reason);
        ApprovalDetailView detail = approvalApplyWriteService.apply(new ApprovalApplyRequest(
                MasterDeleteSupport.FORM_TYPE, null, null, reason, null, null, null, null, null,
                null, MasterDeleteSupport.rawExt(MasterDeleteSupport.TARGET_CUSTOMER,
                        String.valueOf(current.getId()), displayName(current), reason),
                null, null, null, null, null));
        return new CustomerDeleteApplyResult(String.valueOf(detail.form().id()));
    }

    /** 审批通过执行: 重校可删性 → 主档+子表逻辑删 + 遗留绑定清理 + 删除留痕 (同事务) */
    @Transactional
    public void executeDelete(long customerId, String rawReason) {
        CusCustomerEntity current = require(customerId);
        String reason = OaTexts.trim(OaTexts.text(rawReason));
        deleteValidator.assertDeletable(current, reason);
        invoiceMapper.delete(Wrappers.<CusCustomerInvoiceEntity>lambdaQuery()
                .eq(CusCustomerInvoiceEntity::getCustomerId, customerId));
        contactMapper.delete(Wrappers.<CusCustomerContactEntity>lambdaQuery()
                .eq(CusCustomerContactEntity::getCustomerId, customerId));
        cycleWriteService.deleteByCustomer(customerId);
        customerMapper.deleteById(customerId);
        deleteMapper.clearKbDocCustomer(customerId);
        pushDeleteLog(customerId, CustomerMapping.statusText(current.getStatus()), reason);
    }

    private void pushDeleteLog(long customerId, String from, String reason) {
        CusCustomerLogEntity log = new CusCustomerLogEntity();
        log.setCustomerId(customerId);
        log.setFieldKey(CustomerConstants.LOG_DELETE);
        log.setOldValue(from);
        log.setNewValue(reason);
        logMapper.insert(log);
    }

    private CusCustomerEntity require(long customerId) {
        return CustomerErrorCode.NOT_FOUND.require(customerMapper.selectById(customerId));
    }

    private static long parseId(String raw) {
        return CustomerErrorCode.NOT_FOUND.require(
                OaTexts.longOr(OaTexts.trim(OaTexts.text(raw)), null));
    }

    private static String displayName(CusCustomerEntity c) {
        return String.format("%s（%s）", OaTexts.text(c.getName()), OaTexts.text(c.getCode()));
    }
}