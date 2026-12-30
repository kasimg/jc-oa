package com.jc.oa.inquiry.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.inquiry.InquiryConstants;
import java.util.List;

/**
 * 询报价记录视图 (列表/详情/写回执同形): 客户名称与报价金额/单价挂 @Masked 字段权限,
 * 执行侧等无权限角色在键级 denyBases 已整键拦除; 基线只对商务/财务/管理员/总监开放可见.
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {InquiryConstants.READ_KEY})
public record InquiryView(String id, String code,
        String customerId,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.IDENTITY)
        String customerName,
        String bizDate, String stage, String dataType, String unit, String queue,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String quotePrice,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY)
        String quoteAmount,
        List<InquiryConditionView> conditions, String rawNote,
        List<InquiryAttachView> attachments, String lostReason,
        int status, String statusText,
        String projectId, String projectCode, String projectName,
        String source, int version,
        String createdBy, String createdAt, String updatedBy, String updatedAt) {
}
