package com.jc.oa.ar.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.entity.FinArDunningEntity;
import com.jc.oa.ar.entity.FinArLogEntity;
import com.jc.oa.ar.entity.FinCustMapEntity;
import com.jc.oa.ar.entity.FinInvoiceEntity;
import com.jc.oa.ar.entity.FinReceivableEntity;
import com.jc.oa.ar.mapper.ArRefMapper;
import com.jc.oa.ar.mapper.FinArDunningMapper;
import com.jc.oa.ar.mapper.FinArLogMapper;
import com.jc.oa.ar.mapper.FinCustMapMapper;
import com.jc.oa.ar.mapper.FinInvoiceMapper;
import com.jc.oa.ar.mapper.FinReceivableMapper;
import com.jc.oa.ar.ArErrorCode;
import com.jc.oa.ar.dto.ArCustMapView;
import com.jc.oa.ar.dto.ArDunLogView;
import com.jc.oa.ar.dto.ArFileView;
import com.jc.oa.ar.dto.ArInvoiceExtrasView;
import com.jc.oa.ar.dto.ArInvoiceView;
import com.jc.oa.ar.dto.ArLogView;
import com.jc.oa.ar.dto.ArReceivableRowView;
import com.jc.oa.ar.dto.ArReceivableView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.ar.mapping.ArInvoiceViewMapping;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.project.service.ProjectNoQuery;

