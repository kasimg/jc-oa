package com.jc.oa.hros.contract.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.contract.dto.EcontractView;
import com.jc.oa.hros.contract.entity.EcontractEntity;
import com.jc.oa.hros.contract.enums.EcontractStatusEnum;
import com.jc.oa.hros.contract.enums.EcontractTermTypeEnum;
import com.jc.oa.hros.contract.enums.EcontractTypeEnum;
import java.time.LocalDate;

/**
 * 合同域读映射单源 (红线 E20: 纯函数单向 entity→view, 跨表反查参数化传入)。
 * 人名由调用方从员工维表带入, 缺失折空串 (同 PayrollMapping 口径);
 * displayStatus 读时现算 = 〔台账桩裁剪〕到期态不翻转落库, 每次读按当日重算
 * (时间单源 OaTime.today 由调用方传入, 本类禁直调 now, 红线 8b)。
 */
public final class EcontractMapping {

    private EcontractMapping() {
    }

    /** 合同行视图 (分页/写端点回显共用; today 与到期窗口天数由调用方带入) */
    public static EcontractView econtractView(EcontractEntity c, String employeeName, LocalDate today,
            int expiringSoonDays) {
        int display = displayStatus(c, today, expiringSoonDays);
        return new EcontractView(c.getId(), c.getEmployeeId(), OaTexts.text(employeeName),
                OaTexts.text(c.getContractNo()), c.getContractType(),
                EcontractTypeEnum.textOf(c.getContractType()), c.getTermType(),
                EcontractTermTypeEnum.textOf(c.getTermType()), dateText(c.getStartDate()),
                dateText(c.getEndDate()), display, EcontractStatusEnum.textOf(display),
                OaTexts.text(c.getRemark()));
    }

    /**
     * 展示态现算 (优先级: 已解除 > 已到期 > 即将到期 > 履行中):
     * 解除态读 DB 真值; 到期两档按 endDate 与今日比较 —— 到期日当天仍算履行中
     * (末日在岗口径〔自研定案台账桩裁剪〕); 无固定期限 (endDate null) 恒履行中。
     */
    public static int displayStatus(EcontractEntity c, LocalDate today, int expiringSoonDays) {
        Integer stored = c.getStatus();
        if (stored != null && stored == EcontractStatusEnum.TERMINATED.code()) {
            return EcontractStatusEnum.TERMINATED.code();
        }
        LocalDate end = c.getEndDate();
        if (end == null) {
            return EcontractStatusEnum.ACTIVE.code();
        }
        if (end.isBefore(today)) {
            return EcontractStatusEnum.EXPIRED.code();
        }
        if (end.isBefore(today.plusDays(expiringSoonDays + 1L))) {
            return EcontractStatusEnum.EXPIRING.code();
        }
        return EcontractStatusEnum.ACTIVE.code();
    }

    private static String dateText(LocalDate date) {
        return date == null ? OaConstants.EMPTY : date.format(OaTime.DATE);
    }
}
