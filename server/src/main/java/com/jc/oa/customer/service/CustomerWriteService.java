package com.jc.oa.customer.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.customer.CustomerConstants;
import com.jc.oa.customer.CustomerErrorCode;
import com.jc.oa.customer.dto.CustomerInvoiceView;
import com.jc.oa.customer.dto.CustomerView;
import com.jc.oa.customer.dto.CustomerSaveRequest;
import com.jc.oa.customer.entity.CusCustomerEntity;
import com.jc.oa.customer.entity.CusCustomerInvoiceEntity;
import com.jc.oa.customer.entity.CusCustomerLogEntity;
import com.jc.oa.customer.mapper.CusCustomerInvoiceMapper;
import com.jc.oa.customer.mapper.CusCustomerLogMapper;
import com.jc.oa.customer.mapper.CusCustomerMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.customer.mapping.CustomerMapping;
import com.jc.oa.customer.factory.CustomerFactory;
import org.springframework.util.CollectionUtils;
import java.util.stream.Collectors;

/**
 * 客户写服务 (契约 §2) —— 本仓自定义动作端点的业务实现, 校验语义逐条照前端 CustomerDrawer。
 *
 * <p>四件事:
 * ① 唯一性与开票行成组完整性 (服务端为权威, 前端同规则只为即时反馈);
 * ② 主档逐字段 diff 写 cus_customer_log (BR-CUS-5; 操作人 = session 主体,
 * 由 OaMetaObjectHandler 落 created_by, 请求体不接受 who);
 * ③ 开票子表整单覆盖 (BR-CUS-3; §2.6-7 主数据禁物理 DELETE → 逻辑删旧行 + 重插非空行);
 * ④ 客户对接人增量维护 (V295; 带 id 改名 + 未出现者逻辑删, 绝不整表换号, 不单独留痕)。</p>
 */
@Service
@RequiredArgsConstructor
public class CustomerWriteService {

    /** 留痕字段键 (英文; 中文标签由前端 FIELD_LABELS 负责; 键名单源 {@link CustomerConstants}) */
    private static final String[] LOG_KEYS = {
            CustomerConstants.NAME, CustomerConstants.CODE, CustomerConstants.SHORT,
            CustomerConstants.INDUSTRY, CustomerConstants.BIZ_OWNERS, CustomerConstants.CONTACT,
            CustomerConstants.PHONE, CustomerConstants.STATUS, CustomerConstants.NOTE};

    private final CusCustomerMapper customerMapper;
    private final CusCustomerInvoiceMapper invoiceMapper;
    private final CustomerContactWriteService contactWriteService;
    private final CusCustomerLogMapper logMapper;
    private final CustomerQueryService queryService;
    private final CustomerFactory factory;
    private final CustomerInvoiceFormatGuard invoiceFormatGuard;
    private final CustomerDeleteValidator deleteValidator;

    /** 新增 / 编辑合一: id 空 = 插入, 有值 = 更新 + 字段级留痕 */
    @Transactional
    public CustomerView save(CustomerSaveRequest req) {
        int status = CustomerMapping.statusCode(req.status());
        List<CustomerInvoiceView> invoices = safeInvoices(req.invoices());
        CusCustomerEntity current = loadOrNull(req.id());
        if (current != null) {
            deleteValidator.assertNotPendingDelete(current.getId());
        }
        // 商务负责人必填 (2026-10-28 口径收紧, 原 Q13=B 编辑可清空定案作废): 缺商务负责人=业务错误,
        // 商务离职交接 =「换成接手人」而非清空; 创建/编辑双侧同拦, 空名单/缺键都算「一位都没选」
        if (CustomerMapping.joinOwners(req.bizOwners()).isEmpty()) {
            throw CustomerErrorCode.BIZ_OWNER_REQUIRED.of();
        }
        assertInvoicesComplete(invoices, existingInvoices(current));
        assertNameAndCodeUnique(req.name(), req.code(), current);
        return current == null ? insert(req, status, invoices) : update(current, req, status, invoices);
    }

    /**
     * 停 / 启用切换 (BR-CUS-4: 无物理删除口, 已挂项目与 AR 不级联)。
     *
     * <p>status 传空 = 取反当前态 (契约 §2 的缺省语义); 本仓前端恒显式传目标态,
     * 因为取反在并发下结果不确定 —— 两条入口都保留, 服务端只认最终目标态。
     * 目标态与当前态一致时直接回读, 不追加留痕 (幂等重放)。</p>
     */
    @Transactional
    public CustomerView setStatus(String id, String status) {
        CusCustomerEntity current = require(id);
        deleteValidator.assertNotPendingDelete(current.getId());
        String from = CustomerMapping.statusText(current.getStatus());
        String target = OaTexts.firstNonBlank(status, opposite(from));
        if (from.equals(target)) {
            return queryService.rowOf(current.getId());
        }
        int code = CustomerMapping.statusCode(target);
        pushLog(current.getId(), CustomerConstants.LOG_STATUS, from, CustomerMapping.statusText(code));
        CusCustomerEntity patch = new CusCustomerEntity();
        patch.setId(current.getId());
        patch.setStatus(code);
        customerMapper.updateById(patch);
        return queryService.rowOf(current.getId());
    }

