package com.jc.oa.supplier.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.SupplierField;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import com.jc.oa.common.base.OaTexts;

/**
 * 联系人逐字段 diff (EP1 2026-10-16; checkstyle 300 行上限倒逼出 SupplierDiffService 的纯静态拆分件)。
 * 身份键 = phone —— 提交快照 Contact 无 id、库 id 在确认时删了重插全换新, rewriteContacts 本就按
 * phone 对位门户账号。行形状三规则: ① 新增 = 每人一行汇总 (from "—"); ② 删除 = 同一汇总行 (to "—");
 * ③ 修改 = 每字段一行 (label「联系人 · 姓名 · 字段」), 字段集 = 姓名/职务/邮箱/微信/角色 ——
 * phone 是身份键不比内容 (换号 = 删 + 增两行), main 不参与 (后端以 role 归一)。
 * 旧「N 位」条数行废除; 存量单 fields 已落库不回填, 本规则只对新提交的单生效。
 */
public final class SupplierContactDiffSupport {

    /** 修改可逐字段对比的五项 (k = 读侧行 map 键, label = diff label 第三段) */
    private static final List<String[]> FIELDS = List.of(
            new String[] {SupplierConstants.NAME, SupplierConstants.CONTACT_FIELD_NAME},
            new String[] {SupplierConstants.TITLE, SupplierConstants.CONTACT_FIELD_TITLE},
            new String[] {SupplierConstants.EMAIL, SupplierConstants.CONTACT_FIELD_EMAIL},
            new String[] {SupplierConstants.WECHAT, SupplierConstants.CONTACT_FIELD_WECHAT},
            new String[] {SupplierConstants.ROLE, SupplierConstants.CONTACT_FIELD_ROLE});

    private SupplierContactDiffSupport() {
    }

    /** out 追加联系人行: 提交序走增/改, 库序收尾删 (提交里没再出现的 phone) */
    public static void diff(List<SupplierProfileRequest.Contact> contacts, Object currentContacts,
            List<SupplierField> out) {
        Map<String, Map<?, ?>> oldByPhone = new LinkedHashMap<>();
        if (currentContacts instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    oldByPhone.put(OaTexts.textOrNull(m.get(SupplierConstants.PHONE)), m);
                }
            }
        }
        Set<String> seen = new HashSet<>();
        for (SupplierProfileRequest.Contact c : contacts) {
            String phone = OaTexts.textOrNull(c.phone());
            seen.add(phone);
            Map<?, ?> old = oldByPhone.get(phone);
            if (old == null) {
                out.add(new SupplierField(key(phone), label(c.name()), OaConstants.DASH, summary(
                        c.name(), c.phone(), c.title(), roleOf(c))));
                continue;
            }
            fieldRows(out, phone, c, old);
        }
        for (Map.Entry<String, Map<?, ?>> e : oldByPhone.entrySet()) {
            if (!seen.contains(e.getKey())) {
                Map<?, ?> old = e.getValue();
                out.add(new SupplierField(key(e.getKey()), label(OaTexts.textOrNull(old.get(SupplierConstants.NAME))),
                        summary(OaTexts.textOrNull(old.get(SupplierConstants.NAME)), OaTexts.textOrNull(old.get(SupplierConstants.PHONE)),
                                OaTexts.textOrNull(old.get(SupplierConstants.TITLE)), OaTexts.textOrNull(old.get(SupplierConstants.ROLE))),
                        OaConstants.DASH));
            }
        }
    }

    /** 同号逐字段五项对比 (label 用新名 —— 行指「这个人改动后的样子」) */
    private static void fieldRows(List<SupplierField> out, String phone,
            SupplierProfileRequest.Contact c, Map<?, ?> old) {
        for (String[] field : FIELDS) {
            String key = field[0];
            String from = OaTexts.textOrNull(old.get(key));
            String to = SupplierConstants.ROLE.equals(key) ? roleOf(c) : pValue(c, key);
            String f = SupplierMapping.dashIfBlank(from);
            String t = SupplierMapping.dashIfBlank(to);
            if (!f.equals(t)) {
                out.add(new SupplierField(key(phone) + SupplierConstants.SEP_DOT_PLAIN + key,
                        String.format(SupplierConstants.CONTACT_FIELD_LABEL_FMT,
                                SupplierMapping.dashIfBlank(c.name()), field[1]), f, t));
            }
        }
    }

    /** 汇总值「姓名 手机号 · 职务 · 角色」: 职务空缺省, role 归一后恒出 (增/删两向共用) */
    private static String summary(String name, String phone, String title, String role) {
        List<String> parts = new ArrayList<>();
        parts.add(String.format(SupplierConstants.CONTACT_WHO_FMT, name, phone));
        if (!blank(title)) {
            parts.add(title);
        }
        parts.add(role);
        return String.join(SupplierConstants.SEP_MIDDOT, parts);
    }

    /** 提交侧角色归一 (值域外一律普通, 照 rewriteContacts 落库口径) */
    private static String roleOf(SupplierProfileRequest.Contact c) {
        return SupplierMapping.roleText(SupplierMapping.roleValue(c.role()));
    }

    private static String pValue(SupplierProfileRequest.Contact c, String key) {
        return switch (key) {
            case SupplierConstants.NAME -> c.name();
            case SupplierConstants.TITLE -> c.title();
            case SupplierConstants.EMAIL -> c.email();
            case SupplierConstants.WECHAT -> c.wechat();
            default -> null;
        };
    }

    private static String label(String name) {
        return String.format(SupplierConstants.CONTACT_LABEL_FMT, SupplierMapping.dashIfBlank(name));
    }

    private static String key(String phone) {
        return SupplierConstants.CONTACTS + SupplierConstants.SEP_DOT_PLAIN + phone;
    }

    private static boolean blank(String value) {
        return !OaTexts.hasText(value);
    }
}
