package com.jc.oa.supplier.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper.SharedAccountRef;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.SupplierField;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 多收款账户 diff 与商务审核警示 (沿用 {@link SupplierContactDiffSupport} 模式):
 * 优先按稳定数据库 id 对位，存量无 id 工单按规范化账号兜底对位。
 */
public final class SupplierAccountDiffSupport {

    private static final List<String[]> FIELDS = List.of(
            new String[] {SupplierConstants.BANK, SupplierConstants.ACCOUNT_FIELD_BANK},
            new String[] {SupplierConstants.BANK_NO, SupplierConstants.ACCOUNT_FIELD_BANK_NO},
            new String[] {SupplierConstants.ACCT, SupplierConstants.ACCOUNT_FIELD_ACCT},
            new String[] {SupplierConstants.HOLDER, SupplierConstants.ACCOUNT_FIELD_HOLDER},
            new String[] {SupplierConstants.ACCOUNT_REMARK, SupplierConstants.ACCOUNT_FIELD_REMARK},
            new String[] {SupplierConstants.ACCOUNT_DEF, SupplierConstants.ACCOUNT_FIELD_DEFAULT});

    private SupplierAccountDiffSupport() {
    }

    /** 对比提交账户列表与库内账户列表，追加 diff 行 */
    public static void accounts(SupplierProfileRequest p, Map<String, Object> current,
            List<SupplierField> out) {
        if (p.accounts() == null) {
            return;
        }
        List<Map<?, ?>> oldRows = parseOldRows(current.get(SupplierConstants.ACCOUNTS));
        OldIndex idx = indexOld(oldRows);
        Set<Map<?, ?>> matched = new HashSet<>();
        diffIncoming(normalizeLegacySingle(p.accounts()), idx, matched, out);
        appendRemoved(oldRows, matched, out);
    }

    /** 与 SupplierAccountWriteService.normalizeDefaults 同口径: 单账户缺省 def 视为默认, 免误报「是→否」 */
    private static List<SupplierProfileRequest.Account> normalizeLegacySingle(
            List<SupplierProfileRequest.Account> rows) {
        if (rows.size() == 1 && rows.get(0).def() == null) {
            SupplierProfileRequest.Account a = rows.get(0);
            return List.of(new SupplierProfileRequest.Account(a.id(), a.bank(), a.bankNo(),
                    a.acct(), a.holder(), Boolean.TRUE, a.remark()));
        }
        return rows;
    }

    private static final class OldIndex {
        final Map<String, Map<?, ?>> byId;
        final Map<String, Map<?, ?>> byAcct;

        OldIndex(Map<String, Map<?, ?>> byId, Map<String, Map<?, ?>> byAcct) {
            this.byId = byId;
            this.byAcct = byAcct;
        }
    }

    private static OldIndex indexOld(List<Map<?, ?>> oldRows) {
        Map<String, Map<?, ?>> byId = new LinkedHashMap<>();
        Map<String, Map<?, ?>> byAcct = new LinkedHashMap<>();
        for (Map<?, ?> m : oldRows) {
            String id = OaTexts.trim(OaTexts.text(m.get(SupplierConstants.ACCOUNT_ID)));
            if (OaTexts.hasText(id)) {
                byId.put(id, m);
            }
            String acct = normalizeAcct(OaTexts.text(m.get(SupplierConstants.ACCT)));
            if (OaTexts.hasText(acct)) {
                byAcct.putIfAbsent(acct, m);
            }
        }
        return new OldIndex(byId, byAcct);
    }

    private static void diffIncoming(List<SupplierProfileRequest.Account> incoming,
            OldIndex idx, Set<Map<?, ?>> matched, List<SupplierField> out) {
        for (SupplierProfileRequest.Account a : incoming) {
            Map<?, ?> old = matchOld(a, idx, matched);
            String anchor = anchorOf(a, old);
            if (old == null) {
                out.add(addedRow(anchor, a));
                continue;
            }
            matched.add(old);
            fieldRows(out, anchor, tagOf(a.bank(), a.acct()), a, old);
        }
    }

