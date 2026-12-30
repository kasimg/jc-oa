package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.nvl;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.service.SettleBillGenService.Group;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.mapper.SettleRefMapper;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算单生成资格闸 (2026-11-07 从严刀, 总板 279 留白②): /bill-generate 的 req.sup 必须 =
 * 会话自己的供应商 —— 供应商账号替别家传 sid 会触发他家的结算链与框架协议号回写, 传 B 的 sid 即拒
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

    /** 成单前置 (Q7/Q9): 档案缺框架协议号或签署日期即拒; 返回档案当前号供成单快照落库 */
    public String checkAgreementReady(Long supId) {
        SettleRefMapper.DocSupRef sup = refMapper.docSupplierById(supId);
        if (sup == null || !OaTexts.hasText(sup.ano()) || sup.signedOn() == null) {
            throw SettleErrorCode.AGREEMENT_REQUIRED.of();
        }
        return OaTexts.trim(sup.ano());
    }

    /** 成单前置 (账户发起时绑): 发起所选账号须属本供应商 —— 关系行首条精确匹配, 查无再解析
     *  载体 extraAccounts 备用账户 (无关系行, aid 占 0 快照为准); 无账户/对不上均拒 STL-0039 */
    public SettleRefMapper.DefAcct checkAcctReady(Long supId, String acct) {
        String wanted = OaTexts.trim(acct);
        if (!OaTexts.hasText(wanted)) {
            throw SettleErrorCode.ACCT_REQUIRED.of();
        }
        SettleRefMapper.DefAcct first = refMapper.accountByAcct(supId, wanted);
        if (first != null) {
            return first;
        }
        Map<String, Object> ext = OaJsonb.readMap(refMapper.supplierCarrier(supId));
        if (ext.get(SettleConstants.EXTRA_ACCOUNTS) instanceof List<?> extras) {
            for (Object extra : extras) {
                if (extra instanceof Map<?, ?> m && wanted.equals(OaTexts.text(m.get(SettleConstants.ACCT)))) {
                    return new SettleRefMapper.DefAcct(0L, OaTexts.text(m.get(SettleConstants.BANK)), wanted);
                }
            }
        }
        throw SettleErrorCode.ACCT_REQUIRED.of();
    }
}
