package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollItemView;
import com.jc.oa.hros.payroll.dto.PayrollOpLogRowView;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollSlipBatchRowView;
import com.jc.oa.hros.payroll.dto.PayrollTemplateView;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollOpLogEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollPayslipEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipBatchEntity;
import com.jc.oa.hros.payroll.entity.PayrollSlipRowEntity;
import com.jc.oa.hros.payroll.entity.PayrollTemplateEntity;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.enums.PayrollPayBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipBatchStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollSlipConfirmStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollOpLogMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollPayslipMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipBatchMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSlipRowMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.mapping.PayrollPayMapping;
import com.jc.oa.hros.payroll.mapping.PayrollSlipMapping;
import com.jc.oa.hros.payroll.service.support.PayrollCoreFilterRegistry;
import com.jc.oa.hros.payroll.service.support.PayrollTableSqlSupport;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪酬配置、发放批、工资条批与操作日志表头筛选/排序/分面查询服务。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollConfigTableQueryService {

    private static final String TABLE_ITEMS = "hros_sal_item i";
    private static final String TABLE_TEMPLATES = "hros_sal_template t";
    private static final String TABLE_OP_LOGS = "hros_sal_op_log l";
    private static final String COL_BATCH_ID = "b.id";
    private static final String ORDER_DESC = " DESC";

    private final PayrollCoreFilterRegistry registry;
    private final TableFilterGate gate;
    private final PayrollItemMapper itemMapper;
    private final PayrollTemplateMapper templateMapper;
    private final PayrollPayBatchMapper payBatchMapper;
    private final PayrollPayslipMapper payslipMapper;
    private final PayrollSlipBatchMapper slipBatchMapper;
    private final PayrollSlipRowMapper slipRowMapper;
    private final PayrollOpLogMapper opLogMapper;

    /** 工资项目列表 (兼容表头筛选/排序)。 */
    public List<PayrollItemView> items(String readKey, String colFilters, String sortKey, String sortDir) {
        TableFilterRegistry reg = registry.items();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = PayrollTableSqlSupport.baseZonePredicates("i", params);
        List<Long> ids = gate.queryAllIds(reg, parsed, "i.id", TABLE_ITEMS,
                basePreds, params, "i.sort_order ASC, i.id ASC");
        return TableFilterOrderSupport.orderedByIds(ids,
                        ids.isEmpty() ? List.of() : itemMapper.selectBatchIds(ids), PayrollItemEntity::getId)
                .stream().map(PayrollMapping::itemView).toList();
    }

    /** 工资项目列分面。 */
    public TableFacetResult itemsFacets(String readKey, String colFilters,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.items();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit, TABLE_ITEMS,
                PayrollTableSqlSupport.baseZonePredicates("i", params), params);
    }

    /** 计薪模板分页。 */
    public PageView<PayrollTemplateView> templates(String readKey, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry reg = registry.templates();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = templatePredicates(keyword, params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "t.id", TABLE_TEMPLATES,
                basePreds, params, "t.id" + ORDER_DESC, page, size);
        List<PayrollTemplateView> rows = TableFilterOrderSupport.orderedByIds(idPage.rows(),
                        idPage.rows().isEmpty() ? List.of() : templateMapper.selectBatchIds(idPage.rows()),
                        PayrollTemplateEntity::getId)
                .stream().map(PayrollMapping::templateView).toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 计薪模板列分面。 */
    public TableFacetResult templatesFacets(String readKey, String keyword, String colFilters,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.templates();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                TABLE_TEMPLATES, templatePredicates(keyword, params), params);
    }

    /** 工资发放批分页。 */
    public PageView<PayrollPayBatchRowView> payBatches(String readKey, String rawYear, String rawMonth,
            String rawStatus, String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry reg = registry.payBatches();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Map<String, Object> params = new LinkedHashMap<>();
        String fromSql = payBatchesFrom(params);
        List<String> basePreds = batchPredicates(rawYear, rawMonth, validPayStatus(rawStatus), params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, COL_BATCH_ID, fromSql,
                basePreds, params, COL_BATCH_ID + ORDER_DESC, page, size);
        List<PayrollPayBatchEntity> ordered = TableFilterOrderSupport.orderedByIds(idPage.rows(),
                idPage.rows().isEmpty() ? List.of() : payBatchMapper.selectBatchIds(idPage.rows()),
                PayrollPayBatchEntity::getId);
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), mapPayBatchRows(ordered));
    }

    /** 工资发放批列分面。 */
    public TableFacetResult payBatchesFacets(String readKey, String rawYear, String rawMonth,
            String rawStatus, String colFilters, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.payBatches();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Map<String, Object> params = new LinkedHashMap<>();
        String fromSql = payBatchesFrom(params);
        List<String> basePreds = batchPredicates(rawYear, rawMonth, validPayStatus(rawStatus), params);
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit, fromSql, basePreds, params);
    }

    /** 电子工资条批分页。 */
    public PageView<PayrollSlipBatchRowView> slipBatches(String readKey, String rawYear, String rawMonth,
            String rawStatus, String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry reg = registry.slipBatches();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Map<String, Object> params = new LinkedHashMap<>();
        String fromSql = slipBatchesFrom(params);
        List<String> basePreds = batchPredicates(rawYear, rawMonth, validSlipStatus(rawStatus), params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, COL_BATCH_ID, fromSql,
                basePreds, params, COL_BATCH_ID + ORDER_DESC, page, size);
        List<PayrollSlipBatchEntity> ordered = TableFilterOrderSupport.orderedByIds(idPage.rows(),
                idPage.rows().isEmpty() ? List.of() : slipBatchMapper.selectBatchIds(idPage.rows()),
                PayrollSlipBatchEntity::getId);
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), mapSlipBatchRows(ordered));
    }

    /** 电子工资条批列分面。 */
    public TableFacetResult slipBatchesFacets(String readKey, String rawYear, String rawMonth,
            String rawStatus, String colFilters, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.slipBatches();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Map<String, Object> params = new LinkedHashMap<>();
        String fromSql = slipBatchesFrom(params);
        List<String> basePreds = batchPredicates(rawYear, rawMonth, validSlipStatus(rawStatus), params);
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit, fromSql, basePreds, params);
    }

    /** 操作记录分页。 */
    public PageView<PayrollOpLogRowView> opLogs(String readKey, String rawModule,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry reg = registry.opLogs();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = opLogPredicates(rawModule, params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "l.id", TABLE_OP_LOGS,
                basePreds, params, "l.id" + ORDER_DESC, page, size);
        List<PayrollOpLogRowView> rows = TableFilterOrderSupport.orderedByIds(idPage.rows(),
                        idPage.rows().isEmpty() ? List.of() : opLogMapper.selectBatchIds(idPage.rows()),
                        PayrollOpLogEntity::getId)
                .stream().map(PayrollMapping::opLogRow).toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 操作记录列分面。 */
    public TableFacetResult opLogsFacets(String readKey, String rawModule, String colFilters,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.opLogs();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                TABLE_OP_LOGS, opLogPredicates(rawModule, params), params);
    }

    private List<String> templatePredicates(String keyword, Map<String, Object> params) {
        List<String> preds = PayrollTableSqlSupport.baseZonePredicates("t", params);
        PayrollTableSqlSupport.appendLike("t.name", keyword, "base_kw", preds, params);
        return preds;
    }

    private List<String> batchPredicates(String rawYear, String rawMonth, Integer status,
            Map<String, Object> params) {
        List<String> preds = PayrollTableSqlSupport.baseZonePredicates("b", params);
        PayrollTableSqlSupport.appendEq("b.stat_year", PayrollTableSqlSupport.intOrNull(rawYear),
                "base_year", preds, params);
        PayrollTableSqlSupport.appendEq("b.stat_month", PayrollTableSqlSupport.intOrNull(rawMonth),
                "base_month", preds, params);
        PayrollTableSqlSupport.appendEq("b.status", status, "base_status", preds, params);
        return preds;
    }

    private List<String> opLogPredicates(String rawModule, Map<String, Object> params) {
        List<String> preds = PayrollTableSqlSupport.baseZonePredicates("l", params);
        Integer mod = PayrollTableSqlSupport.intOrNull(rawModule);
        Integer valid = mod != null && PayrollOpModuleEnum.ofCode(mod) != null ? mod : null;
        PayrollTableSqlSupport.appendEq("l.module", valid, "base_module", preds, params);
        return preds;
    }

    private static String payBatchesFrom(Map<String, Object> params) {
        String zoneSql = PayrollTableSqlSupport.zoneConditionSql("p", params);
        return "hros_sal_pay_batch b LEFT JOIN (SELECT p.batch_id, COUNT(*) AS employee_count,"
                + " COALESCE(SUM(p.net_pay), 0) AS total_net FROM hros_sal_payslip p"
                + " WHERE p.deleted = false AND " + zoneSql + " GROUP BY p.batch_id) ps ON ps.batch_id = b.id";
    }

    private static String slipBatchesFrom(Map<String, Object> params) {
        String zoneSql = PayrollTableSqlSupport.zoneConditionSql("r", params);
        return "hros_sal_slip_batch b LEFT JOIN (SELECT r.batch_id,"
                + " SUM(CASE WHEN r.confirm_status = 1 THEN 1 ELSE 0 END) AS confirmed_count,"
                + " SUM(CASE WHEN r.confirm_status = 2 THEN 1 ELSE 0 END) AS disputed_count"
                + " FROM hros_sal_slip_row r WHERE r.deleted = false AND " + zoneSql
                + " GROUP BY r.batch_id) sr ON sr.batch_id = b.id";
    }

    private List<PayrollPayBatchRowView> mapPayBatchRows(List<PayrollPayBatchEntity> batches) {
        if (batches.isEmpty()) {
            return List.of();
        }
        List<Long> ids = batches.stream().map(PayrollPayBatchEntity::getId).toList();
        Map<Long, List<PayrollPayslipEntity>> byBatch = payslipMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollPayslipEntity>lambdaQuery()
                                .in(PayrollPayslipEntity::getBatchId, ids), PayrollPayslipEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollPayslipEntity::getBatchId));
        return batches.stream().map(b -> {
            List<PayrollPayslipEntity> slips = byBatch.getOrDefault(b.getId(), List.of());
            BigDecimal total = slips.stream().map(s -> s.getNetPay() == null ? BigDecimal.ZERO : s.getNetPay())
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            return PayrollPayMapping.payBatchRow(b, slips.size(), total);
        }).toList();
    }

    private List<PayrollSlipBatchRowView> mapSlipBatchRows(List<PayrollSlipBatchEntity> batches) {
        if (batches.isEmpty()) {
            return List.of();
        }
        List<Long> ids = batches.stream().map(PayrollSlipBatchEntity::getId).toList();
        Map<Long, List<PayrollSlipRowEntity>> byBatch = slipRowMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollSlipRowEntity>lambdaQuery()
                                .in(PayrollSlipRowEntity::getBatchId, ids), PayrollSlipRowEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollSlipRowEntity::getBatchId));
        return batches.stream().map(b -> {
            List<PayrollSlipRowEntity> rows = byBatch.getOrDefault(b.getId(), List.of());
            long confirmed = rows.stream().filter(r -> Integer.valueOf(
                    PayrollSlipConfirmStatusEnum.CONFIRMED.code()).equals(r.getConfirmStatus())).count();
            long disputed = rows.stream().filter(r -> Integer.valueOf(
                    PayrollSlipConfirmStatusEnum.DISPUTED.code()).equals(r.getConfirmStatus())).count();
            return PayrollSlipMapping.slipBatchRow(b, confirmed, disputed);
        }).toList();
    }

    private static Integer validPayStatus(String raw) {
        Integer code = PayrollTableSqlSupport.intOrNull(raw);
        return PayrollPayBatchStatusEnum.ofCode(code) == null ? null : code;
    }

    private static Integer validSlipStatus(String raw) {
        Integer code = PayrollTableSqlSupport.intOrNull(raw);
        return PayrollSlipBatchStatusEnum.ofCode(code) == null ? null : code;
    }
}
