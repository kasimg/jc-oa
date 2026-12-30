package com.jc.oa.ar.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * receivables 读端点 (GET /api/receivables) 行 View —— 列表行包 (B5, §七 Q-6 行/详情拆分):
 * 只装「页面消费面 ∪ 写覆盖面 ∪ 现算派生面」十活键 (ar 页渲染/排序/搜索 + 各看板/台账现算
 * + 写动作回填), 砍 4 零消费死键 (相对详情 View {@link ArReceivableView}): remark/logs/dunLogs/
 * settleFiles —— 页面渲染面 ∪ 写覆盖面 ∪ 现算派生面并集之外 (催收回显 UI 原站即无, 前端只写不读;
 * 存量值只在库里, AR 写端点全为定点动作无整单覆盖, 砍键不清库)。dunning 计数活键保留。
 *
 * <p>@JsonFilter 必挂: fieldAcl 序列化 filter 按类级 @PolicyKey 定读键, 不挂 = 行不过闸。
 * 同名同模块字段 (customerShort) 不在此挂 @Masked —— 登记单源在 {@link ArReceivableView},
 * 同一格天然两处管辖 (§七机制 2), filter 按 wire 名对两个 View 类同判。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ArConstants.KEY_RECEIVABLES)
public record ArReceivableRowView(String id, String customer, String customerShort, String proj,
        Object amount, String state, String due, String gotAt,
        String invoice, int dunning) implements RowProjView {

    /** 详情行 → 列表行 (端点包映射, 查询仍与聚合同源 {@code ArQueryService#receivables()}) */
    public static ArReceivableRowView of(ArReceivableView v) {
        return new ArReceivableRowView(v.id(), v.customer(), v.customerShort(), v.proj(),
                v.amount(), v.state(), v.due(), v.gotAt(), v.invoice(), v.dunning());
    }

    /** 行集映射 ({@code ArQueryService#listRows()} 的本体) */
    public static List<ArReceivableRowView> ofAll(List<ArReceivableView> rows) {
        return rows.stream().map(ArReceivableRowView::of).toList();
    }

    /** ③④ mine 行裁 proj 读值 (FA2 面 2: 行直出记录形, 谓词不再吃 Map) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
