package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/mySettleApplies 响应壳 (结算记录按发起人隔离): rows 过 ReadGate 窄化链,
 * mine/pending/biz 是单号数组 ({@code SA-YYMM-NNN}), allVisible = 管理员「全部」标签可见。
 * 挂 @PolicyKey 声明键归属 (policy 登记 denyBases=supplier, scope=serverFiltered);
 * 供应商会话整键不发时 rows=null, 单号桶一并清空 (不泄漏单号存在性)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {BootstrapKeys.MY_SETTLE_APPLIES})
public record MySettleAppliesReadResult(Object rows, List<String> mine, List<String> pending, List<String> biz,
        boolean allVisible, Map<String, List<String>> hiddenColumns) {

    /** ReadGate 壳工厂: rows/hiddenColumns 来自窄化链, 其余四键取服务内部载体 (rows=null = 整键不发) */
    public static MySettleAppliesReadResult of(Object rows, Map<String, List<String>> hiddenColumns,
            MySettleAppliesView view) {
        if (rows == null) {
            return new MySettleAppliesReadResult(null, List.of(), List.of(), List.of(), false, hiddenColumns);
        }
        return new MySettleAppliesReadResult(rows, view.mine(), view.pending(), view.biz(), view.allVisible(),
                hiddenColumns);
    }
}
