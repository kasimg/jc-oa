package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.MoneyCalcBasisView;
import com.jc.oa.settle.dto.SettleLineRequest;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.mapper.SettleApplyLineMapper;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.system.sysadmin.service.SysFieldCarrierWriteService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.trim;

/**
 * 结算明细行读写仓 (create 落库 + stage 载体): settle_apply_line 无 stage 列,
 * stage 照 AR settleFiles 先例落 sys_field_data (biz_object='settle_apply_line')。
 * 行金额口径 (ADR 0005): price 空 = 待定价 (amount 存 0, 读侧随 price 出 "");
 * 有效金额 = 未提前舍入的数量×执行结算单价乘积, 或经确认的人工覆盖金额 (amountEdited);
 * 逐行乘系数 HALF_UP 取到分再加奖惩得最终入账金额; amountTotal = Σ(行小计), bonusTotal = Σbonus。
 * 每行落库规则版本与计算依据, 读侧以 final_amount 为准 (规则升级不改写历史确认金额)。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class SettleLineStore {

    private final SettleApplyLineMapper lineMapper;
    private final SettleProjectRefMapper comboMapper;
    private final SysFieldCarrierWriteService carrierWrite;

    /** 明细落库 + stage 载体 (类型×单位唯一由 uk 承载 BR-STL-1) + 队列/计价备注快照 (V307) */
    public void insertAll(long applyId, List<SettleLineRequest> lines) {
        Map<Long, SettleProjectRefMapper.ComboMetaRef> metas = comboMetas(lines);
        for (SettleLineRequest input : SettleMapping.safe(lines)) {
            Long comboId = SettleMapping.comboIdValue(input.comboId());
            SettleProjectRefMapper.ComboMetaRef meta = comboId == null ? null : metas.get(comboId);
            SettleApplyLineEntity line = buildLine(applyId, input, comboId, meta, calcOf(input));
            lineMapper.insert(line);
            insertStage(line.getId(), stageOf(input.stage(), meta));
        }
    }

    private static SettleApplyLineEntity buildLine(long applyId, SettleLineRequest input,
            Long comboId, SettleProjectRefMapper.ComboMetaRef meta, OaMoneyUtils.LineCalc calc) {
        SettleApplyLineEntity line = new SettleApplyLineEntity();
        line.setApplyId(applyId);
        line.setCombinationRowId(comboId);
        line.setCustomerPricingId(meta == null ? null : meta.customerPricingId());
        line.setDataType(OaTexts.firstNonBlank(meta == null ? null : meta.dataType(), trim(input.type())));
        line.setUnit(OaTexts.firstNonBlank(meta == null ? null : meta.unit(), trim(input.unit())));
        line.setQty(calc.qty());
        line.setPrice(calc.price());
        line.setAmount(calc.effective());
        line.setBonus(calc.bonus());
        line.setCoef(calc.coef());
        line.setListPrice(SettleMapping.num(input.listPrice()));
        line.setPriceEdited(Boolean.TRUE.equals(input.priceEdited()));
        line.setAmountEdited(calc.manualOverride());
        line.setRemark(blankToNull(input.note()));
        line.setQueue(blankToNull(meta == null ? null : meta.queue()));
        line.setPricingRemark(blankToNull(meta == null ? null : meta.remark()));
        line.setFinalAmount(calc.finalAmount());
        line.setRuleVersion(OaMoneyUtils.RULE_VERSION);
        line.setCalcBasis(OaJsonb.write(MoneyCalcBasisView.of(calc.basis())));
        return line;
    }

    private static String stageOf(String inputStage, SettleProjectRefMapper.ComboMetaRef meta) {
        return OaTexts.firstNonBlank(meta == null ? null : meta.stage(), trim(inputStage));
    }

    /** 本次提交明细涉及的组合行快照 (comboId 去重后一次查; 缺键/查无 = 空, 不回退三键) */
    private Map<Long, SettleProjectRefMapper.ComboMetaRef> comboMetas(List<SettleLineRequest> lines) {
        List<Long> ids = new ArrayList<>();
        for (SettleLineRequest input : SettleMapping.safe(lines)) {
            Long comboId = SettleMapping.comboIdValue(input.comboId());
            if (comboId != null && !ids.contains(comboId)) {
                ids.add(comboId);
            }
        }
        Map<Long, SettleProjectRefMapper.ComboMetaRef> out = new LinkedHashMap<>();
        if (ids.isEmpty()) {
            return out;
        }
        for (SettleProjectRefMapper.ComboMetaRef ref : comboMapper.comboMetas(ids)) {
            out.put(ref.cid(), ref);
        }
        return out;
    }

    /** 合计现算: amountTotal=Σ(ROUND(有效金额×coef/100, 2, HALF_UP)+bonus); bonusTotal=Σbonus */
    public BigDecimal[] totals(List<SettleLineRequest> lines) {
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal bonus = BigDecimal.ZERO;
        for (SettleLineRequest input : SettleMapping.safe(lines)) {
            OaMoneyUtils.LineCalc calc = calcOf(input);
            amount = amount.add(calc.finalAmount());
            bonus = bonus.add(calc.bonus());
        }
        return new BigDecimal[] {OaMoneyUtils.cents(amount), OaMoneyUtils.cents(bonus)};
    }

    /**
     * 明细行计算单点 (totals 与 insertAll 共用): 收口至 OaMoneyUtils.settleLine
     * (有效金额 = 人工覆盖或未提前舍入的 qty×price; 乘系数保留完整中间值, 入账节点 HALF_UP 取到分再加奖惩)。
     */
    public static OaMoneyUtils.LineCalc calcOf(SettleLineRequest input) {
        return OaMoneyUtils.settleLine(new OaMoneyUtils.LineInput(
                nvl(SettleMapping.num(input.qty())), SettleMapping.num(input.price()),
                SettleMapping.num(input.amount()), input.amountEdited(), coefOf(input),
                SettleMapping.num(input.bonus())));
    }

    /** coef 归一: 空/非数字 → 100 (前端 lineCoef 同判据, 按 0 会把整行金额悄悄抹掉) */
    static Integer coefOf(SettleLineRequest input) {
        BigDecimal c = SettleMapping.num(input.coef());
        return c == null ? Integer.valueOf(100) : Integer.valueOf(c.intValueExact());
    }

    /** 乘系数 (前端 lineScaled 同式): 有效金额×coef/100 后 HALF_UP 到分 */
    public static BigDecimal scaled(BigDecimal amount, Integer coef) {
        return OaMoneyUtils.supplierScaled(amount, coef);
    }

    /** 已落库行的最终入账金额: 有 final_amount 用 final_amount (历史确认金额不重算), 缺则按现规则算 */
    public static BigDecimal finalOf(SettleApplyLineEntity line) {
        if (line.getFinalAmount() != null) {
            return line.getFinalAmount();
        }
        return OaMoneyUtils.lineFinal(scaled(OaTexts.nvl(line.getAmount()), line.getCoef()),
                OaTexts.nvl(line.getBonus()));
    }

    /** stage 载体一行 (空 stage 不落; 无载体读侧归 ""); 写走 system 窄门面, 操作人/审计列由窗口自动填充 */
    private void insertStage(long lineId, String stage) {
        String raw = stage == null ? EMPTY : trim(stage);
        if (raw.isEmpty()) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put(SettleConstants.LINE_STAGE, raw);
        carrierWrite.upsert(SettleConstants.LINE_STAGE_OBJ, lineId, OaJsonb.write(data));
    }
}