    private static SupplierField addedRow(String anchor, SupplierProfileRequest.Account a) {
        return new SupplierField(fieldKey(anchor),
                String.format(SupplierConstants.ACCOUNT_LABEL_FMT, tagOf(a.bank(), a.acct())),
                OaConstants.DASH, summary(a.bank(), a.acct(), a.holder(), a.remark(), a.def()));
    }

    private static void appendRemoved(List<Map<?, ?>> oldRows, Set<Map<?, ?>> matched,
            List<SupplierField> out) {
        for (Map<?, ?> old : oldRows) {
            if (!matched.contains(old)) {
                out.add(removedRow(old));
            }
        }
    }

    private static SupplierField removedRow(Map<?, ?> old) {
        String oldId = OaTexts.trim(OaTexts.text(old.get(SupplierConstants.ACCOUNT_ID)));
        String oldBank = OaTexts.text(old.get(SupplierConstants.BANK));
        String oldAcct = OaTexts.text(old.get(SupplierConstants.ACCT));
        String oldHolder = OaTexts.text(old.get(SupplierConstants.HOLDER));
        String oldRemark = OaTexts.text(old.get(SupplierConstants.ACCOUNT_REMARK));
        Boolean oldDef = Boolean.TRUE.equals(old.get(SupplierConstants.ACCOUNT_DEF));
        String anchor = OaTexts.hasText(oldId) ? oldId : normalizeAcct(oldAcct);
        return new SupplierField(fieldKey(anchor),
                String.format(SupplierConstants.ACCOUNT_LABEL_FMT, tagOf(oldBank, oldAcct)),
                summary(oldBank, oldAcct, oldHolder, oldRemark, oldDef), OaConstants.DASH);
    }

    /** 商务审核变更工单时的收款账户警示: 异名账户 + 跨供应商同卡 (绝不给供应商会话调用) */
    public static List<String> warnings(SupplierProfileRequest payload, long supplierId,
            String supplierName, List<SharedAccountRef> activeAccounts) {
        if (payload == null || payload.accounts() == null || payload.accounts().isEmpty()) {
            return List.of();
        }
        String supName = OaTexts.trim(OaTexts.firstNonBlank(payload.name(), supplierName));
        Map<String, Set<String>> otherByAcct = indexOtherSuppliers(supplierId, activeAccounts);
        Set<String> out = new LinkedHashSet<>();
        for (SupplierProfileRequest.Account a : payload.accounts()) {
            collectWarnings(a, supName, otherByAcct, out);
        }
        return new ArrayList<>(out);
    }

