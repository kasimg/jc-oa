package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBillGenerateRequest;
import com.jc.oa.settle.dto.SettleBillGenerateRequest.GroupAccount;
import com.jc.oa.settle.dto.SettleBillView;
import com.jc.oa.settle.dto.SettleGenerateView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.common.base.OaTime;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static com.jc.oa.common.base.OaTexts.nvl;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.factory.SettleFactory;
import com.jc.oa.settle.enums.SettleBillLogActionEnum;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.supplier.service.SupplierAgreementQuery.Choice;
import static com.jc.oa.settle.service.SettleBillGenValidator.groupKey;

/**
 * 结算单生成 (/F78①, 0924-01 供应商发起): /bill-generate。
 * 服务端跑 pendingGeneration 同口径 —— 把这家公司「已结算且未挂进任何结算单」的申请按
 * 「付款月 × 打款公司」各成一张; 补结算标记 = 同键已有非「已退回」在用单; 拆批在生成时算死
 * (BR-STL-16.4 只看付款月 15 号过没过, 确认时沿用不再重算); 金额 = Σ申请 amount_total
 * (coef 新口径落库值, 与前端 applyTotal 同源)。
 * 发号照前端 nextBillCode: 首张 SB-YYMM-Sxxxx、补单 -B/-B2…、带尾巴的号参与判重
 * (原站 /api/next-code parseInt 认不出 -B 的撞号缺陷, 此处全量扫前缀规避)。
 * 每组独立选择一份本供应商可用协议，编号与签署日期在成单时固化。
 */
@Service
@RequiredArgsConstructor
public class SettleBillGenService {

    /** 已结算 (申请 status) / 已退回 (结算单 status, 不算在用键) */
    private static final int SETTLED = 5;
    private static final int RETURNED = 7;

    private final SettleApplyMapper applyMapper;
    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillLogWriter logs;
    private final SettleQueryService queryService;
    private final SettleFactory factory;
    private final SettleBillNotifier billNotifier;
    private final ProjectNoQuery projectNoQuery;
    private final SettleBillGenValidator selfGenGuard;
    private final SettleTrailWriter trailWriter;
    private final SettleRefMapper refMapper;

    /** /bill-generate: 按组独立选协议与账户，兼容旧调用共用 acct */
    @Transactional
    public SettleGenerateView generate(SettleBillGenerateRequest req) {
        Long supId = selfGenGuard.requireSupplier(req.sup());
        if (refMapper.lockSupplier(supId) == null) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        // 供应商账号只能给自己成单 (2026-11-07 从严刀; admin 无 sid 不设此闸)
        selfGenGuard.checkSelfSupplier(supId);
        List<Group> groups = pendingGroups(supId);
        selfGenGuard.requireGroups(groups);
        selfGenGuard.requireStillSettledUnbound(groups);
        selfGenGuard.checkPositiveGroups(groups);
        List<Choice> agreements = selfGenGuard.requireAvailableAgreements(supId);
        Map<String, GroupAccount> choices = selfGenGuard.indexGroupSelections(req.groupAccounts(), groups);
        boolean legacy = choices.values().stream().noneMatch(choice -> choice.agreementId() != null);
        List<BillSelection> selections = new ArrayList<>(groups.size());
        for (Group g : groups) {
            GroupAccount choice = choices.get(groupKey(g.payMonth, g.payerName));
            Choice agreement = selfGenGuard.requireAgreement(agreements, choice == null ? null : choice.agreementId(), legacy);
            SettleRefMapper.DefAcct account = choice == null
                    ? selfGenGuard.checkAcctReady(supId, null, req.acct())
                    : selfGenGuard.checkAcctReady(supId, choice.accountId(), choice.acct());
            selections.add(new BillSelection(g, agreement, account));
        }
        List<SettleBillView> created = new ArrayList<>(groups.size());
        for (BillSelection selection : selections) {
            created.add(insertBill(selection.group(), selection.agreement(), selection.account()));
        }
        return new SettleGenerateView(created);
    }

    private record BillSelection(Group group, Choice agreement, SettleRefMapper.DefAcct account) {
    }

    // ---------- pendingGeneration 服务端版 ----------

