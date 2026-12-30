package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjectIdsView;
import com.jc.oa.common.permission.RowSupView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 结算单聚合行出参 (28 键 + B6 Q-C 显示格 supplierName + V319 分次付款三键 paidAmount/unpaidAmount/payments,
 * 与老 billRowOf 逐键一致; JSONB 直出/payNoteLogs/材料条目具名)。
 *
 * <p>脱敏三件套 (FA2 面 5, 判定源恒 permission-policy.json 的 fieldAcl[settleBills]
 * .hide=["amount","mid","end"]): 本键同属 moneyExempt —— 豁免语义 = 金额字段对<b>全员</b>恒明文
 * (与登记默认 HIDE 的金额键相反), 注解只作登记簿 + 生成链源材料, 运行期由 moneyExempt 早退兜住
 * (SettleLineView 同款划界)。行谓词接驳: 数据域页签权限刀 (2026-12-17) 起 settleBills 移出
 * MINE_DROP_KEYS 进 projectScopeKeys, 按项目并集裁行 ({@link RowProjectIdsView}: 所挂申请的项目
 * 任一可见即出, 无申请/无项目不命中); supplier self 白名单行归属走 {@link RowSupView}。
 * supplierName 为 Q-C 跨域显示格 (B6 新挂
 * VISIBLE identity, 悬空 sup id 回空串), 前端禁拉供应商主档拼显示。
 * flowMatched = 该单被流水核销合计 (看板后台化同批 2026-11-07, 经 fin 域窄窗口
 * FinFlowMatchQuery 按单取数; 支出归集行前端优先吃本格, 不再本地扫 bankFlows ——
 * 原始 bankFlows 已收五档名单, 非名单角色不再出现「已付款 · 待核销」假显)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_BILLS)
public record SettleBillView(String id, String sup,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String supplierName,
        String payer, String month, String payMonth,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount, String state, Integer ver, String rejectNote,
        boolean supplement, @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object mid,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object end,
        Long accountId, String bank, String bankNo, String acct, String holder, List<String> applies,
        String genAt, String genBy, String genAcct, String batchNote, String payNote,
        List<SettlePayNoteLogView> payNoteLogs, String costAt, String costNode,
        String agreementNo, String agreementSignedOn, String agreementDateSource,
        List<String> periods, List<SettleFileItemView> stampFiles,
        List<SettleFileItemView> invFiles, List<SettleBillLogView> logs,
        Object flowMatched,
@Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object paidAmount,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object unpaidAmount,
        List<SettleBillPaymentView> payments,
        List<SettleBillRoundView> rounds,
        /** 行裁自报 (批量装载): 所挂申请的项目 code 并集; 仅判定面用, 不上 wire */
        @JsonIgnore List<String> projectIds) implements RowSupView, RowProjectIdsView {

    /** supplier self 白名单 sup 归属读值 (与 Map 行的 sup 键同值同形) */
    @Override
    public Object rowSup() {
        return sup;
    }

    /** projectScopeKeys 连带行裁自报: 多申请取项目并集, 任一可见即出; 无申请/无项目不命中 */
    @Override
    public List<String> rowProjectIds() {
        return projectIds;
    }
}
