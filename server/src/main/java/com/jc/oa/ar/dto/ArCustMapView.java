package com.jc.oa.ar.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 客户结算单映射单条出参 (B5 起挂三件套, 直发 record 不再经 toMap 桥)。
 * customerShort 为 Q-C 跨域显示格 (B5 新挂 VISIBLE identity, 汇总名 = 客户简称, 服务端解析,
 * 前端禁拉客户主档拼显示; 悬空 customerId 回空串)。写端点 (custmap-add/update) 回读同形,
 * 行多一格无消费方受累。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ArConstants.KEY_CUST_MAP)
public record ArCustMapView(String pdf, String cust,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort) {
}