    /** 已结算未挂单申请按 付款月×打款公司 分组 (前端 pendingGeneration 同口径同序; 主键有序 FOR UPDATE
     *  与已结算后驳回的 lockBatch 统一加锁顺序, 消除并发生成绑定已回退申请的竞态) */
    private List<Group> pendingGroups(long supId) {
        List<SettleApplyEntity> settled = applyMapper.selectList(Wrappers.<SettleApplyEntity>lambdaQuery()
                .eq(SettleApplyEntity::getSupplierId, supId).eq(SettleApplyEntity::getStatus, SETTLED)
                .orderByAsc(SettleApplyEntity::getId).last(OaConstants.SQL_FOR_UPDATE));
        if (settled.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> bound = billApplyMapper.selectList(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                        .in(SettleBillApplyEntity::getApplyId, settled.stream().map(SettleApplyEntity::getId).toList()))
                .stream().map(SettleBillApplyEntity::getApplyId).toList();
        Map<String, Group> map = new LinkedHashMap<>();
        for (SettleApplyEntity a : settled) {
            if (bound.contains(a.getId())) {
                continue;
            }
            Group g = map.computeIfAbsent(a.getPayMonth() + SettleConstants.SEP_BAR + a.getPayerId(),
                    k -> newGroup(a));
            g.applies.add(a);
            g.amount = g.amount.add(nvl(a.getAmountTotal()));
            g.bonus = g.bonus.add(nvl(a.getBonusTotal()));
            if (!g.periods.contains(a.getPeriod())) {
                g.periods.add(a.getPeriod());
            }
        }
        for (Group g : map.values()) {
            g.periods.sort(Comparator.naturalOrder());
            g.applies.sort(Comparator.comparing(SettleApplyEntity::getCode)); // code 升序 = link id 序 = 契约 applies 序
        }
        return map.values().stream()
                .sorted(Comparator.comparing((Group g) -> g.payMonth).reversed()
                        .thenComparing(g -> g.payerName)).toList();
    }

    /** 补结算 = 同 供应商×付款月×打款公司 已有非「已退回」在用单 (前端同判据) */
    private Group newGroup(SettleApplyEntity a) {
        boolean supplement = !billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                .select(SettleBillEntity::getId)
                .eq(SettleBillEntity::getSupplierId, a.getSupplierId())
                .eq(SettleBillEntity::getPayMonth, a.getPayMonth())
                .eq(SettleBillEntity::getPayerId, a.getPayerId())
                .ne(SettleBillEntity::getStatus, RETURNED)).isEmpty();
        return new Group(a.getPayMonth(), a.getPayerId(), a.getPayerName(), supplement);
    }

    // ---------- 成单落库 ----------

    private SettleBillView insertBill(Group g, Choice agreement, SettleRefMapper.DefAcct acct) {
        SettleBillEntity row = factory.billFromGroup(nextCode(g), g, agreement, acct);
        DupKeyGuard.guard(() -> billMapper.insert(row), SettleErrorCode.DUP_UKS);
        for (SettleApplyEntity a : g.applies) {
            DupKeyGuard.guard(() -> billApplyMapper.insert(factory.billApplyLink(row.getId(), a.getId())),
                    SettleErrorCode.DUP_UKS);
        }
        logs.add(row.getId(), SettleBillLogActionEnum.LAUNCH, SettleSession.currentName(),
                String.format(SettleConstants.FMT_GEN_LAUNCH_TO, g.applies.size(), g.supplement ? SettleConstants.GEN_SUPPLEMENT : EMPTY));
        trailWriter.billStatus(row, null, row.getStatus(), "CREATE",
                g.supplement ? SettleConstants.GEN_SUPPLEMENT : EMPTY, OaTime.today());
        billNotifier.generated(row);
        return queryService.billRowOf(row.getId());
    }


    /** 发号 (前端 nextBillCode 逐字): 首张 base、补单 base-B / base-B2…; used 全量判重 */
    private String nextCode(Group g) {
        long supId = g.applies.get(0).getSupplierId();
        String base = SettleConstants.BILL_CODE_PREFIX + SettleMapping.monthCode(g.payMonth) + SettleConstants.SEP_DASH
                + projectNoQuery.supNo(supId).replace(SettleConstants.SEP_DASH, EMPTY);
        for (int n = 0; n < 99; n++) {
            String cand = g.supplement ? (n == 0 ? base + SettleConstants.SUPP_SUFFIX : base + SettleConstants.SUPP_SUFFIX + (n + 1))
                    : (n == 0 ? base : base + SettleConstants.SEP_DASH + (n + 1));
            if (!billMapper.exists(Wrappers.<SettleBillEntity>lambdaQuery()
                    .eq(SettleBillEntity::getCode, cand))) {
                return cand;
            }
        }
        return base + SettleConstants.SUPP_SUFFIX + SettleConstants.SUPP_CAP;
    }

    // ---------- 拆批 (BR-STL-16.4, 生成时算死) ----------

    // ---------- 内部件 ----------




    /** 生成组 (前端 BillGenGroup 同构): 付款月 × 打款公司 一组一张单 (包级: SettleFactory 造行同读) */
    public static final class Group {
        public final String payMonth;
        public final Long payerId;
        public final String payerName;
        public final boolean supplement;
        public final List<SettleApplyEntity> applies = new ArrayList<>();
        public final List<String> periods = new ArrayList<>();
        public BigDecimal amount = BigDecimal.ZERO;
        public BigDecimal bonus = BigDecimal.ZERO;

        Group(String payMonth, Long payerId, String payerName, boolean supplement) {
            this.payMonth = payMonth;
            this.payerId = payerId;
            this.payerName = payerName;
            this.supplement = supplement;
        }
    }
}
