package com.jc.oa.flow.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.flow.FlowConstants;
import java.util.List;
import java.util.Map;

/**
 * flowInsts 读端点 (GET /api/flowInsts) 行 View —— 实例行包 (B8a, §七 Q-6 行/详情拆分):
 * 只装「页面消费面 ∪ 引擎面」15 活键, 砍 3 零消费死键 (相对详情 View {@link FlowInstView}):
 * defId/defVer (FD- 推导码与发起版本, 前端零读 —— 类型声明保留是 mock 轨种子形状)、dept
 * (服务端恒 EMPTY 的占位键, 原站遗留形状)。flowInsts 无整单覆盖写 (写端点全单行动作回读),
 * 砍键不清库。聚合/写回读 = {@link FlowInstView} 详情 View 全量不动 (金片零漂移),
 * 两包形状有意不同不对拍 (B5 ArReceivableRowView 同律)。
 *
 * <p>@JsonFilter 必挂: fieldAcl 序列化 filter 按类级 @PolicyKey 定读键, 不挂 = 行不过闸。
 * 本域无 @Masked 登记格 (无跨域显示键), filter 查无规则恒放行。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = FlowConstants.KEY_FLOW_INSTS)
public record FlowInstRowView(String id, String formId, String formName, String by, String byName,
        String at, Map<String, Object> data, List<FlowFileView> files, List<Map<String, Object>> nodes,
        int cur, String state, List<FlowStepView> steps, List<FlowUrgeView> urges, String note, int ver) {

    /** 详情行 → 端点行包 (查询仍与聚合同源 {@code FlowQueryService#instRows()}) */
    public static FlowInstRowView of(FlowInstView v) {
        return new FlowInstRowView(v.id(), v.formId(), v.formName(), v.by(), v.byName(), v.at(),
                v.data(), v.files(), v.nodes(), v.cur(), v.state(), v.steps(), v.urges(), v.note(), v.ver());
    }

    /** 行集映射 ({@code FlowQueryService#instRowViews()} 的本体) */
    public static List<FlowInstRowView> ofAll(List<FlowInstView> rows) {
        return rows.stream().map(FlowInstRowView::of).toList();
    }
}