    /** 状态字面量取反 (仅服务 status 缺省语义) */
    private static String opposite(String status) {
        return CustomerMapping.TEXT_ON.equals(status) ? CustomerMapping.TEXT_OFF : CustomerMapping.TEXT_ON;
    }

    /** 客户不存在 / id 非数字 → CUS-0002 (详情页对已删档即此态) */
    private CusCustomerEntity require(String id) {
        return CustomerErrorCode.NOT_FOUND.require(loadOrNull(id));
    }

    private CustomerView insert(CustomerSaveRequest req, int status, List<CustomerInvoiceView> invoices) {
        CusCustomerEntity entity = new CusCustomerEntity();
        apply(entity, req, status);
        customerMapper.insert(entity);
        replaceInvoices(entity.getId(), invoices);
        contactWriteService.sync(entity.getId(), req.contacts());
        pushLog(entity.getId(), CustomerConstants.LOG_CREATE, EMPTY, OaTexts.text(req.name()));
        return queryService.rowOf(entity.getId());
    }

    private CustomerView update(CusCustomerEntity current, CustomerSaveRequest req, int status,
            List<CustomerInvoiceView> invoices) {
        CusCustomerEntity next = new CusCustomerEntity();
        apply(next, req, status);
        keepAbsentContact(next, current, req);
        logDiff(current.getId(), current, next);
        next.setId(current.getId());
        customerMapper.updateById(next);
        replaceInvoices(current.getId(), invoices);
        if (req.contacts() != null) {
            contactWriteService.sync(current.getId(), req.contacts());
        }
        return queryService.rowOf(current.getId());
    }

    /**
     * 0924-01 把「对接人 / 联系电话」整条离开表单, 但两列与存量值要留在行上 (原站语义明示
     * 「不在这里抹」)。前端从此不再发这两个键 —— 若照 apply 的归一口径写 "", 等于每编辑一次
     * 客户就悄悄清掉对接人, 是数据丢失而不是「不改」。
     *
     * <p>故更新路径上按 wire 层区分两种意图: <b>键缺省 (null) = 这次不改</b> (把库里现值搬过来,
     * logDiff 两侧同值自然不出留痕); <b>显式发 "" = 清空</b> (照旧落空串, 与 §apply 的
     * 「可空文本落 "" 才能真清空」不冲突)。新增路径没有存量可留, 恒走 apply 的 ""。</p>
     *
     * <p>bizOwners 是反例、不走这套: 空数组就是「一位都没选」, 保存按空清单落
     * (前端 CustomerDrawer 恒带当前名单, 见 customers.ts 的 CustomerDraft 注)。</p>
     */
    private static void keepAbsentContact(CusCustomerEntity next, CusCustomerEntity current, CustomerSaveRequest req) {
        if (req.contact() == null) {
            next.setContactName(current.getContactName());
        }
        if (req.phone() == null) {
            next.setContactPhone(current.getContactPhone());
        }
    }

    /**
     * 请求 → 实体 (前端键 → DB 列)。
     *
     * <p><b>可空文本一律落 ""、不落 null</b> —— 这是被 updateById 逼出来的口径:
     * MyBatis-Plus 默认 updateStrategy=NOT_NULL, SET 子句会跳过 null 字段,
     * 若把「用户清空备注/行业」归一成 null, 更新会静默不生效 (库里仍留旧值, 返回体骗不过前端)。
     * 写 "" 则任何字段都能清空; 读侧由 {@link CustomerMapping#text} 把 null/"" 一并归一为 "",
     * 两轨形状不受影响 (seed 的 remark 也本来就是 '')。</p>
     */
    private void apply(CusCustomerEntity entity, CustomerSaveRequest req, int status) {
        entity.setName(OaTexts.trim(req.name()));
        entity.setCode(OaTexts.trim(req.code()));
        entity.setShortName(OaTexts.trim(req.shortName()));
        entity.setIndustry(joinIndustry(req.industry()));
        // 名单落逗号串、兼容格落首位; bizOwner 恒由服务端派生 (客户端发的 bizOwner 键不参与,
        // 否则「数组与单值各说各话」会存出两套真相, 老读者读到谁全看谁碰巧先被读)
        entity.setBizOwners(CustomerMapping.joinOwners(req.bizOwners()));
        entity.setBizOwner(CustomerMapping.firstOwner(req.bizOwners()));
        entity.setContactName(OaTexts.trim(req.contact()));
        entity.setContactPhone(OaTexts.trim(req.phone()));
        entity.setRemark(OaTexts.trim(req.note()));
        entity.setStatus(status);
    }

    /**
     * 主档逐字段 diff → cus_customer_log。
     * 两侧都先过一遍读映射 (null/空串/简称回退归一), 避免「存 null 传 ""」造成假留痕。
     */
    private void logDiff(long customerId, CusCustomerEntity current, CusCustomerEntity next) {
        List<String> before = comparable(current);
        List<String> after = comparable(next);
        for (int i = 0; i < LOG_KEYS.length; i++) {
            if (!before.get(i).equals(after.get(i))) {
                pushLog(customerId, LOG_KEYS[i], before.get(i), after.get(i));
            }
        }
    }

