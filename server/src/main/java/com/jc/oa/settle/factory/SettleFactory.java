package com.jc.oa.settle.factory;


import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleAttachRequest;
import com.jc.oa.settle.dto.SettleCreateRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyStepEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.entity.SettlePayerEntity;
import com.jc.oa.settle.entity.SettleUrgeLogEntity;
import com.jc.oa.settle.mapper.SettleRefMapper;
import com.jc.oa.settle.service.SettleBillGenService.Group;
import com.jc.oa.supplier.service.SupplierAgreementQuery.Choice;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.OaTexts;
import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.trim;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.SettleApplyService;
import com.jc.oa.settle.service.SettleSession;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 结算域实体初始化出口): 申请主档/许可/结算单/挂单链/流转留痕/催办行的「造行」单点。
 * 发号 (SA/PM/SB 单号) 与 payer 反查外的业务闸留 service; 拆批 (BR-STL-16.4) 是
 * 结算单行内容的一部分, 随 {@link #billFromGroup} 收拢。
 */
@Component
@RequiredArgsConstructor
public class SettleFactory {

    private final SettleRefMapper refMapper;

    /** 申请主档新行 (快照/字典/合计; payer_id 由调用方经 SettlePayerWriteService 解析 ——
     *  打款公司全流程必填, 无兜底) */
    public SettleApplyEntity apply(SettleApplyService.ArchiveTarget target, SettleCreateRequest req,
            BigDecimal[] totals, boolean submitted, Long payerId) {
        String payer = trim(req.payer());
        SettleApplyEntity row = new SettleApplyEntity();
        row.setProjectId(target.projectId());
        row.setProjectName(target.projectName());
        row.setSupplierId(target.supplierId());
        row.setSupplierName(target.supplierName());
        row.setPeriod(target.period());
        row.setPayMonth(target.payMonth());
        row.setPayWay(SettleMapping.wayValue(req.way()));
        row.setPayerId(payerId);
        row.setPayerName(payer);
        row.setStatus(submitted ? 1 : 0);
        row.setVersion(1);
        row.setAmountTotal(totals[0]);
        row.setBonusTotal(totals[1]);
        row.setRemark(blankToNull(req.note()));
        row.setInitiatorName(SettleSession.currentName());
        row.setAttachFiles(attachFilesJson(req.attachments()));
        return row;
    }

    /** 申请附件 JSONB 七键 [{id,name,size,type,path,at,by}] (V309 序列化单点; at/by 服务端盖章) */
    public String attachFilesJson(List<SettleAttachRequest> items) {
        String at = OaTime.now().format(OaTime.DATE_TIME);
        String by = SettleSession.currentName();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (SettleAttachRequest item : SettleMapping.safe(items)) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(SettleConstants.ID, OaTexts.text(item.id()));
            row.put(SettleConstants.NAME, OaTexts.text(item.name()));
            row.put(SettleConstants.SIZE, item.size());
            row.put(SettleConstants.TYPE, OaTexts.text(item.type()));
            row.put(SettleConstants.PATH, trim(item.path()));
            row.put(SettleConstants.AT, at);
            row.put(SettleConstants.BY, by);
            rows.add(row);
        }
        return OaJsonb.write(rows);
    }

    /** 流转留痕一行 (version 快照当时 ver; comment 空归 NULL) */
    public SettleApplyStepEntity step(long applyId, int version, String node, int action,
            String who, String note) {
        SettleApplyStepEntity s = new SettleApplyStepEntity();
        s.setApplyId(applyId);
        s.setVersion(version);
        s.setNode(node);
        s.setAction(action);
        s.setOperatorName(who);
        s.setComment(blankToNull(note));
        return s;
    }

    /** 供应商发起结算单 (生成组口径; 拆批逐张按各自付款方式拆出后汇总; 账户 = 发起时供应商所选,
     *  资格闸已验归属 STL-0039, 备用账户 aid=0 快照为准;
     *  协议号取供应商档案当前值快照, 仅供历史留档, 读展示仍走档案当前值) */
    public SettleBillEntity billFromGroup(String code, Group g, Choice agreement, SettleRefMapper.DefAcct acct) {
        Split split = splitGroup(g);
        SettleBillEntity row = new SettleBillEntity();
        row.setCode(code);
        row.setSupplierId(g.applies.get(0).getSupplierId());
        row.setSupplierName(g.applies.get(0).getSupplierName());
        row.setPayerId(g.payerId);
        row.setPayerName(g.payerName);
        row.setPayMonth(g.payMonth);
        row.setPeriods(OaJsonb.write(g.periods));
        row.setAmount(g.amount);
        row.setBonus(g.bonus);
        row.setStatus(6); // 待财务审批: 供应商发起, 财务在这一格审批 (值域扩 6)
        row.setIsSupplement(g.supplement);
        row.setAgreementId(agreement.id());
        row.setAgreementNo(agreement.agreementNo());
        row.setAgreementSignedOn(agreement.signedOn());
        row.setAgreementDateSource(SettleConstants.AGREEMENT_DATE_AT_GENERATION);
        row.setStampCount(0);
        row.setInvoiceCount(0);
        row.setGeneratedByName(SettleSession.currentName());
        row.setAccountId(acct.aid());
        row.setBankSnapshot(OaTexts.text(acct.bank()));
        row.setBranchNoSnapshot(OaTexts.text(acct.branchNo()));
        row.setAccountSnapshot(OaTexts.text(acct.acct()));
        row.setAccountHolderSnapshot(OaTexts.text(acct.holder()));
        row.setAmountMid(split.mid());
        row.setAmountEnd(split.end());
        row.setBatchNote(split.note());
        row.setVersion(1);
        return row;
    }

    /** 打款公司字典新行 (惰性登记: 结算域首次用到字典 payer 短名时落一行, 见 SettlePayerWriteService) */
    public SettlePayerEntity payer(String code, String name, String fullName, String addr, String tel) {
        SettlePayerEntity row = new SettlePayerEntity();
        row.setCode(code);
        row.setName(name);
        row.setFullName(fullName);
        row.setAddress(addr);
        row.setTel(tel);
        row.setEnabled(Boolean.TRUE);
        return row;
    }

    /** 付款登记台账新行 (分次登记/批量整额/红冲共用): payDate=业务日, note 空白归 null, 操作人=会话昵称 */
    public SettleBillPaymentEntity payment(long billId, LocalDate payDate, BigDecimal amount,
            String note, Long reversedPaymentId) {
        SettleBillPaymentEntity row = new SettleBillPaymentEntity();
        row.setBillId(billId);
        row.setPayDate(payDate);
        row.setAmount(amount);
        row.setNote(blankToNull(note));
        row.setOperatorName(SettleSession.currentName());
        row.setReversedPaymentId(reversedPaymentId);
        return row;
    }

    /** 申请挂单链一行 */
    public SettleBillApplyEntity billApplyLink(long billId, long applyId) {
        SettleBillApplyEntity link = new SettleBillApplyEntity();
        link.setBillId(billId);
        link.setApplyId(applyId);
        return link;
    }

    /** 催办新行 (code=UY 序列发号后传入; 渠道清单调用方 cleanChannels 后传入) */
    public SettleUrgeLogEntity urge(String code, String month, String target, String channelsJson,
            String note) {
        SettleUrgeLogEntity row = new SettleUrgeLogEntity();
        row.setCode(code);
        row.setMonth(month);
        row.setTarget(target);
        row.setChannels(channelsJson);
        row.setNote(note);
        row.setOperatorName(SettleSession.currentName());
        return row;
    }

    // ---------- 拆批 (BR-STL-16.4, 生成时算死) ----------

    /** 拆批结果: mid/end 金额 + batchNote 文案 */
    private record Split(BigDecimal mid, BigDecimal end, String note) {
    }

    /** 逐张申请按各自付款方式拆出月中/月末金额后汇总; 付款方式一致沿用现文案, 混合写「按各申请付款方式拆批」 */
    private Split splitGroup(Group g) {
        BigDecimal mid = BigDecimal.ZERO;
        BigDecimal endAmt = BigDecimal.ZERO;
        boolean sameWay = true;
        Integer firstWay = g.applies.isEmpty() ? null : g.applies.get(0).getPayWay();
        for (SettleApplyEntity a : g.applies) {
            if (!Objects.equals(firstWay, a.getPayWay())) {
                sameWay = false;
            }
            BigDecimal[] parts = splitOne(nvl(a.getAmountTotal()), a.getPayWay(), g.payMonth);
            mid = mid.add(parts[0]);
            endAmt = endAmt.add(parts[1]);
        }
        String note = sameWay ? splitNote(firstWay == null ? 3 : firstWay, g.payMonth)
                : String.format(SettleConstants.FMT_SPLIT_MIXED, SettleMapping.group(mid), SettleMapping.group(endAmt));
        return new Split(mid, endAmt, note);
    }

    /** 单张拆批: 1 月中全付 / 2 月末全付 / 3 各半 (奇数分归月中批); 15 号已过则月中批并入月末 */
    private static BigDecimal[] splitOne(BigDecimal amount, Integer payWay, String payMonth) {
        int way = payWay == null ? 3 : payWay;
        if (way == 2) {
            return new BigDecimal[] {BigDecimal.ZERO, amount};
        }
        if (way == 3) {
            if (midGone(payMonth)) {
                return new BigDecimal[] {BigDecimal.ZERO, amount};
            }
            OaMoneyUtils.HalfSplit half = OaMoneyUtils.splitHalf(amount);
            return new BigDecimal[] {half.mid(), half.end()};
        }
        if (midGone(payMonth)) {
            return new BigDecimal[] {BigDecimal.ZERO, amount};
        }
        return new BigDecimal[] {amount, BigDecimal.ZERO};
    }

    /** 拆批 batchNote 文案 (付款方式一致时沿用现文案, 前端 splitBatch 逐字) */
    private static String splitNote(int way, String payMonth) {
        String mid = payMonth + SettleConstants.MID_SUFFIX;
        String end = payMonth + SettleConstants.SEP_DASH + String.format(SettleConstants.FMT_DAY2, monthEndDay(payMonth));
        String foot = String.format(SettleConstants.FMT_SPLIT_FOOT, mid, end);
        if (way == 2) {
            return String.format(SettleConstants.FMT_SPLIT_END_ALL, end);
        }
        if (way == 3) {
            if (midGone(payMonth)) {
                return String.format(SettleConstants.FMT_SPLIT_HALF_MID_GONE, payMonth, end);
            }
            return String.format(SettleConstants.FMT_SPLIT_HALF, foot);
        }
        if (midGone(payMonth)) {
            return String.format(SettleConstants.FMT_SPLIT_MID_MID_GONE, payMonth, end);
        }
        return String.format(SettleConstants.FMT_SPLIT_MID_ALL, mid);
    }

    /** 付款月 15 号过没过 (BR-STL-16.4, 前端 midGone 同式): 付款月早于当月或当月已过 15 号 */
    private static boolean midGone(String payMonth) {
        LocalDate today = OaTime.today();
        String current = today.format(OaTime.MONTH);
        return payMonth != null && (payMonth.compareTo(current) < 0
                || (payMonth.equals(current) && today.getDayOfMonth() > 15));
    }

    private static int monthEndDay(String payMonth) {
        String[] parts = payMonth.split(SettleConstants.SEP_DASH);
        int y = parts.length > 0 ? Integer.parseInt(parts[0]) : 1970;
        int m = parts.length > 1 ? Integer.parseInt(parts[1]) : 1;
        return LocalDate.of(y, m, 1).lengthOfMonth();
    }

    // ---------- 归一 ----------


}
