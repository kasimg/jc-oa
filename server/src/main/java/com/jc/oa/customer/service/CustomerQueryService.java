package com.jc.oa.customer.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.customer.dto.CustomerContactView;
import com.jc.oa.customer.dto.CustomerInvoiceView;
import com.jc.oa.customer.dto.CustomerRowView;
import com.jc.oa.customer.dto.CustomerView;
import com.jc.oa.customer.entity.CusCustomerContactEntity;
import com.jc.oa.customer.entity.CusCustomerEntity;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import com.jc.oa.customer.mapper.CusCustomerContactMapper;
import com.jc.oa.customer.mapper.CusCustomerInvoiceMapper;
import com.jc.oa.customer.mapper.CusCustomerMapper;
import com.jc.oa.customer.mapper.CustomerDeleteRefMapper;
import com.jc.oa.common.base.MasterDeleteSupport;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.CustomerErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.customer.mapping.CustomerMapping;
import com.jc.oa.customer.factory.CustomerFactory;

/**
 * 客户读服务 —— bootstrap tables.customers 的唯一生产者 (契约 §1)。
 *
 * <p>派生列 ar / projects (原「全站一次分组」只读他域 prj_project / fin_receivable 现算) 2026-11-07
 * 数据域清欠期② 拍板 Q13 删除: 前端 web/app 零消费 (列表/详情「关联项目 / 累计应收」由前端从
 * PROJECTS / RECEIVABLES 现算), 列表行包早已裁掉, 详情 View 与聚合 SQL 一并退役。</p>
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class CustomerQueryService {

    private final CusCustomerMapper customerMapper;
    private final CusCustomerInvoiceMapper invoiceMapper;
    private final CusCustomerContactMapper contactMapper;
    private final CustomerDeleteRefMapper deleteRefMapper;
    private final PointGate pointGate;
    private final RoleViewSource roleViews;

    /** bootstrap 用: 全量客户行, 创建时间倒序 + id 倒序稳定 (批次6.5 裁决: 业务单据表统一创建时间倒序) */
    public List<CustomerView> rows() {
        List<CusCustomerEntity> all = customerMapper.selectList(Wrappers.<CusCustomerEntity>lambdaQuery()
                .orderByDesc(CusCustomerEntity::getCreatedAt).orderByDesc(CusCustomerEntity::getId));
        if (all.isEmpty()) {
            return List.of();
        }
        Map<Long, List<CustomerInvoiceView>> invoices = invoicesByCustomer();
        Map<Long, List<CustomerContactView>> contacts = contactsByCustomer();
        Set<String> pending = pendingCustomerIds();
        List<CustomerView> rows = new ArrayList<>(all.size());
        for (CusCustomerEntity c : all) {
            rows.add(CustomerFactory.toRow(c, contacts.getOrDefault(c.getId(), List.of()),
                    invoices.getOrDefault(c.getId(), List.of()),
                    pending.contains(String.valueOf(c.getId()))));
        }
        return rows;
    }

    /** 读端点用: 列表行包 = rows() 同一查询的行 View 映射 (B2 样板批 Q-6, 砍 contact/phone 两键; projects/ar 已于 Q13 删除) */
    public List<CustomerRowView> listRows() {
        return CustomerRowView.ofAll(rows());
    }

    /**
     * 老读口 GET /api/customers 同源收口 (ADR 0027 工单 03):
     * 持有 customer.tab.all 返回全量; 仅持 customer.tab.biz 返回本人负责商务的客户; 两签均无返回空集。
     */
    public List<CustomerRowView> listRowsForCurrent() {
        if (pointGate.holds(CustomerConstants.CUSTOMER_TAB_ALL_POINT)) {
            return listRows();
        }
        if (pointGate.holds(CustomerConstants.CUSTOMER_TAB_BIZ_POINT)) {
            String nick = roleViews.current().nickname();
            if (!OaTexts.hasText(nick)) {
                return List.of();
            }
            return listRows().stream().filter(r -> bizMatches(r, nick)).toList();
        }
        return List.of();
    }

    /**
     * 客户页签行集 (GET /api/customerTabs?tab=biz|all):
     * 值域闸 CUS-0019 + 点闸 CUS-0020 (服务内判点 act:customer.tab.&lt;签&gt;) + 按签裁行。
     */
    public List<CustomerRowView> tabRows(String tab) {
        String key = tabKey(tab);
        if (!pointGate.holds(String.format(CustomerConstants.FMT_TAB_POINT, key))) {
            throw CustomerErrorCode.TAB_FORBIDDEN.of();
        }
        List<CustomerRowView> all = listRows();
        if (CustomerConstants.TAB_ALL.equals(key)) {
            return all;
        }
        String nick = roleViews.current().nickname();
        if (!OaTexts.hasText(nick)) {
            return List.of();
        }
        return all.stream().filter(r -> bizMatches(r, nick)).toList();
    }

    private static boolean bizMatches(CustomerRowView r, String nick) {
        return (r.bizOwners() != null && r.bizOwners().contains(nick)) || nick.equals(r.bizOwner());
    }

    private static String tabKey(String tab) {
        String value = OaTexts.blankToNull(OaTexts.trim(tab));
        if (value == null || !CustomerConstants.TABS.contains(value)) {
            throw CustomerErrorCode.TAB_INVALID.of();
        }
        return value;
    }

    /** 写端点返回体: 与 rows 同一套映射, 单行版 */
    public CustomerView rowOf(long id) {
        CusCustomerEntity c = customerMapper.selectById(id);
        if (c == null) {
            return null;
        }
        boolean pending = deleteRefMapper.existsPending(MasterDeleteSupport.FORM_TYPE,
                MasterDeleteSupport.probe(MasterDeleteSupport.TARGET_CUSTOMER, String.valueOf(id)));
        return CustomerFactory.toRow(c, contactsOf(id), invoicesOf(id), pending);
    }

    /** 单客户的对接人行 (按 id 升序; 写端点回读 / 列表行同源) */
    public List<CustomerContactView> contactsOf(long customerId) {
        return contactsOfRaw(customerId).stream().map(CustomerQueryService::contactView).toList();
    }

    /** 对接人子表原文 (按 id 升序); 写服务用它做「带 id 改名 / 未出现者逻辑删」的增量维护 */
    public List<CusCustomerContactEntity> contactsOfRaw(long customerId) {
        return contactMapper.selectList(Wrappers.<CusCustomerContactEntity>lambdaQuery()
                .eq(CusCustomerContactEntity::getCustomerId, customerId)
                .orderByAsc(CusCustomerContactEntity::getId));
    }

    /** 审批在途删除的客户 id 集 (form_type=2130 status=1 且目标类型=customer) */
    private Set<String> pendingCustomerIds() {
        Set<String> ids = new HashSet<>();
        for (String ext : deleteRefMapper.pendingExts(MasterDeleteSupport.FORM_TYPE)) {
            if (MasterDeleteSupport.TARGET_CUSTOMER.equals(MasterDeleteSupport.targetTypeOf(ext))) {
                String id = MasterDeleteSupport.targetIdOf(ext);
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    /** 单客户的开票行 (按 id 升序, 首条即默认抬头); 写服务用它做「未改动行」配对 */
    public List<CustomerInvoiceView> invoicesOf(long customerId) {
        return invoicesOfRaw(customerId).stream().map(CustomerMapping::invoiceRow).toList();
    }

    /** 开票子表一次取全, 按客户分组 (全局 ORDER BY id → 组内首条即默认抬头) */
    private Map<Long, List<CustomerInvoiceView>> invoicesByCustomer() {
        Map<Long, List<CustomerInvoiceView>> grouped = new LinkedHashMap<>();
        for (CusCustomerInvoiceEntity e : invoiceMapper.selectList(
                Wrappers.<CusCustomerInvoiceEntity>lambdaQuery().orderByAsc(CusCustomerInvoiceEntity::getId))) {
            grouped.computeIfAbsent(e.getCustomerId(), k -> new ArrayList<>()).add(CustomerMapping.invoiceRow(e));
        }
        return grouped;
    }

    /** 对接人子表一次取全, 按客户分组 (全局 ORDER BY id → 组内即保存顺序) */
    private Map<Long, List<CustomerContactView>> contactsByCustomer() {
        Map<Long, List<CustomerContactView>> grouped = new LinkedHashMap<>();
        for (CusCustomerContactEntity e : contactMapper.selectList(
                Wrappers.<CusCustomerContactEntity>lambdaQuery().orderByAsc(CusCustomerContactEntity::getId))) {
            grouped.computeIfAbsent(e.getCustomerId(), k -> new ArrayList<>()).add(contactView(e));
        }
        return grouped;
    }

    private static CustomerContactView contactView(CusCustomerContactEntity e) {
        return new CustomerContactView(String.valueOf(e.getId()), OaTexts.text(e.getName()));
    }

    private List<CusCustomerInvoiceEntity> invoicesOfRaw(long customerId) {
        return invoiceMapper.selectList(Wrappers.<CusCustomerInvoiceEntity>lambdaQuery()
                .eq(CusCustomerInvoiceEntity::getCustomerId, customerId)
                .orderByAsc(CusCustomerInvoiceEntity::getId));
    }
}
