package com.jc.oa.customer.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.customer.dto.CustomerSaveRequest.Contact;
import com.jc.oa.customer.entity.CusCustomerContactEntity;
import com.jc.oa.customer.factory.CustomerFactory;
import com.jc.oa.customer.mapper.CusCustomerContactMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户对接人增量维护 (V295, 方案 D4) —— 从 CustomerWriteService 拆出 (300 行上限倒逼, 不是多造层)。
 *
 * <p>绝不整表 delete+insert 换号 —— 项目侧存 id 引用本表行。名单给了即整单口径:
 * 现存未出现者逻辑删; 有 id 且属于本客户的在册行按 id 改名; 无 id 的新增;
 * 别家 / 已删 / 非数字 id 一律忽略 (不搬移、不复活, 也不新增)。不单独留痕。</p>
 */
@Service
@RequiredArgsConstructor
public class CustomerContactWriteService {

    private final CusCustomerContactMapper contactMapper;
    private final CustomerQueryService queryService;
    private final CustomerFactory factory;

    /** 新建路径 contacts 为 null 视同空名单; 编辑路径 null 由调用方拦在「这次不改」 */
    @Transactional
    public void sync(long customerId, List<Contact> contacts) {
        List<Contact> wanted = normalizedContacts(contacts);
        List<CusCustomerContactEntity> existing = queryService.contactsOfRaw(customerId);
        Map<Long, CusCustomerContactEntity> byId = new LinkedHashMap<>();
        for (CusCustomerContactEntity row : existing) {
            byId.put(row.getId(), row);
        }
        Set<Long> kept = keptIds(wanted, byId);
        for (CusCustomerContactEntity row : existing) {
            if (!kept.contains(row.getId())) {
                contactMapper.deleteById(row.getId());
            }
        }
        for (Contact row : wanted) {
            if (!OaTexts.hasText(row.id())) {
                insertContact(customerId, row.name());
                continue;
            }
            Long id = parseId(row.id());
            if (id != null && byId.containsKey(id)) {
                renameContact(byId.get(id), row.name());
            }
        }
    }

    /** 名单归一: trim、丢空名、同名去重保序 (first-wins; 部分唯一索引兜底) */
    private static List<Contact> normalizedContacts(List<Contact> contacts) {
        if (contacts == null) {
            return List.of();
        }
        List<Contact> kept = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (Contact row : contacts) {
            String name = OaTexts.trim(row == null ? null : row.name());
            if (OaTexts.hasText(name) && names.add(name)) {
                kept.add(new Contact(row.id(), name));
            }
        }
        return kept;
    }

    /** 提交名单里属于本客户在册行的 id 集 (未出现者随后逻辑删; 别家 / 已删 id 不算) */
    private static Set<Long> keptIds(List<Contact> wanted, Map<Long, CusCustomerContactEntity> byId) {
        Set<Long> kept = new HashSet<>();
        for (Contact row : wanted) {
            Long id = parseId(row.id());
            if (id != null && byId.containsKey(id)) {
                kept.add(id);
            }
        }
        return kept;
    }

    /** 数字 id; 空串 = 无 id (新增), 非数字视为无效引用 (调用方按忽略处理) */
    private static Long parseId(String raw) {
        return OaTexts.hasText(raw) ? OaTexts.longOr(OaTexts.trim(raw), null) : null;
    }

    private void insertContact(long customerId, String name) {
        contactMapper.insert(factory.contact(customerId, name));
    }

    /** 按 id 改名 (同名不发 UPDATE; 不换号) */
    private void renameContact(CusCustomerContactEntity hit, String name) {
        if (name.equals(hit.getName())) {
            return;
        }
        CusCustomerContactEntity patch = new CusCustomerContactEntity();
        patch.setId(hit.getId());
        patch.setName(name);
        contactMapper.updateById(patch);
    }
}