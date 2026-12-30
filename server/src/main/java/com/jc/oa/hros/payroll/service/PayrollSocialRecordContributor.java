package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 社保/公积金台账落账贡献器 (1a 刀 V248 五险并入薪资项目; 替代 V227 参保方案联动组件)。
 * 比例×基数项目按「是否个人扣缴」分两类: 扣项 (category=2) 的个人部分进工资条列值, 已由引擎算好;
 * 本组件在生成态把同一批项目的单位部分与非扣项 (工伤/生育等) 聚合成险类条 (hros_soc_record 一条),
 * 交生成主流程 UPSERT (source=2)。基数为空/0 = 未参保 → 该员工零条, 不落台账。
 */
@Component
@RequiredArgsConstructor
public class PayrollSocialRecordContributor {

    /** 险类聚合 (fundKind 取 PayrollConstants.FUND_KIND_*; 金额已分位) */
    public record Contribution(int fundKind, BigDecimal baseAmount,
            BigDecimal companyAmount, BigDecimal personalAmount) {
    }

    /** 单员工聚合成险类条 (基地薪酬 zone=2 彻底旁路 hros_soc_record) */
    public List<Contribution> apply(List<PayrollItemEntity> items, Map<Long, BigDecimal> values, long groupId) {
        if (PayrollZoneHolder.isBase()) {
            return List.of();
        }
        Accrual social = new Accrual();
        Accrual fund = new Accrual();
        for (PayrollItemEntity item : items) {
            BigDecimal[] hit = hitOf(item, values, groupId);
            if (hit == null) {
                continue;
            }
            (isFund(item) ? fund : social).add(isPersonal(item), hit[0], hit[1]);
        }
        List<Contribution> out = new ArrayList<>();
        if (social.base.signum() > 0) {
            out.add(new Contribution(PayrollConstants.FUND_KIND_SOCIAL,
                    money(social.base), money(social.company), money(social.personal)));
        }
        if (fund.base.signum() > 0) {
            out.add(new Contribution(PayrollConstants.FUND_KIND_FUND,
                    money(fund.base), money(fund.company), money(fund.personal)));
        }
        return out;
    }

    /** 本项目命中本金与比例 (非比例×基数 / 未绑基数 / 基数<=0 = null 不参与聚合) */
    private static BigDecimal[] hitOf(PayrollItemEntity item, Map<Long, BigDecimal> values, long groupId) {
        if (PayrollItemValueKindEnum.ofCode(item.getValueKind()) != PayrollItemValueKindEnum.RATE_BASE) {
            return null;
        }
        PayrollItemCalcConfig config = PayrollItemCalcConfig.read(item.getCalcConfig());
        BigDecimal base = config.rateBaseItemId() == null ? null : values.get(config.rateBaseItemId());
        BigDecimal rate = config.rateFor(groupId);
        if (base == null || base.signum() <= 0 || rate == null) {
            return null;
        }
        return new BigDecimal[] {base, money(base.multiply(rate))};
    }

    /** 险类累加器 (基数取最大 + 单位/个人两桶) */
    private static final class Accrual {
        private BigDecimal base = BigDecimal.ZERO;
        private BigDecimal company = BigDecimal.ZERO;
        private BigDecimal personal = BigDecimal.ZERO;

        private void add(boolean personalSide, BigDecimal hitBase, BigDecimal amount) {
            base = max(base, hitBase);
            if (personalSide) {
                personal = personal.add(amount);
            } else {
                company = company.add(amount);
            }
        }
    }

    /** 公积金险类判定 = 项目名含公积金关键词 (账户口径无枚举位, 命名即分类) */
    private static boolean isFund(PayrollItemEntity item) {
        return item.getName() != null && item.getName().contains(PayrollConstants.FUND_ITEM_KEYWORD);
    }

    /** 个人侧 = 扣项方向 (进工资条) */
    private static boolean isPersonal(PayrollItemEntity item) {
        return item.getCategory() != null && item.getCategory() == PayrollItemCategoryEnum.DEDUCTION.code();
    }

    private static BigDecimal max(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO
                : value.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
