package com.jc.oa.pricinghistory.service;

import com.jc.oa.common.web.BizException;
import com.jc.oa.pricinghistory.dto.PricingHistoryExportRequest;
import com.jc.oa.pricinghistory.dto.PricingHistoryView;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 历史计价台账导出表头筛选与排序适配器单测 (含 bizDateRaw 键映射与隐藏列拦截)。
 */
class PricingHistoryExportFilterSupportTest {

    @Test
    @DisplayName("按 bizDateRaw/finalAmount/bizDate 过滤与排序，并拦截 ACL 隐藏列")
    void filtersAndEnforcesAcl() {
        PricingHistoryView v1 = new PricingHistoryView(
                "1", "customer", "客户侧", "quote", "客户报价", "2026-03-15", "2026-03",
                null, null, "C-1", "甲客户", "C-1", "甲客户全称", null, null, null, null,
                "P-1", "P-1", "甲项目", "金融", "张三", "李四", "标注", "文本", "字", "A",
                List.of(), "含加急费", "QUOTE", "报价单", "1", "Q-1", "1", 1, null, null,
                "10.00", "100.00", "10", "10", "8.00", "8.00", "QUOTE", false, 1, "0",
                "100.00", null, null, null, "2026-03-15", "张三", "调价原因",
                Map.of(), Map.of(), List.of());
        PricingHistoryView v2 = new PricingHistoryView(
                "2", "execution", "执行侧", "settle", "执行结算", "2026-04-01", "2026-04",
                null, null, "S-1", "乙供应商", null, null, "S-1", "乙供应商", null, null,
                "P-2", "P-2", "乙项目", "政企", "王五", "赵六", "质检", "文本", "字", "B",
                List.of(), "正常", "SETTLE", "结算", "2", "S-2", "1", 1, null, null,
                null, null, null, "5", "4.00", "4.00", "EXEC", false, 1, "0",
                "20.00", null, null, null, "2026-04-01", "王五", "无",
                Map.of(), Map.of(), List.of());

        PricingHistoryExportRequest req = new PricingHistoryExportRequest(
                null, null, null, null, null, null, null, null, null, null, null, null,
                "{\"bizDateRaw\":{\"contains\":\"加急\"},\"finalAmount\":{\"min\":\"50\"}}",
                "finalAmount", "desc");
        List<PricingHistoryView> out = PricingHistoryExportFilterSupport.filterAndSort(
                List.of(v1, v2), Set.of(), req);
        assertThat(out).extracting(PricingHistoryView::id).containsExactly("1");

        PricingHistoryExportRequest hiddenReq = new PricingHistoryExportRequest(
                null, null, null, null, null, null, null, null, null, null, null, null,
                "{\"arPrice\":{\"min\":\"0\"}}", null, null);
        assertThatThrownBy(() -> PricingHistoryExportFilterSupport.filterAndSort(
                List.of(v1, v2), Set.of("arPrice"), hiddenReq))
                .isInstanceOf(BizException.class);
    }
}
