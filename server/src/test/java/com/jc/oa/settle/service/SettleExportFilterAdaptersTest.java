package com.jc.oa.settle.service;

import com.jc.oa.common.web.BizException;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.dto.OperatingExportRequest;
import com.jc.oa.settle.dto.OperatingForecastView;
import com.jc.oa.settle.dto.OperatingMetricsView;
import com.jc.oa.settle.dto.OperatingProjectRowView;
import com.jc.oa.settle.dto.ReconcileExportRequest;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.dto.SettleBillExportRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 看板/结算单导出适配器单元测试: 验证对账、经营(总览/分析)、结算单导出的表头筛选/排序/ACL 拦截。
 */
class SettleExportFilterAdaptersTest {

    @Test
    @DisplayName("对账导出按表头标签 multi/客户结算态/数值严格不等号过滤与排序")
    void filtersReconcileLedgerRows() {
        ReconcileLedgerRowView r1 = new ReconcileLedgerRowView(
                "2026-03", "P-1", "甲项目", "C-1", "甲客户全称", "甲客户", "金融",
                List.of("重点", "标注"), "张三", List.of("张三"), "李四",
                "MASTER", false, List.of(), true, "已结算",
                "100.00", "0.00", "0.00", "50.00", "0.00", "20.00",
                "80.00", "-20.00", "50.00", "0.00", "50.00", "0.00", "50.00", "30.00");
        ReconcileLedgerRowView r2 = new ReconcileLedgerRowView(
                "2026-04", "P-2", "乙项目", "C-2", "乙客户全称", "乙客户", "政企",
                List.of("质检"), "王五", List.of("王五"), "赵六",
                "MASTER", true, List.of("owner"), false, "未结算",
                null, "0.00", "0.00", "0.00", "0.00", "0.00",
                null, "0.00", null, "0.00", "0.00", "0.00", null, "0.00");

        ReconcileExportRequest req = new ReconcileExportRequest(
                null, null, null, null, null, null, null, null, null, null,
                "{\"tags\":{\"values\":[\"标注\"]},\"projectReceivable\":{\"min\":\"0\",\"minExcl\":true}}",
                "projectBalance", "desc");
        List<ReconcileLedgerRowView> out = SettleReconcileExportFilterSupport
                .filterAndSort(List.of(r1, r2), Set.of(), req);
        assertThat(out).extracting(ReconcileLedgerRowView::proj).containsExactly("P-1");

        // customerName 被隐藏时仍保留 customerShort 列（用简称过滤），但筛选隐藏列 projectReceivable 必须拒绝
        assertThatThrownBy(() -> SettleReconcileExportFilterSupport.filterAndSort(
                List.of(r1, r2), Set.of("projectReceivable"), req))
                .isInstanceOf(BizException.class);
    }

    @Test
    @DisplayName("经营总览按表头异常类别筛选与排序")
    void filtersOperatingOverview() {
        OperatingForecastView f1 = new OperatingForecastView(
                "full_period", "全期", true, "100", true, "100", false, null,
                true, "100", true, "0", true, "50", "50", "50", "0", "0",
                false, null, true, "50", true, "0", true, "50", "completed", "核算完成",
                true, true, false, List.of(), true, true, true, true, "profit", "盈利");
        OperatingMetricsView m1 = new OperatingMetricsView(
                true, false, "100.00", "100.00", "80.00", "40.00", "0.00", "30.00",
                "0.00", "40.00", "0.00", "60.00", "70.00", "0.00", "0.00", "20.00", "10.00");
        OperatingProjectRowView ov1 = new OperatingProjectRowView(
                "P-1", "甲项目", "C-1", "甲客户", "甲", "金融", List.of(), "张三", List.of(), "李四",
                "MASTER", false, List.of(), List.of("2026-03"), "full_period", "全期",
                f1, m1, 1, 5, 0, "10.00", List.of("loss"));
        OperatingProjectRowView ov2 = new OperatingProjectRowView(
                "P-2", "乙项目", "C-2", "乙客户", "乙", "政企", List.of(), "王五", List.of(), "赵六",
                "MASTER", false, List.of(), List.of("2026-04"), "full_period", "全期",
                f1, m1, 0, 0, 0, "0.00", List.of());

        OperatingExportRequest ovReq = new OperatingExportRequest(
                null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                "{\"abnormalCategories\":{\"values\":[\"亏损\"]}}", "projectName", "asc");
        List<OperatingProjectRowView> ovOut = SettleOperatingExportFilterSupport
                .filterOverview(List.of(ov1, ov2), Set.of(), ovReq);
        assertThat(ovOut).extracting(OperatingProjectRowView::proj).containsExactly("P-1");
    }

