package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.nvl;

import com.jc.oa.common.base.OaTexts;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBillGenerateRequest.GroupAccount;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.service.SettleBillGenService.Group;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.supplier.service.SupplierAgreementQuery;
import com.jc.oa.supplier.service.SupplierAgreementQuery.Choice;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算单生成资格闸 (2026-11-07 从严刀, 总板 279 留白②): /bill-generate 的 req.sup 必须 =
 * 会话自己的供应商 —— 供应商账号替别家传 sid 即拒
 * (STL-0027)。是不是供应商会话以角色为准 ({@link RoleView#supplierSession()} 单源, 与读侧 self 白名单、
 * 供应商自助写口归属闸同判; 本档 = sid 两级解析: 联系人挂载 / s00xx 编号约定): 供应商角色但 sid
 * 解析不出 (身份链断) 无本档, 给谁成单都拒 (同码同文; 同日从严刀续, 此前被当非供应商账号放行);
 * 非供应商会话 (admin 修数通路, V74 门户单源发起刀的既定豁免) 不设此闸。
 */
@Component
@RequiredArgsConstructor
public class SettleBillGenValidator {

    private final RoleViewSource roleViews;
    private final SettleRefMapper refMapper;
    private final SettleApplyMapper applyMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillMapper billMapper;
    private final SupplierAgreementQuery agreementQuery;

    /** 成单请求的供应商存在性: 缺失/查无即 STL-0005, 返回 supId */
    public Long requireSupplier(String sup) {
        Long supId = SettleMapping.supIdValue(sup);
        if (supId == null || refMapper.supplierById(supId) == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return supId;
    }

    /** 无可成单申请即 STL-0010 */
    public void requireGroups(List<Group> groups) {
        if (groups.isEmpty()) {
            throw SettleErrorCode.NOTHING_TO_GENERATE.of();
        }
    }

    /** 插关联行前复核: 目标申请仍为已结算且未绑定任何在用结算单 (行锁内双保险) */
    public void requireStillSettledUnbound(List<Group> groups) {
        List<Long> ids = groups.stream().flatMap(g -> g.applies.stream())
                .map(SettleApplyEntity::getId).distinct().toList();
        List<SettleApplyEntity> rows = applyMapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .in(SettleApplyEntity::getId, ids)
                .eq(SettleApplyEntity::getStatus, SettleConstants.APPLY_STATUS_SETTLED));
        if (rows.size() != ids.size()) {
            throw SettleErrorCode.NOTHING_TO_GENERATE.of();
        }
        if (SettleBillBindingSupport.anyActiveBill(ids, billApplyMapper, billMapper)) {
            throw SettleErrorCode.APPLY_TAKEN.of();
        }
    }

    /** 存量坏行: 金额合计不大于 0 的已结算申请命中即整次拒绝并点名单号 */
    public void checkPositiveGroups(List<Group> groups) {
        List<String> bad = groups.stream().flatMap(g -> g.applies.stream())
                .filter(a -> nvl(a.getAmountTotal()).signum() <= 0)
                .map(SettleApplyEntity::getCode).sorted().toList();
        if (!bad.isEmpty()) {
            throw SettleErrorCode.GEN_BAD_AMOUNT.of(String.join(SettleConstants.SEP_DUNHAO, bad));
        }
    }

    /** 供应商会话只能给自己成单: 本档 (sid 解析值) 缺失或 ≠ req.sup 解析值即拒 */
    public void checkSelfSupplier(Long supId) {
        RoleView role = roleViews.current();
        if (!role.supplierSession()) {
            return;
        }
        Long self = SettleMapping.supIdValue(role.sid());
        if (self == null || !self.equals(supId)) {
            throw SettleErrorCode.SUP_SELF_ONLY.of();
        }
    }

    /** 在供应商行锁内取本供应商可用协议。 */
    List<Choice> requireAvailableAgreements(Long supplierId) {
        List<Choice> agreements = agreementQuery.availableForSettlement(supplierId);
        if (agreements.isEmpty()) {
            throw SettleErrorCode.AGREEMENT_REQUIRED.of();
        }
        return agreements;
    }

    /** 分组清单一旦提交，就必须与服务端当前待成单分组完全对应。 */
    Map<String, GroupAccount> indexGroupSelections(List<GroupAccount> items, List<Group> groups) {
        Map<String, GroupAccount> selections = new LinkedHashMap<>();
        if (items == null || items.isEmpty()) {
            return selections;
        }
        for (GroupAccount item : items) {
            if (item == null || item.payMonth() == null || item.payer() == null
                    || selections.putIfAbsent(groupKey(item.payMonth().trim(), item.payer().trim()), item) != null) {
                throw SettleErrorCode.AGREEMENT_SELECTION_INVALID.of();
            }
        }
        if (selections.size() != groups.size() || groups.stream()
                .anyMatch(g -> !selections.containsKey(groupKey(g.payMonth, g.payerName)))) {
            throw SettleErrorCode.AGREEMENT_SELECTION_INVALID.of();
        }
        return selections;
    }

    static String groupKey(String payMonth, String payer) {
        return payMonth + SettleConstants.SEP_BAR + payer;
    }

    /** 仅未提交任何协议选择且只有一份可用协议时兼容旧调用。 */
    Choice requireAgreement(List<Choice> agreements, Long selectedId, boolean legacy) {
        if (legacy && agreements.size() == 1) {
            return agreements.getFirst();
        }
        return agreements.stream().filter(item -> item.id().equals(selectedId)).findFirst()
                .orElseThrow(SettleErrorCode.AGREEMENT_SELECTION_INVALID::of);
    }

    /** 成单前置 (账户发起时按组绑): 优先按 accountId 校验归属本供应商的生效 sup_bank_account 行，
     *  缺 id 则按 acct 字面精确查本供应商生效行；无账户/对不上均拒 STL-0039 */
    public SettleRefMapper.DefAcct checkAcctReady(Long supId, Long accountId, String acct) {
        if (accountId != null && accountId > 0L) {
            SettleRefMapper.DefAcct byId = refMapper.accountById(supId, accountId);
            if (byId != null) {
                return byId;
            }
            throw SettleErrorCode.ACCT_REQUIRED.of();
        }
        String wanted = OaTexts.trim(acct);
        if (!OaTexts.hasText(wanted)) {
            throw SettleErrorCode.ACCT_REQUIRED.of();
        }
        SettleRefMapper.DefAcct byAcct = refMapper.accountByAcct(supId, wanted);
        if (byAcct != null) {
            return byAcct;
        }
        throw SettleErrorCode.ACCT_REQUIRED.of();
    }
}
