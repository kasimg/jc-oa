package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基准值表格读写闸 (红线 I-24 多行业务规则外置; 2026-11-27 基准表格刀):
 * ① 生效年月值域 (SAL-1126); ② 改格项目必须是员工所属组模板内的启用「固定值 + 基准值」项
 * (SAL-1125, 每月手填/非固定值/已删/停用/未挂组/模板缺省全归此码); ③ 格金额非负且不超列宽
 * (SAL-1060, 与单人定薪明细同文案), 空 = 清空该项目。
 */
@Component
@RequiredArgsConstructor
public class PayrollArchiveGridValidator {

    private final PayrollQueryService queryService;

    /** 生效年月闸 (年 1970~2100 / 月 1~12; 越界/空 SAL-1126) */
    public YearMonth requirePeriod(Integer year, Integer month) {
        if (year == null || month == null || year < PayrollConstants.STAT_YEAR_MIN
                || year > PayrollConstants.STAT_YEAR_MAX || month < 1 || month > 12) {
            throw PayrollErrorCode.ARCHIVE_PERIOD_INVALID.of(
                    String.format(PayrollConstants.OP_DETAIL_PERIOD, year, month));
        }
        return YearMonth.of(year, month);
    }

    /**
     * 改格目标项目闸: 员工挂组 → 组挂模板存在 → 项目在模板 item_ids 内 → 项目未删、启用、
     * 计算类型 = 固定值、固定值分类空或基准值; 任一不符 SAL-1125 (项目名或 id 词面)。
     */
    public PayrollItemEntity requireGridItem(Long employeeId, Long itemId) {
        PayrollTemplateEntity template = templateOf(employeeId);
        if (template == null) {
            throw PayrollErrorCode.ARCHIVE_GRID_ITEM_INVALID.of(OaTexts.text(itemId));
        }
        PayrollItemEntity item = queryService.findItemOrNull(itemId);
        if (!inTemplate(template, item, itemId) || !Boolean.TRUE.equals(item.getEnabled())
                || !isBaseValueItem(item)) {
            throw PayrollErrorCode.ARCHIVE_GRID_ITEM_INVALID.of(item == null
                    ? OaTexts.text(itemId) : OaTexts.text(item.getName()));
        }
        return item;
    }

    /** 员工现所属考勤组的薪资配置挂载模板 (未挂考勤组/该组无薪资配置/配置无模板 = null) */
    private PayrollTemplateEntity templateOf(Long employeeId) {
        Long attGroupId = queryService.attGroupOfEmployee(employeeId);
        PayrollGroupEntity group = attGroupId == null ? null
                : queryService.findGroupByAttendanceGroupId(attGroupId);
        return group == null ? null : queryService.findTemplateOrNull(group.getTemplateId());
    }

    /** 项目在模板 item_ids 内 (项目行缺失 = 不在) */
    private static boolean inTemplate(PayrollTemplateEntity template, PayrollItemEntity item,
            Long itemId) {
        return item != null && OaJsonb.readStrList(template.getItemIds())
                .contains(String.valueOf(itemId));
    }

    /** 格金额闸 (空 = 清空返回 null; 非空 0~AMOUNT_MAX 按分位规整, 越界 SAL-1060) */
    public BigDecimal requireCellAmount(BigDecimal raw, String itemName) {
        if (raw == null) {
            return null;
        }
        if (raw.signum() < 0 || raw.compareTo(PayrollConstants.AMOUNT_MAX) > 0) {
            throw PayrollErrorCode.ARCHIVE_ITEMS_INVALID.of(OaTexts.text(itemName),
                    PayrollConstants.AMOUNT_MAX.toPlainString());
        }
        return raw.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }

    /** 固定值 + 基准值 (fixedValueMode 空归基准值: 迁移前存量行口径) */
    private static boolean isBaseValueItem(PayrollItemEntity item) {
        PayrollItemFixedModeEnum mode = PayrollItemFixedModeEnum.ofCode(item.getFixedValueMode());
        return item.getValueKind() != null
                && item.getValueKind().intValue() == PayrollItemValueKindEnum.FIXED_VALUE.code()
                && (mode == null || mode == PayrollItemFixedModeEnum.BASE);
    }
}
