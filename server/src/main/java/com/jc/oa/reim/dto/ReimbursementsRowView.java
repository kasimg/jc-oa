package com.jc.oa.reim.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reim.ReimConstants;
import java.util.List;

/**
 * reimbursements 读端点 (GET /api/reimbursements) 行 View —— 列表行包 (B8b, §七 Q-6 行/详情拆分):
 * 只装「页面消费面 ∪ AP/看板现算面 ∪ 写覆盖面」17 活键 (报销页渲染/搜索/抽屉回填 + flowtodo 待办
 * + AP 付款待办/财务看板/成本台账/银行核销现算; approvalFormId 供抽屉发票双读, 杂项修复刀), 砍 3 零消费死键 (相对详情 View
 * {@link ReimRowView}): account/rdCat/rdProj —— 全仓零读 (account=申请人登录名仅写回读口径保留,
 * rd 两栏校验随 rd 域裁剪不跟, biz/reim.ts 注释同口径; 报销写端点全为定点动作无整单覆盖,
 * 砍键不清库, 写回读仍全量 ReimRowView, 两包有意不同不对拍, B5 ArReceivableRowView 同律)。
 * projName 随行 (Q-C 项目显示格, 登记单源在 ReimRowView, 同格天然两处管辖)。
 *
 * <p>@JsonFilter 必挂: fieldAcl 序列化 filter 按类级 @PolicyKey 定读键, 不挂 = 行不过闸。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ReimConstants.KEY_REIMBURSEMENTS)
public record ReimbursementsRowView(String id, int ver, String person, String dept,
        String reason, String payNote, String feeType, String proj, String projName,
        Object amount, String state, String month, String occurredOn, String attributionMonth,
        String node, String payAt, List<ReimLogView> logs, List<Object> invFiles, Long approvalFormId)
        implements RowProjView {

    /** 详情行 → 列表行 (端点包映射, 查询仍与聚合同源 {@code ReimQueryService#rows()}) */
    public static ReimbursementsRowView of(ReimRowView v) {
        return new ReimbursementsRowView(v.id(), v.ver(), v.person(), v.dept(),
                v.reason(), v.payNote(), v.feeType(), v.proj(), v.projName(),
                v.amount(), v.state(), v.month(), v.occurredOn(), v.attributionMonth(),
                v.node(), v.payAt(), v.logs(), v.invFiles(), v.approvalFormId());
    }

    /** 行集映射 ({@code ReimQueryService#listRows()} 的本体) */
    public static List<ReimbursementsRowView> ofAll(List<ReimRowView> rows) {
        return rows.stream().map(ReimbursementsRowView::of).toList();
    }

    /** ③④ mine 行裁 proj 读值 (与全量 View 同值同形, FA2 面 5 行谓词不变) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