    /** 参与留痕的 9 个字段, 顺序与 LOG_KEYS 严格一致 */
    private List<String> comparable(CusCustomerEntity c) {
        CustomerView row = CustomerFactory.toRow(c, List.of(), List.of());
        return List.of(row.name(), row.code(), row.shortName(), row.industry(),
                CustomerMapping.joinOwners(row.bizOwners()),
                row.contact(), row.phone(), row.status(), row.note());
    }

    private void pushLog(long customerId, String fieldKey, String from, String to) {
        CusCustomerLogEntity log = new CusCustomerLogEntity();
        log.setCustomerId(customerId);
        log.setFieldKey(fieldKey);
        log.setOldValue(from);
        log.setNewValue(to);
        logMapper.insert(log);
    }

    /** 开票行整单覆盖: 逻辑删全部旧行 (@TableLogic 自动转 UPDATE), 再插非空行 */
    private void replaceInvoices(long customerId, List<CustomerInvoiceView> invoices) {
        invoiceMapper.delete(Wrappers.<CusCustomerInvoiceEntity>lambdaQuery()
                .eq(CusCustomerInvoiceEntity::getCustomerId, customerId));
        for (CustomerInvoiceView row : invoices) {
            if (CustomerMapping.filled(row)) {
                invoiceMapper.insert(factory.invoice(customerId, row));
            }
        }
    }

    private List<CustomerInvoiceView> safeInvoices(List<CustomerInvoiceView> invoices) {
        return invoices == null ? List.of() : invoices;
    }

    /** 库里存量开票行 (新增无存量 → 空表); 供成组校验按 index 配对「未改动行」 */
    private List<CustomerInvoiceView> existingInvoices(CusCustomerEntity current) {
        return current == null ? List.of() : queryService.invoicesOf(current.getId());
    }

    /**
     * BR-CUS-3: 填了任一项则抬头 + 纳税人识别号齐全 (全空行保存时直接丢弃)。
     *
     * <p>已知坑 (AGENTS.md / 契约 §2): 存量行本身可能就不满足这条校验 (原站有「有抬头无税号」脏数据),
     * 所以与库里同一 index 上「一字未改」的行不复查 —— 否则编辑备注都会被 CUS-0003 挡住, 与原站行为不一致。
     * 新增无存量 → 全量复查。</p>
     *
     * <p>同一 loop 顺带走 CUS-0012 格式闸 (见 {@link CustomerInvoiceFormatGuard}), 防存量脏税号/账号卡死备注编辑。</p>
     */
    private void assertInvoicesComplete(List<CustomerInvoiceView> submitted, List<CustomerInvoiceView> existing) {
        for (int i = 0; i < submitted.size(); i++) {
            CustomerInvoiceView row = submitted.get(i);
            if (i < existing.size() && CustomerMapping.sameInvoice(existing.get(i), row)) {
                continue;
            }
            if (!CustomerMapping.filled(row)) {
                continue;
            }
            if (!OaTexts.hasText(row.title()) || !OaTexts.hasText(row.taxNo())) {
                throw CustomerErrorCode.INVOICE_INCOMPLETE.of();
            }
            if (!invoiceFormatGuard.ok(row)) {
                throw CustomerErrorCode.INVOICE_FORMAT.of();
            }
        }
    }

    /** BR-CUS-1/7: 名称与代号全局唯一 (更新排除自身; @TableLogic 自动排除已删档) */
    private void assertNameAndCodeUnique(String name, String code, CusCustomerEntity self) {
        var q = Wrappers.<CusCustomerEntity>lambdaQuery()
                .and(w -> w.eq(CusCustomerEntity::getName, OaTexts.trim(name))
                        .or().eq(CusCustomerEntity::getCode, OaTexts.trim(code)));
        if (self != null) {
            q.ne(CusCustomerEntity::getId, self.getId());
        }
        if (customerMapper.selectCount(q) > 0) {
            throw CustomerErrorCode.DUPLICATE.of();
        }
    }

    private CusCustomerEntity loadOrNull(String id) {
        if (!OaTexts.hasText(id)) {
            return null;
        }
        long pk;
        try {
            pk = Long.parseLong(OaTexts.trim(id));
        } catch (NumberFormatException e) {
            throw CustomerErrorCode.NOT_FOUND.of();
        }
        return customerMapper.selectById(pk);
    }

    /** 行业多选 → 库内逗号串 (空选/缺省落 ""); 留痕与读侧都以该串为唯一形状 */
    private static String joinIndustry(List<String> industries) {
        if (CollectionUtils.isEmpty(industries)) {
            return EMPTY;
        }
        return industries.stream()
                .map(OaTexts::trim)
                .filter(OaTexts::hasText)
                .collect(Collectors.joining(CustomerConstants.SEP_COMMA));
    }
}
