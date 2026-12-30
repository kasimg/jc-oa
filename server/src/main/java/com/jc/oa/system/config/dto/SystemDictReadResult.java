package com.jc.oa.system.config.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/DICT 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B9a system 四键, 照 B7b/B8b 样板)。
 * 复合键非行集: rows 装 {@link com.jc.oa.system.config.service.DictService#snapshot()} 字典映射单对象
 * (键=字典编码, 值=枚举数组; 另含派生键 tagVals/payerInfo/payer), 壳形不破例 (costHook 先例,
 * 能装 rows 壳就装)。行包拆分不适用 (Map 键=字典 code 全活: 18 展示行 applyDict 逐 code 消费,
 * payer=PAYER_VALUES / payerInfo=PAY_COMPANIES / tagVals=SYS_TAG_GROUPS 三派生键各有消费方)。
 * 挂 @PolicyKey 声明键归属; hiddenColumns 与聚合 envelope columnAcl 同语义。
 * 壳本身无被裁字段, filter 回调恒放行。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.DICT)
public record SystemDictReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