    private static Map<String, Set<String>> indexOtherSuppliers(long supplierId,
            List<SharedAccountRef> activeAccounts) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        if (activeAccounts == null) {
            return out;
        }
        for (SharedAccountRef ref : activeAccounts) {
            if (ref.sid() != null && ref.sid().equals(supplierId)) {
                continue;
            }
            String norm = normalizeAcct(ref.acct());
            if (OaTexts.hasText(norm)) {
                out.computeIfAbsent(norm, k -> new LinkedHashSet<>()).add(OaTexts.text(ref.sname()));
            }
        }
        return out;
    }

    private static void collectWarnings(SupplierProfileRequest.Account a, String supName,
            Map<String, Set<String>> otherByAcct, Set<String> out) {
        String acct = OaTexts.trim(OaTexts.text(a.acct()));
        String holder = OaTexts.trim(OaTexts.text(a.holder()));
        if (OaTexts.hasText(supName) && OaTexts.hasText(holder) && !holder.equals(supName)) {
            out.add(String.format("异名收款账户：账号 %s 的开户名「%s」与供应商名称「%s」不一致",
                    acct, holder, supName));
        }
        Set<String> others = otherByAcct.get(normalizeAcct(acct));
        if (others != null && !others.isEmpty()) {
            out.add(String.format("跨供应商同卡：账号 %s 已被其他供应商（%s）登记使用",
                    acct, String.join(SupplierConstants.SEP_DUNHAO, others)));
        }
    }

    private static List<Map<?, ?>> parseOldRows(Object raw) {
        List<Map<?, ?>> out = new ArrayList<>();
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    out.add(m);
                }
            }
        }
        return out;
    }

    private static Map<?, ?> matchOld(SupplierProfileRequest.Account a, OldIndex idx,
            Set<Map<?, ?>> matched) {
        if (a.id() != null) {
            Map<?, ?> hit = idx.byId.get(String.valueOf(a.id()));
            if (hit != null && !matched.contains(hit)) {
                return hit;
            }
        }
        String acct = normalizeAcct(a.acct());
        Map<?, ?> hit = OaTexts.hasText(acct) ? idx.byAcct.get(acct) : null;
        return hit != null && !matched.contains(hit) ? hit : null;
    }

    private static void fieldRows(List<SupplierField> out, String anchor, String tag,
            SupplierProfileRequest.Account a, Map<?, ?> old) {
        for (String[] field : FIELDS) {
            String key = field[0];
            String from = formatField(key, old.get(key));
            String to = formatField(key, pValue(a, key));
            if (!from.equals(to)) {
                out.add(new SupplierField(fieldKey(anchor) + SupplierConstants.SEP_DOT_PLAIN + key,
                        String.format(SupplierConstants.ACCOUNT_FIELD_LABEL_FMT, tag, field[1]),
                        from, to));
            }
        }
    }

    private static String formatField(String key, Object value) {
        if (SupplierConstants.ACCOUNT_DEF.equals(key)) {
            return Boolean.TRUE.equals(value) ? "是" : "否";
        }
        return SupplierMapping.dashIfBlank(OaTexts.textOrNull(value));
    }

    private static Object pValue(SupplierProfileRequest.Account a, String key) {
        return switch (key) {
            case SupplierConstants.BANK -> a.bank();
            case SupplierConstants.BANK_NO -> a.bankNo();
            case SupplierConstants.ACCT -> a.acct();
            case SupplierConstants.HOLDER -> a.holder();
            case SupplierConstants.ACCOUNT_REMARK -> a.remark();
            case SupplierConstants.ACCOUNT_DEF -> Boolean.TRUE.equals(a.def());
            default -> null;
        };
    }

    private static String summary(String bank, String acct, String holder, String remark, Boolean def) {
        List<String> parts = new ArrayList<>();
        parts.add(SupplierMapping.dashIfBlank(bank) + " " + SupplierMapping.dashIfBlank(acct));
        if (OaTexts.hasText(holder)) {
            parts.add(OaTexts.trim(holder));
        }
        if (OaTexts.hasText(remark)) {
            parts.add(OaTexts.trim(remark));
        }
        if (Boolean.TRUE.equals(def)) {
            parts.add(SupplierConstants.ACCOUNT_TAG_DEFAULT);
        }
        return String.join(SupplierConstants.SEP_MIDDOT, parts);
    }

    private static String tagOf(String bank, String acct) {
        String cleanAcct = OaTexts.trim(OaTexts.text(acct));
        String tail = cleanAcct.length() > 4 ? "尾号" + cleanAcct.substring(cleanAcct.length() - 4) : cleanAcct;
        String cleanBank = OaTexts.trim(OaTexts.text(bank));
        return OaTexts.hasText(cleanBank) ? cleanBank + " " + tail : SupplierMapping.dashIfBlank(tail);
    }

    private static String anchorOf(SupplierProfileRequest.Account a, Map<?, ?> old) {
        if (old != null) {
            String oldId = OaTexts.trim(OaTexts.text(old.get(SupplierConstants.ACCOUNT_ID)));
            if (OaTexts.hasText(oldId)) {
                return oldId;
            }
        }
        return a.id() != null ? String.valueOf(a.id()) : normalizeAcct(a.acct());
    }

    private static String fieldKey(String anchor) {
        return SupplierConstants.ACCOUNTS + SupplierConstants.SEP_DOT_PLAIN + anchor;
    }

    private static String normalizeAcct(String acct) {
        return OaTexts.trim(OaTexts.text(acct)).replaceAll(SupplierConstants.RE_ANY_SPACE, "");
    }
}
