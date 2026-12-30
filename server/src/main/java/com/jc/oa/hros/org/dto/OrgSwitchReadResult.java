package com.jc.oa.hros.org.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.hros.org.OrgConstants;
import java.util.List;
import java.util.Map;

/**
 * GET /api/org/switchs 响应 (原站 v1/employee/switchs 的 data 为扁平对象, §7.9)。
 * 7 个 snake_case 布尔键由 @JsonProperty 钉死形状; 缺行按 false 兜底
 * (种子 used_work_type = true, 其余 false)。
 *
 * <p>读闸走 ReadGate, 但窄化后仍只保留本对象本体 (不带 {rows, hiddenColumns} 壳),
 * 因此由控制器 lambda 收口: 整键不发时 data = null。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {OrgConstants.KEY_ORG_SWITCH})
public record OrgSwitchReadResult(
        @JsonProperty("used_contract_company") boolean usedContractCompany,
        @JsonProperty("used_emp_no") boolean usedEmpNo,
        @JsonProperty("used_job_group") boolean usedJobGroup,
        @JsonProperty("used_job_level") boolean usedJobLevel,
        @JsonProperty("used_work_city") boolean usedWorkCity,
        @JsonProperty("used_work_place") boolean usedWorkPlace,
        @JsonProperty("used_work_type") boolean usedWorkType) {

    /** 收口辅助 (ReadGate 壳工厂签名): 非本对象或整键不发时折 null */
    public static OrgSwitchReadResult of(Object narrowed, Map<String, List<String>> hiddenColumns) {
        return narrowed instanceof OrgSwitchReadResult view ? view : null;
    }
}