    @Test
    @DisplayName("经营分析按表头月份 YYYY-MM-DD 区间筛选")
    void filtersOperatingAnalysis() {
        OperatingAnalysisMetricsView am1 = new OperatingAnalysisMetricsView(
                true, false, true, false, false, 0, 0, 0,
                "100", "0", "50", "0", "50", "100", "100", "80", "40", "0", "30",
                "30", "0", "40", "0", "60", "70", "0", "0", "50", "20", "10", "10", "0");
        OperatingAnalysisRowView an1 = new OperatingAnalysisRowView(
                "projectPnl", "project", "P-1", "甲项目", 1, "P-1", "甲项目", "C-1", "甲客户", "甲",
                "金融", "张三", List.of(), List.of(), false, "MASTER", "2026-03", "month",
                null, null, false, "full_period", null, null, am1, null, null);
        OperatingExportRequest anReq = new OperatingExportRequest(
                "projectPnl", "project", "projectBalance", null, null, null, null, null, null, null,
                null, null, null, null, null,
                "{\"month\":{\"dateMode\":\"range\",\"min\":\"2026-03-01\",\"max\":\"2026-03-31\"}}",
                "rank", "asc");
        List<OperatingAnalysisRowView> anOut = SettleOperatingExportFilterSupport
                .filterAnalysis(List.of(an1), Set.of(), anReq);
        assertThat(anOut).extracting(OperatingAnalysisRowView::proj).containsExactly("P-1");
    }

    @Test
    @DisplayName("结算单导出支持金额严格区间与状态多选筛选")
    void filtersSettleBills() {
        SettleBillEntity b1 = new SettleBillEntity();
        b1.setId(1L);
        b1.setCode("SB-2603-S0001");
        b1.setSupplierId(1L);
        b1.setPayerName("嘉创");
        b1.setPayMonth("2026-03");
        b1.setAmount(new BigDecimal("120.50"));
        b1.setAmountMid(new BigDecimal("60.25"));
        b1.setAmountEnd(new BigDecimal("60.25"));
        b1.setStatus(SettleConstants.BILL_STATUS_PAY_SUCCESS);

        SettleBillEntity b2 = new SettleBillEntity();
        b2.setId(2L);
        b2.setCode("SB-2604-S0002");
        b2.setSupplierId(2L);
        b2.setPayerName("智创");
        b2.setPayMonth("2026-04");
        b2.setAmount(new BigDecimal("0.00"));
        b2.setAmountMid(BigDecimal.ZERO);
        b2.setAmountEnd(BigDecimal.ZERO);
        b2.setStatus(SettleConstants.BILL_STATUS_RETURNED);

        SettleBillExportRequest req = new SettleBillExportRequest(null, null, null, null,
                "{\"amount\":{\"min\":\"0\",\"minExcl\":true},\"state\":{\"values\":[\"支付成功\",\"已退回\"]}}",
                "amount", "desc");
        List<SettleBillEntity> out = SettleBillExportFilterSupport.filterAndSort(
                List.of(b1, b2),
                Map.of(1L, "供应商甲", 2L, "供应商乙"),
                Map.of(1L, List.of(new SettleApplyEntity())),
                req);
        assertThat(out).extracting(SettleBillEntity::getCode).containsExactly("SB-2603-S0001");
        assertThat(SettleBillExportFilterSupport.hasStateColFilter(req.colFilters())).isTrue();
    }
}
