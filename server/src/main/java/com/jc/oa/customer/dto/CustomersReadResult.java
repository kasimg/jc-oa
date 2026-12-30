package com.jc.oa.customer.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/customers 响应壳 (B1a 端点壳约定: {rows, hiddenColumns}; B2 样板批首例)。
 * 挂 @PolicyKey 声明键归属 —— ArchUnit 钉 B 的判定面; hiddenColumns 与聚合 envelope
 * columnAcl 同语义 (无隐藏列 = 空 Map)。
 *
 * <p>落位与注解形态说明: ① 住 dto/ (Map 出参钉禁 controller/service 包); ② @JsonFilter
 * 是「@PolicyKey × dto 包必带 filter」钉的登记要求 —— 壳本身无被裁字段, rows/hiddenColumns
 * 两键不在 fieldAcl 登记内, filter 回调恒放行、序列化输出不受影响。B1a 示例名 CustomersOut
 * 因命名门禁 (词表无 Out) 改 {@code *ReadResult}。</p>
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 读端点响应壳照此 —— {@code @JsonFilter} + 单键 {@code @PolicyKey}
 * (读键 = policy 键), 命名 {@code *ReadResult}。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.CUSTOMERS})
public record CustomersReadResult(Object rows, Map<String, List<String>> hiddenColumns) {
}
