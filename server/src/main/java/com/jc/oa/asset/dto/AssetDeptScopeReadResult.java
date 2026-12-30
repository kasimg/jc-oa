package com.jc.oa.asset.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;
import java.util.Map;

/**
 * GET /api/asset/dept-scope 响应 (2026-12-17 建档部门候选过滤): 当前会话账号在资产域的可见
 * 使用部门 id 文本集 —— null = 不受限 (全部档/admin, 前端按全树出候选); 数组 = 受限部门集
 * (visibleDeptIdsOrNull 同源, 空数组 = 全拒)。ReadGate 过闸后整键不发时 data = null。
 * 不挂行裁 (scope=all, 单字段无脱敏)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = {AssetConstants.KEY_DEPT_SCOPE})
public record AssetDeptScopeReadResult(List<String> deptIds) {

    /** 收口辅助 (ReadGate 壳工厂签名): 非本对象或整键不发时折 null */
    public static AssetDeptScopeReadResult of(Object narrowed,
            Map<String, List<String>> hiddenColumns) {
        return narrowed instanceof AssetDeptScopeReadResult view ? view : null;
    }
}