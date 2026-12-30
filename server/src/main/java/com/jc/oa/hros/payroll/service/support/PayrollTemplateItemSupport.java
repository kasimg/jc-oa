package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/** 模板 item_ids 数组序展开启用项目 (档案表格读 / 月结预警共用单源; 项目与模板查询按当前区显式收口)。 */
public final class PayrollTemplateItemSupport {

    private PayrollTemplateItemSupport() {
    }

    public static List<PayrollItemEntity> enabledItems(Long templateId, PayrollTemplateMapper templateMapper,
            PayrollItemMapper itemMapper, Predicate<PayrollItemEntity> accept) {
        PayrollTemplateEntity template = PayrollZoneSqlSupport.selectById(templateMapper,
                PayrollTemplateEntity::getId, PayrollTemplateEntity::getZone, templateId);
        if (template == null) {
            return List.of();
        }
        List<String> rawIds = OaJsonb.readStrList(template.getItemIds());
        if (rawIds.isEmpty()) {
            return List.of();
        }
        Map<Long, PayrollItemEntity> byId = PayrollZoneSqlSupport.selectByIds(itemMapper,
                PayrollItemEntity::getId, PayrollItemEntity::getZone,
                rawIds.stream().map(Long::parseLong).toList()).stream()
                .collect(Collectors.toMap(PayrollItemEntity::getId, i -> i, (a, b) -> a));
        List<PayrollItemEntity> items = new ArrayList<>();
        for (String rawId : rawIds) {
            PayrollItemEntity item = byId.get(Long.parseLong(rawId));
            if (item != null && Boolean.TRUE.equals(item.getEnabled()) && accept.test(item)) {
                items.add(item);
            }
        }
        return items;
    }
}
