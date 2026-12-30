package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/org/scope/info 响应 (原站 ucenter/v2/scope/info 的 data, 四键 §7.8)。
 * 四类对象顺序照样本: work_area / dept / contract_company / business_line;
 * contract_company 与 business_line 沙箱无实体源, 恒回空对象 {}。
 * ReadGate 窄化后仍只保留本体 (非 {rows, hiddenColumns} 壳), 整键不发时 data = null。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_ORG_SCOPE})
public record OrgScopeInfoReadResult(
        @JsonProperty("work_area") OrgScopeCategoryView workArea,
        @JsonProperty("dept") OrgScopeCategoryView dept,
        @JsonProperty("contract_company") OrgScopeCategoryView contractCompany,
        @JsonProperty("business_line") OrgScopeCategoryView businessLine) {

    /** 收口辅助 (ReadGate 壳工厂签名): 非本对象或整键不发时折 null */
    public static OrgScopeInfoReadResult of(Object narrowed,
            Map<String, List<String>> hiddenColumns) {
        return narrowed instanceof OrgScopeInfoReadResult view ? view : null;
    }
}
