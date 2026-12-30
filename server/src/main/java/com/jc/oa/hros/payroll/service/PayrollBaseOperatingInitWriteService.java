package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地薪酬初始化服务 (V463 ticket 07):
 * 首次开启基地经营核算时，为该基地初始化标准薪资项与默认模板（zone=2, base_id=baseId），
 * 绝不复制或引用总部定薪（hros_sal_archive）。幂等可重入。
 */
@Service
@RequiredArgsConstructor
public class PayrollBaseOperatingInitWriteService {

    public static final String ITEM_BASIC_WAGE = "基本工资";
    public static final String ITEM_BASE_PERF = "基地项目绩效";
    public static final String ITEM_ALLOWANCE = "补贴";
    public static final String ITEM_DEDUCTION = "扣款";
    public static final String ITEM_TAX = "个人所得税";
    public static final String DEFAULT_TEMPLATE_NAME = "基地标准月度工资表";

    private static final int SORT_BASIC = 10;
    private static final int SORT_PERF = 20;
    private static final int SORT_ALLOWANCE = 30;
    private static final int SORT_DEDUCTION = 40;
    private static final int SORT_TAX = 50;

    private final PayrollItemMapper itemMapper;
    private final PayrollTemplateMapper templateMapper;

    /** 幂等初始化基地标准薪资项与默认模板 (zone=2, base_id=baseId) */
    @Transactional
    public void ensureBaseInitialized(long baseId) {
        PayrollZoneHolder.callBase(baseId, () -> {
            List<PayrollItemEntity> existing = itemMapper.selectList(
                    PayrollZoneSqlSupport.query(Wrappers.<PayrollItemEntity>lambdaQuery()
                            .orderByAsc(PayrollItemEntity::getSortOrder)
                            .orderByAsc(PayrollItemEntity::getId), PayrollItemEntity::getZone));
            List<PayrollItemEntity> items = existing.isEmpty() ? seedDefaultItems(baseId) : existing;
            long tplCount = templateMapper.selectCount(PayrollZoneSqlSupport.query(
                    Wrappers.<PayrollTemplateEntity>lambdaQuery(), PayrollTemplateEntity::getZone));
            if (tplCount == 0 && !items.isEmpty()) {
                seedDefaultTemplate(baseId, items);
            }
            return null;
        });
    }

    private List<PayrollItemEntity> seedDefaultItems(long baseId) {
        List<PayrollItemEntity> defs = List.of(
                buildItem(baseId, ITEM_BASIC_WAGE, PayrollItemCategoryEnum.GROSS.code(),
                        true, true, true, true, true, SORT_BASIC,
                        PayrollItemValueKindEnum.FIXED_VALUE.code(), PayrollItemFixedModeEnum.BASE.code()),
                buildItem(baseId, ITEM_BASE_PERF, PayrollItemCategoryEnum.GROSS.code(),
                        true, true, true, true, true, SORT_PERF,
                        PayrollItemValueKindEnum.BASE_PROJECT_PERF.code(), PayrollItemFixedModeEnum.BASE.code()),
                buildItem(baseId, ITEM_ALLOWANCE, PayrollItemCategoryEnum.GROSS.code(),
                        false, true, true, true, true, SORT_ALLOWANCE,
                        PayrollItemValueKindEnum.FIXED_VALUE.code(), PayrollItemFixedModeEnum.MONTHLY.code()),
                buildItem(baseId, ITEM_DEDUCTION, PayrollItemCategoryEnum.DEDUCTION.code(),
                        false, true, true, true, false, SORT_DEDUCTION,
                        PayrollItemValueKindEnum.FIXED_VALUE.code(), PayrollItemFixedModeEnum.MONTHLY.code()),
                buildItem(baseId, ITEM_TAX, PayrollItemCategoryEnum.DEDUCTION.code(),
                        true, false, false, true, false, SORT_TAX,
                        PayrollItemValueKindEnum.TAX.code(), PayrollItemFixedModeEnum.BASE.code()));
        List<PayrollItemEntity> created = new ArrayList<>();
        for (PayrollItemEntity item : defs) {
            itemMapper.insert(item);
            created.add(item);
        }
        return created;
    }

    private void seedDefaultTemplate(long baseId, List<PayrollItemEntity> items) {
        List<String> itemIds = items.stream().map(i -> String.valueOf(i.getId())).toList();
        PayrollTemplateEntity tpl = new PayrollTemplateEntity();
        tpl.setZone(PayrollZoneHolder.current().code());
        tpl.setBaseId(baseId);
        tpl.setName(DEFAULT_TEMPLATE_NAME);
        tpl.setItemIds(OaJsonb.write(itemIds));
        templateMapper.insert(tpl);
    }

    private static PayrollItemEntity buildItem(long baseId, String name, int category, boolean isSystem,
            boolean includeGross, boolean taxable, boolean includeNet, boolean includeCost,
            int sortOrder, int valueKind, int fixedValueMode) {
        PayrollItemEntity item = new PayrollItemEntity();
        item.setZone(PayrollZoneHolder.current().code());
        item.setBaseId(baseId);
        item.setName(name);
        item.setCategory(category);
        item.setSystem(isSystem);
        item.setIncludeGross(includeGross);
        item.setTaxable(taxable);
        item.setIncludeNet(includeNet);
        item.setIncludeCost(includeCost);
        item.setSortOrder(sortOrder);
        item.setEnabled(true);
        item.setDefaultAmount(BigDecimal.ZERO);
        item.setValueKind(valueKind);
        item.setFixedValueMode(fixedValueMode);
        return item;
    }
}
