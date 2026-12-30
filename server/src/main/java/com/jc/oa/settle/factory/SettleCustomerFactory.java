package com.jc.oa.settle.factory;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.settle.entity.SettleProjectCycleEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 客户结算实体造行单点 (写路径 new + set 全部收在这里): 新录结算期采集业务发生时客户/项目/
 * 行业/标签/负责人快照, 存量归属变化不回写历史。
 */
@Component
public class SettleCustomerFactory {

    /** 客户结算期头行 (新录: 采集业务发生时归属快照, source=CURRENT, version=1) */
    public SettleCustomerEntity period(SettleProjectRefMapper.CustomerProjRef project, String month,
            LocalDate startOn, LocalDate endOn, String mode, BigDecimal amountTotal,
            List<String> owners, String remark, String creatorName) {
        SettleCustomerEntity row = new SettleCustomerEntity();
        row.setProjectId(project.pid());
        row.setPeriod(month);
        row.setStartOn(startOn);
        row.setEndOn(endOn);
        row.setSettlementMode(com.jc.oa.settle.mapping.SettleCustomerPeriodMapping.modeOf(mode));
        row.setAmountTotal(OaTexts.nvl(amountTotal));
        row.setSnapshotCustomerId(project.customerId());
        row.setSnapshotCustomerName(OaTexts.text(project.cname()));
        row.setSnapshotCustomerShort(OaTexts.text(project.cshort()));
        row.setSnapshotProjectCode(OaTexts.text(project.pcode()));
        row.setSnapshotProjectName(OaTexts.text(project.pname()));
        row.setSnapshotIndustry(OaTexts.text(project.industry()));
        row.setSnapshotTags(OaJsonb.write(SettleCustomerPeriodMapping.tagsOf(project.tags())));
        row.setSnapshotOwner(SettleCustomerPeriodMapping.primaryOwner(owners));
        row.setSnapshotOwners(OaJsonb.write(owners));
        row.setSnapshotPm(pmOf(project));
        row.setSnapshotAt(OaTime.now());
        row.setVersion(1);
        row.setSource(SettleCustomerPeriodMapping.SOURCE_CURRENT);
        row.setRemark(OaTexts.blankToNull(remark));
        row.setCreatedByName(OaTexts.blankToNull(creatorName));
        return row;
    }

    /** 项目负责人主值: pm 兼容格优先, 空则 pms 数组首位 */
    private static String pmOf(SettleProjectRefMapper.CustomerProjRef project) {
        List<String> pms = OaJsonb.readStrList(project.ppms());
        return OaTexts.firstNonBlank(project.ppm(), pms.isEmpty() ? "" : pms.get(0));
    }

    /** 项目结算周期行 (项目级) */
    public SettleProjectCycleEntity cycle(Long projectId, String type, Integer startDay, Integer endDay) {
        SettleProjectCycleEntity row = new SettleProjectCycleEntity();
        row.setProjectId(projectId);
        row.setCycleType(type);
        row.setStartDay(startDay);
        row.setEndDay(endDay);
        return row;
    }

    /** 客户结算明细快照行 (客户计价行模板 + 手填键 + 系数/奖惩/最终金额 + V348/V391 计算依据) */
    public SettleCustomerLineEntity line(Long customerId,
            com.jc.oa.settle.service.SettleCustomerTemplateQuery.Row tpl, BigDecimal ar,
            BigDecimal qty, BigDecimal amount, Integer coef, BigDecimal bonus, BigDecimal finalAmount,
            String remark, int sortNo, String calcBasis) {
        SettleCustomerLineEntity row = new SettleCustomerLineEntity();
        row.setCustomerId(customerId);
        row.setCustomerPricingId(tpl.customerPricingId());
        row.setPricingKey(tpl.pricingKey());
        row.setCombinationRowId(tpl.firstDetailId());
        row.setCustomerStageId(tpl.customerStageId() == null ? "" : String.valueOf(tpl.customerStageId()));
        row.setCustomerStageName(OaTexts.text(tpl.customerStageName()));
        row.setStage(OaTexts.text(tpl.stage()));
        row.setDataType(OaTexts.text(tpl.dataType()));
        row.setUnit(OaTexts.text(tpl.unit()));
        row.setQueue(tpl.queue());
        row.setPricingRemark(tpl.remark());
        row.setArPrice(ar);
        row.setQty(OaTexts.nvl(qty));
        row.setAmount(OaTexts.nvl(amount));
        row.setCoef(coef == null ? 100 : coef);
        row.setBonus(OaTexts.nvl(bonus));
        row.setFinalAmount(OaTexts.nvl(finalAmount));
        row.setRemark(OaTexts.blankToNull(remark));
        row.setSortNo(sortNo);
        row.setRuleVersion(com.jc.oa.common.base.OaMoneyUtils.RULE_VERSION);
        row.setCalcBasis(calcBasis);
        return row;
    }
}