/**
 * AR 读服务 —— receivables / invoices / custMap 三键的唯一生产者 (契约 §1; B5 起读端点
 * GET /api/<键> 与聚合 contributor 两口一源)。
 *
 * <p>组装规则 (严格照契约 §1 表格): receivables 按创建时间倒序 + id 倒序稳定、id=code 直出、
 * customer=String.valueOf(客户 id) (D-cust 口径, 与 mock 'C101' 的差异是既定预期)、
 * customerShort=客户简称 (Q-C 显示格, 悬空回空串)、proj=项目 code 反查、state 三态中文、
 * due/gotAt DATE→yyyy-MM-dd 空→""、dunning=催收明细计数、logs 时间正序、dunLogs 正序、
 * settleFiles 走 sys_field_data (§5-C1)。invoices 按 date DESC,no DESC; custMap 按 id ASC。
 * 读端点 receivables 行包映射见 {@link #listRows()} (B5 Q-6, 砍 4 零消费死键)。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class ArQueryService {

    private final FinReceivableMapper receivableMapper;
    private final FinInvoiceMapper invoiceMapper;
    private final FinArLogMapper logMapper;
    private final FinArDunningMapper dunningMapper;
    private final FinCustMapMapper custMapMapper;
    private final ArRefMapper refMapper;
    private final ProjectNoQuery projectNoQuery;
    private final ArInvoiceDetailSupport invoiceDetailSupport;
    private final PointGate pointGate;

    // ---------- 键 1: receivables ----------

    /** 聚合/端点共用: 全量应收聚合行 (注解 View 直出, FA2 面 2), 创建时间倒序 + id 倒序稳定 (批次6.5 裁决) */
    public List<ArReceivableView> receivables() {
        List<FinReceivableEntity> rows = receivableMapper.selectList(Wrappers.<FinReceivableEntity>lambdaQuery()
                .orderByDesc(FinReceivableEntity::getCreatedAt).orderByDesc(FinReceivableEntity::getId));
        if (rows.isEmpty()) {
            return new ArrayList<>();
        }
        Refs refs = loadRefs();
        View v = loadView(rows.stream().map(FinReceivableEntity::getId).toList());
        return rows.stream().map(r -> rowOf(r, v, refs)).collect(Collectors.toList());
    }

    /** 读端点用: 列表行包 = receivables() 同一查询的行 View 映射 (B5 Q-6, 砍 remark/logs/dunLogs/settleFiles) */
    public List<ArReceivableRowView> listRows() {
        return ArReceivableRowView.ofAll(receivables());
    }

    /** 写端点返回体: 与 receivables 同一套映射, 单行版 (前端「重注该行」用)。
     * 行不在原空 Map 分支不可达 (调用方均 insert 后回读或 requireRow 先拦), record 化后
     */
    public ArReceivableView rowOf(long id) {
        FinReceivableEntity row = ArErrorCode.NOT_FOUND.require(receivableMapper.selectById(id));
        return rowOf(row, loadView(List.of(id)), loadRefs());
    }

    /** 批量单行视图 (批量确认回款回读; 一次装载, 保持入参顺序) */
    public List<ArReceivableView> rowsOf(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, FinReceivableEntity> byId = new LinkedHashMap<>();
        for (FinReceivableEntity row : receivableMapper.selectBatchIds(ids)) {
            byId.put(row.getId(), row);
        }
        List<FinReceivableEntity> ordered = new ArrayList<>();
        for (Long id : ids) {
            FinReceivableEntity row = byId.get(id);
            if (row != null) {
                ordered.add(row);
            }
        }
        Refs refs = loadRefs();
        View v = loadView(ordered.stream().map(FinReceivableEntity::getId).toList());
        return ordered.stream().map(r -> rowOf(r, v, refs)).collect(Collectors.toList());
    }

    /** 按单号取主档 (缺/非法 → AR-0001), 写服务共用入口 */
    public FinReceivableEntity requireRow(String code) {
        return ArErrorCode.NOT_FOUND.require(!OaTexts.hasText(code) ? null
                : receivableMapper.selectOne(Wrappers.<FinReceivableEntity>lambdaQuery()
                        .eq(FinReceivableEntity::getCode, OaTexts.trim(code)).last(OaConstants.SQL_LIMIT_ONE)));
    }

    // ---------- 键 2: invoices ----------

    /** 聚合/端点共用: 全量发票行 (注解 View 直出, FA2 面 2), date DESC + no DESC (明细页最新在上) */
    public List<ArInvoiceView> invoices() {
        List<FinInvoiceEntity> rows = invoiceMapper.selectList(Wrappers.<FinInvoiceEntity>lambdaQuery()
                .orderByDesc(FinInvoiceEntity::getIssuedOn).orderByDesc(FinInvoiceEntity::getInvoiceNo));
        Refs refs = loadRefs();
        ArInvoiceExtrasView extras = invoiceDetailSupport.load(rows);
        return rows.stream().map(r -> invoiceViewOf(r, refs, extras)).collect(Collectors.toList());
    }

    /** 单票组装 (invoice-launch/更正/关联返回体用); 行不在同 rowOf(long) 改 fail-fast */
    public ArInvoiceView invoiceRowOf(long id) {
        FinInvoiceEntity row = ArErrorCode.NOT_FOUND.require(invoiceMapper.selectById(id));
        ArInvoiceExtrasView extras = invoiceDetailSupport.load(List.of(row));
        return invoiceViewOf(row, loadRefs(), extras);
    }

    // ---------- 键 3: custMap ----------

    /** 聚合/端点共用: 全量映射行, id ASC; 行 = {pdf, cust, customerShort} (B5 起直发 record) */
    public List<ArCustMapView> custMap() {
        Refs refs = loadRefs();
        return custMapMapper.selectList(Wrappers.<FinCustMapEntity>lambdaQuery()
                        .orderByAsc(FinCustMapEntity::getId))
                .stream().map(m -> mapRowOf(m, refs)).collect(Collectors.toList());
    }

    /** 读端点用: 客户名称映射显式权限点控制 (ADR 0027 工单 03); 无点返回空集 */
    public List<ArCustMapView> custMapForCurrent() {
        if (!pointGate.holds(ArConstants.CUSTOMER_MAP_VIEW_POINT)) {
            return List.of();
        }
        return custMap();
    }

    /** 单条映射组装 (custmap-add/update 返回体用); 行不在同 rowOf(long) 改 fail-fast */
    public ArCustMapView mapRowOf(long id) {
        FinCustMapEntity row = ArErrorCode.NOT_FOUND.require(custMapMapper.selectById(id));
        return mapRowOf(row, loadRefs());
    }

    // ---------- 内部件 ----------

    /** 单行应收聚合 (契约 §1 逐键; 私有视图闭包供 rows/rowOf 共用) */
    private ArReceivableView rowOf(FinReceivableEntity r, View v, Refs refs) {
        return new ArReceivableView(OaTexts.text(r.getCode()),
                r.getCustomerId() == null ? EMPTY : refs.customers.getOrDefault(r.getCustomerId(), EMPTY),
                refs.custShorts.getOrDefault(r.getCustomerId(), EMPTY),
                r.getProjectId() == null ? EMPTY : refs.projs.getOrDefault(r.getProjectId(), EMPTY),
                ArMapping.moneyOut(r.getAmount()), ArMapping.stateText(r.getStatus()),
                ArMapping.date(r.getDueOn()), ArMapping.date(r.getReceivedOn()),
                OaTexts.text(r.getInvoiceNo()), v.dunningCount.getOrDefault(r.getId(), 0),
                OaTexts.text(r.getRemark()),
                v.logs.getOrDefault(r.getId(), new ArrayList<>()),
                v.dunLogs.getOrDefault(r.getId(), new ArrayList<>()),
                v.settleFiles.getOrDefault(r.getId(), new ArrayList<>()));
    }

    /** 单行发票 (契约 §1 逐键 + ticket 04 票面/关联/来源/收款差异; 附加面由 detailSupport 批量装载) */
    private ArInvoiceView invoiceViewOf(FinInvoiceEntity r, Refs refs, ArInvoiceExtrasView extras) {
        String customer;
        String customerShort = EMPTY;
        if (r.getDirection() != null && r.getDirection() == 2) {
            // 进项: customer = 供应商编号 "S-0001" (D-sup 口径, 编号窗口 project 域单源)
            customer = projectNoQuery.supNo(r.getSupplierId());
        } else {
            customer = r.getCustomerId() == null ? EMPTY : refs.customers.getOrDefault(r.getCustomerId(), EMPTY);
            customerShort = refs.custShorts.getOrDefault(r.getCustomerId(), EMPTY);
        }
        String proj = r.getProjectId() == null ? EMPTY : refs.projs.getOrDefault(r.getProjectId(), EMPTY);
        return ArInvoiceViewMapping.view(r, customer, customerShort, proj, extras);
    }

    /** 单条映射 {pdf, cust, customerShort} */
    private ArCustMapView mapRowOf(FinCustMapEntity m, Refs refs) {
        return new ArCustMapView(OaTexts.text(m.getPdfName()),
                m.getCustomerId() == null ? EMPTY : refs.customers.getOrDefault(m.getCustomerId(), EMPTY),
                refs.custShorts.getOrDefault(m.getCustomerId(), EMPTY));
    }

    /** 反查索引一次装载 (全量跑批不 N+1); 客户编号 = String.valueOf(id) (D-cust §5-B id 口径) */
    private Refs loadRefs() {
        Map<Long, String> customers = new LinkedHashMap<>();
        for (Long cid : refMapper.customers()) {
            if (cid != null) {
                customers.putIfAbsent(cid, String.valueOf(cid));
            }
        }
        Map<Long, String> custShorts = new LinkedHashMap<>();
        for (ArRefMapper.CustShortRef row : refMapper.customerShorts()) {
            if (row.id() != null && row.shortName() != null && !row.shortName().isBlank()) {
                custShorts.putIfAbsent(row.id(), row.shortName());
            }
        }
        Map<Long, String> projs = new LinkedHashMap<>();
        for (ArRefMapper.PrjCodeRef row : refMapper.codeIndex()) {
            if (row.pid() != null && row.pcode() != null) {
                projs.putIfAbsent(row.pid(), row.pcode());
            }
        }
        return new Refs(customers, custShorts, projs);
    }

    /** 应收行的嵌套一次装载 (logs 正序 / dunLogs 正序+计数 / settleFiles) */
    private View loadView(List<Long> ids) {
        Map<Long, List<ArLogView>> logs = new LinkedHashMap<>();
        for (FinArLogEntity log : logMapper.selectList(Wrappers.<FinArLogEntity>lambdaQuery()
                .in(FinArLogEntity::getReceivableId, ids).orderByAsc(FinArLogEntity::getId))) {
            logs.computeIfAbsent(log.getReceivableId(), k -> new ArrayList<>())
                    .add(new ArLogView(ArMapping.dateTime(log.getCreatedAt()),
                            OaTexts.text(log.getOperatorName()), OaTexts.text(log.getDetail())));
        }
        Map<Long, List<ArDunLogView>> dunLogs = new LinkedHashMap<>();
        Map<Long, Integer> dunningCount = new LinkedHashMap<>();
        for (FinArDunningEntity d : dunningMapper.selectList(Wrappers.<FinArDunningEntity>lambdaQuery()
                .in(FinArDunningEntity::getReceivableId, ids).orderByAsc(FinArDunningEntity::getId))) {
            dunLogs.computeIfAbsent(d.getReceivableId(), k -> new ArrayList<>())
                    .add(new ArDunLogView(ArMapping.dateTime(d.getCreatedAt()),
                            OaTexts.text(d.getOperatorName()), ArMapping.methodText(d.getMethod()),
                            OaTexts.text(d.getContent())));
            dunningCount.merge(d.getReceivableId(), 1, Integer::sum);
        }
        Map<Long, List<ArFileView>> settleFiles = new LinkedHashMap<>();
        for (ArRefMapper.CarrierRef row : refMapper.loadAll()) {
            if (row.bid() == null) {
                continue;
            }
            List<ArFileView> files = new ArrayList<>();
            for (Object item : ArMapping.parseFiles(row.data())) {
                if (item instanceof Map<?, ?> m) {
                    files.add(ArMapping.file(OaTexts.textOrNull(m.get(ArConstants.FILE_ID)),
                            OaTexts.text(m.get(ArConstants.FILE_NAME)),
                            ArMapping.num(m.get(ArConstants.FILE_SIZE)), OaTexts.text(m.get(ArConstants.FILE_AT)),
                            OaTexts.text(m.get(ArConstants.FILE_PATH))));
                }
            }
            settleFiles.put(row.bid(), files);
        }
        return new View(logs, dunLogs, dunningCount, settleFiles);
    }

    /** 一次装载结果 (logs/dunLogs=settleId→正序留痕, dunningCount=settleId→次数, settleFiles=settleId→附件)。
     */
    private static final class View {
        final Map<Long, List<ArLogView>> logs;
        final Map<Long, List<ArDunLogView>> dunLogs;
        final Map<Long, Integer> dunningCount;
        final Map<Long, List<ArFileView>> settleFiles;

        private View(Map<Long, List<ArLogView>> logs, Map<Long, List<ArDunLogView>> dunLogs,
                Map<Long, Integer> dunningCount, Map<Long, List<ArFileView>> settleFiles) {
            this.logs = logs;
            this.dunLogs = dunLogs;
            this.dunningCount = dunningCount;
            this.settleFiles = settleFiles;
        }
    }

    /** 反查索引 (customers/projs = id→编号字符串, custShorts = id→显示简称); 字段直取 ——
     *  不用 record: accessor 返回 Map 会被 ⑦ 出参钉当新增违规拦 (FreezingArchRule 只冻存量) */
    private static final class Refs {
        final Map<Long, String> customers;
        final Map<Long, String> custShorts;
        final Map<Long, String> projs;

        private Refs(Map<Long, String> customers, Map<Long, String> custShorts, Map<Long, String> projs) {
            this.customers = customers;
            this.custShorts = custShorts;
            this.projs = projs;
        }
    }
}
