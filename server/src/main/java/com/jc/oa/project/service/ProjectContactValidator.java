package com.jc.oa.project.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectErrorCode;
import com.jc.oa.project.mapper.PrjCustomerRefMapper;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/**
 * 项目客户对接人归属闸 (PRJ-0039; 红线 I-24 多行规则外置): 项目只能挂<b>所属客户名下</b>的
 * 在册对接人 —— 前端按客户过滤候选之外的服务端那一半, 直调携带别家/已删 id 一律拒。
 *
 * <p>名单由调用方先经
 * {@link com.jc.oa.project.mapping.ProjectMapping#normalizeExternal(java.util.List)} 归一
 * (trim / 丢空 / 去重保序), 本类只判 id 能否解析与是否属该客户; 空名单恒放行 (0 条合法)。</p>
 */
@Component
@RequiredArgsConstructor
public class ProjectContactValidator {

    private final PrjCustomerRefMapper customerRefs;

    /** customerId == null 而名单非空 → 拒; 任一 id 解析失败或不属该客户 → PRJ-0039 */
    public void assertInCustomer(List<String> ids, Long customerId) {
        if (CollectionUtils.isEmpty(ids)) {
            return;
        }
        Set<Long> allowed = allowedFor(customerId);
        for (String id : ids) {
            requireAllowed(id, allowed);
        }
    }

    /** 该客户名下未删对接人 id 集; 客户未识别（null）而名单非空即拒 */
    private Set<Long> allowedFor(Long customerId) {
        if (customerId == null) {
            throw ProjectErrorCode.CONTACTS_OUTSIDE.of();
        }
        Set<Long> allowed = new HashSet<>();
        for (PrjCustomerRefMapper.CustomerContactRef row : customerRefs.customerContacts()) {
            if (customerId.equals(row.customerId()) && row.id() != null) {
                allowed.add(row.id());
            }
        }
        return allowed;
    }

    /** id 解析失败或不在该客户名单 → PRJ-0039 */
    private static void requireAllowed(String id, Set<Long> allowed) {
        Long parsed = OaTexts.longOr(OaTexts.trim(id), null);
        if (parsed == null || !allowed.contains(parsed)) {
            throw ProjectErrorCode.CONTACTS_OUTSIDE.of();
        }
    }
}