package com.jc.oa.supplier.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.dto.SupplierProfileRequest;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.supplier.mapping.SupplierMapping;
import com.jc.oa.supplier.service.support.SupplierAccountDiffSupport;
import com.jc.oa.supplier.service.support.SupplierContactDiffSupport;
import com.jc.oa.common.base.OaTexts;
import org.springframework.util.CollectionUtils;

/**
 * 供应商字段级 diff 引擎 (契约 §2): /save 逐字段留痕与 /change-submit fields 快照共用。
 * 对比「提交快照」与「读聚合行」(SupplierQueryService.rowOf), 每键渲染成展示串后比较,
 * 值格式与 mock 侦察清单逐字对齐: 空档 "—"、附件组 "无"/文件名顿号串、联系人逐字段行 (phone 对位,
 * 增/删=每人一行汇总、改=每字段一行, 见 SupplierContactDiffSupport)、布尔 "true"/"false"、占比/税点 "35%"/"6%"、待完善空壳的 from 一律 "—"。
 */
@Service
public class SupplierDiffService {

    /** 标量键 → 中文 label (顺序 = 契约 §1 出参序; label 照 mock 侦察清单, mock 裸键归一中文) */
    private static final List<String[]> SCALARS = List.of(
            new String[] {SupplierConstants.NAME, SupplierConstants.LABEL_NAME},
            new String[] {SupplierConstants.TYPE, SupplierConstants.LABEL_TYPE},
            new String[] {SupplierConstants.CAT, SupplierConstants.LABEL_CAT},
            new String[] {SupplierConstants.OVERSEAS, SupplierConstants.LABEL_OVERSEAS},
            new String[] {SupplierConstants.LEGAL, SupplierConstants.LABEL_LEGAL},
            new String[] {SupplierConstants.REG_ADDR, SupplierConstants.LABEL_REG_ADDR},
            new String[] {SupplierConstants.ADDR_DETAIL, SupplierConstants.LABEL_ADDR_DETAIL},
            new String[] {SupplierConstants.CAPITAL, SupplierConstants.LABEL_CAPITAL},
            new String[] {SupplierConstants.FOUNDED_AT, SupplierConstants.LABEL_FOUNDED_AT},
            new String[] {SupplierConstants.FIRST_COOP, SupplierConstants.LABEL_FIRST_COOP},
            new String[] {SupplierConstants.LAST_REVENUE, SupplierConstants.LABEL_LAST_REVENUE},
            new String[] {SupplierConstants.REV_SHARE, SupplierConstants.LABEL_REV_SHARE},
            new String[] {SupplierConstants.PEOPLE, SupplierConstants.LABEL_PEOPLE},
            new String[] {SupplierConstants.USCI, SupplierConstants.LABEL_USCI},
            new String[] {SupplierConstants.LICENSE_EXP, SupplierConstants.LABEL_LICENSE_EXP},
            new String[] {SupplierConstants.SPECIAL, SupplierConstants.LABEL_SPECIAL},
            new String[] {SupplierConstants.TAX_RATE, SupplierConstants.LABEL_TAX_RATE},
            new String[] {SupplierConstants.AGREEMENT, SupplierConstants.LABEL_AGREEMENT},
            new String[] {SupplierConstants.CREDIT, SupplierConstants.LABEL_CREDIT},
            new String[] {SupplierConstants.AGREEMENT_NO, SupplierConstants.LABEL_AGREEMENT_NO},
            new String[] {SupplierConstants.AGREEMENT_SIGNED_ON, SupplierConstants.LABEL_AGREEMENT_SIGNED_ON},
            new String[] {SupplierConstants.LEGAL_ID_NO, SupplierConstants.LABEL_LEGAL_ID_NO},
            new String[] {SupplierConstants.LEGAL_ID_EXP, SupplierConstants.LABEL_LEGAL_ID_EXP},
            new String[] {SupplierConstants.ID_TYPE, SupplierConstants.LABEL_ID_TYPE},
            new String[] {SupplierConstants.ID_NO, SupplierConstants.LABEL_ID_NO},
            new String[] {SupplierConstants.ID_EXP, SupplierConstants.LABEL_ID_EXP},
            new String[] {SupplierConstants.CREDIT_EXP, SupplierConstants.LABEL_CREDIT_EXP});

    /** 中文 label → wire 键 (留痕行 field 列存的是 label 非键, 字段 ACL 收窄日志反查用;
     *  词表单源 = 上方 SCALARS, 未知 label (动作名/联系人/附件组) 返回 null) */
    static String labelToKey(String label) {
        for (String[] key : SCALARS) {
            if (key[1].equals(label)) {
                return key[0];
            }
        }
        return null;
    }

    /**
     * 计算 diff (只有真变更才出行)。
     *
     * @param includeFiles 六附件组是否参与 (/change-submit 参与; /save 快照未列不参与)
     * @param includeStatus 待完善空壳的「状态 待供应商完善 → 启用」预设行 (mock 逐字)
     */
    public List<SupplierField> diff(SupplierProfileRequest p, Map<String, Object> current,
            boolean includeFiles, boolean includeStatus) {
        boolean shell = SupplierConstants.STATUS_SHELL.equals(current.get(SupplierConstants.STATUS));
        List<SupplierField> out = new ArrayList<>();
        for (String[] key : SCALARS) {
            String from = fromValue(current, key[0], shell);
            String to = toValue(p, key[0], from, shell);
            if (!from.equals(to)) {
                out.add(new SupplierField(key[0], key[1], from, to));
            }
        }
        if (includeStatus && shell) {
            out.add(new SupplierField(SupplierConstants.STATUS, SupplierConstants.LABEL_STATUS,
                    SupplierConstants.STATUS_SHELL, SupplierConstants.STATUS_ENABLED));
        }
        if (includeFiles) {
            fileGroups(p, current, out);
        }
        contacts(p, current, out);
        SupplierAccountDiffSupport.accounts(p, current, out);
        return out;
    }

    // ---------------------------------------------------------------- from (库里现状)

    /** 行侧渲染: 待完善空壳一律 "—" (mock 侦察: 空壳初始 diff from 恒 —); 其余按类型渲染 */
    @SuppressWarnings("unchecked")
    private static String fromValue(Map<String, Object> current, String key, boolean shell) {
        if (shell) {
            return OaConstants.DASH;
        }
        Object value = current.get(key);
        if (value instanceof Boolean bool) {
            return bool.toString();
        }
        if (value instanceof Number) {
            return plain(value);
        }
        return SupplierMapping.dashIfBlank(value == null ? EMPTY : value.toString());
    }

    /** 附件组 from: 文件名顿号串, 空 "无" */
    private static String fromFiles(Map<String, Object> current, String key) {
        if (!(current.get(key) instanceof List<?> list) || list.isEmpty()) {
            return SupplierConstants.TEXT_NONE;
        }
        return joinNames(list);
    }

    private static String joinNames(List<?> list) {
        List<String> names = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof Map<?, ?> m && m.get(SupplierConstants.NAME) != null) {
                names.add(m.get(SupplierConstants.NAME).toString());
            }
        }
        return names.isEmpty() ? SupplierConstants.TEXT_NONE : String.join(SupplierConstants.SEP_DUNHAO, names);
    }

    // ---------------------------------------------------------------- to (提交快照)

    /**
     * 提交侧渲染。三态语义: **键缺省 (null) = 未提供 = 不改动** (回填 from 保证跳过 ——
     * NOT NULL/CHECK 列无空值表示, 缺省参与 diff 会永远出假差异, SUP-0007 永不可达);
     * 文本/日期键 **显式空串 = 清空**, 照常出 diff (A10); 布尔 null = 未提供。
     */
    private static String toValue(SupplierProfileRequest p, String key, String from, boolean shell) {
        return switch (key) {
            case SupplierConstants.NAME -> p.name() == null ? from : SupplierMapping.dashIfBlank(p.name());
            case SupplierConstants.TYPE -> p.type() == null ? from
                    : SupplierMapping.dashIfBlank(OaTexts.trim(p.type()));
            case SupplierConstants.CAT, SupplierConstants.LEGAL, SupplierConstants.REG_ADDR,
                    SupplierConstants.ADDR_DETAIL, SupplierConstants.USCI, SupplierConstants.CREDIT,
                    SupplierConstants.AGREEMENT_NO,
                 SupplierConstants.LEGAL_ID_NO, SupplierConstants.ID_TYPE, SupplierConstants.ID_NO -> pValue(p, key) == null ? from
                    : SupplierMapping.dashIfBlank(pValue(p, key));
            case SupplierConstants.OVERSEAS -> p.overseas() == null ? from : p.overseas().toString();
            case SupplierConstants.SPECIAL -> p.special() == null ? from : p.special().toString();
            case SupplierConstants.AGREEMENT -> p.agreement() == null ? from : p.agreement().toString();
            case SupplierConstants.CAPITAL -> p.capital() == null ? from
                    : numText(SupplierMapping.num(p.capital()));
            case SupplierConstants.LAST_REVENUE -> p.lastRevenue() == null ? from : numText(SupplierMapping.num(p.lastRevenue()));
            case SupplierConstants.PEOPLE -> p.people() == null ? from : plain(p.people());
            case SupplierConstants.FOUNDED_AT, SupplierConstants.FIRST_COOP, SupplierConstants.LICENSE_EXP,
                    SupplierConstants.LEGAL_ID_EXP, SupplierConstants.ID_EXP, SupplierConstants.CREDIT_EXP,
                    SupplierConstants.AGREEMENT_SIGNED_ON ->
                    dateOrSkip(pValue(p, key), from);
            case SupplierConstants.REV_SHARE -> blank(p.revShare()) ? from : pctText(p.revShare());
            case SupplierConstants.TAX_RATE -> blank(p.taxRate()) ? from : vatText(p.taxRate());
            default -> OaConstants.DASH;
        };
    }

    /** 日期键: null=未提供跳过 (回填 from); 空串=清空出 diff ("—"); 合法值出 ISO */
    private static String dateOrSkip(String value, String from) {
        if (value == null) {
            return from;
        }
        return SupplierMapping.parseDate(value) == null ? OaConstants.DASH : OaTexts.trim(value);
    }

    private static boolean blank(String value) {
        return !OaTexts.hasText(value);
    }

    /** 附件组 to (payload 六组 → kind; 键缺省=未提供跳过; 组内文件名顿号串, 空 "无") */
    private static void fileGroups(SupplierProfileRequest p, Map<String, Object> current,
            List<SupplierField> out) {
        if (p.bases() != null) {
            addIfChanged(out, current, SupplierConstants.BASES, names(p.bases()), SupplierConstants.LABEL_BASE);
        }
        if (p.licenseFiles() != null) {
            addIfChanged(out, current, SupplierConstants.LICENSE_FILES, names(p.licenseFiles()), SupplierConstants.LABEL_LICENSE);
        }
        if (p.legalIdFrontFiles() != null) {
            addIfChanged(out, current, SupplierConstants.LEGAL_ID_FRONT_FILES, names(p.legalIdFrontFiles()), SupplierConstants.LABEL_LEGAL_ID_FRONT);
        }
        if (p.legalIdBackFiles() != null) {
            addIfChanged(out, current, SupplierConstants.LEGAL_ID_BACK_FILES, names(p.legalIdBackFiles()), SupplierConstants.LABEL_LEGAL_ID_BACK);
        }
        if (p.creditFiles() != null) {
            addIfChanged(out, current, SupplierConstants.CREDIT_FILES, names(p.creditFiles()), SupplierConstants.LABEL_CREDIT_FILE);
        }
        if (p.taxFiles() != null) {
            addIfChanged(out, current, SupplierConstants.TAX_FILES, names(p.taxFiles()), SupplierConstants.LABEL_TAX);
        }
        if (p.otherFiles() != null) {
            addIfChanged(out, current, SupplierConstants.OTHER_FILES, names(p.otherFiles()), SupplierConstants.LABEL_OTHER);
        }
    }

    /** 联系人: phone 对位逐字段 diff (EP1 2026-10-16; 行形状三规则见 {@link SupplierContactDiffSupport}) */
    private static void contacts(SupplierProfileRequest p, Map<String, Object> current,
            List<SupplierField> out) {
        if (p.contacts() == null) {
            return;
        }
        SupplierContactDiffSupport.diff(p.contacts(), current.get(SupplierConstants.CONTACTS), out);
    }

    /** 标量键 → request 取值 (账户子字段的同族取值已随 {@link SupplierAccountDiffSupport} 搬家) */
    private static String pValue(SupplierProfileRequest p, String key) {
        return switch (key) {
            case SupplierConstants.CAT -> p.cat();
            case SupplierConstants.LEGAL -> p.legal();
            case SupplierConstants.REG_ADDR -> p.regAddr();
            case SupplierConstants.ADDR_DETAIL -> p.addrDetail();
            case SupplierConstants.USCI -> p.usci();
            case SupplierConstants.CREDIT -> p.credit();
            case SupplierConstants.AGREEMENT_NO -> p.agreementNo();
            case SupplierConstants.LEGAL_ID_NO -> p.legalIdNo();
            case SupplierConstants.LEGAL_ID_EXP -> p.legalIdExp();
            case SupplierConstants.ID_TYPE -> p.idType();
            case SupplierConstants.ID_NO -> p.idNo();
            case SupplierConstants.FOUNDED_AT -> p.foundedAt();
            case SupplierConstants.FIRST_COOP -> p.firstCoop();
            case SupplierConstants.LICENSE_EXP -> p.licenseExp();
            case SupplierConstants.ID_EXP -> p.idExp();
            case SupplierConstants.CREDIT_EXP -> p.creditExp();
            case SupplierConstants.AGREEMENT_SIGNED_ON -> p.agreementSignedOn();
            default -> null;
        };
    }

    // ---------------------------------------------------------------- 渲染小件

    private static void addIfChanged(List<SupplierField> out, Map<String, Object> current,
            String key, String to, String label) {
        String from = fromFiles(current, key);
        if (!from.equals(to)) {
            out.add(new SupplierField(key, label, from, to));
        }
    }

    private static String names(List<SupplierProfileRequest.FileItem> files) {
        if (CollectionUtils.isEmpty(files)) {
            return SupplierConstants.TEXT_NONE;
        }
        List<String> names = new ArrayList<>(files.size());
        for (SupplierProfileRequest.FileItem f : files) {
            if (f.name() != null && !f.name().isBlank()) {
                names.add(OaTexts.trim(f.name()));
            }
        }
        return names.isEmpty() ? SupplierConstants.TEXT_NONE : String.join(SupplierConstants.SEP_DUNHAO, names);
    }

    /** 数值展示: 去尾零纯数字 (100 / 100.5); null "—" */
    private static String numText(BigDecimal value) {
        return value == null ? OaConstants.DASH : value.stripTrailingZeros().toPlainString();
    }

    private static String plain(Object value) {
        if (value instanceof BigDecimal bd) {
            return numText(bd);
        }
        return String.valueOf(value);
    }

    private static String pctText(String value) {
        BigDecimal parsed = SupplierMapping.parsePct(value);
        return parsed == null ? OaConstants.DASH : SupplierMapping.pctText(parsed);
    }

    private static String vatText(String value) {
        Integer parsed = SupplierMapping.parseVat(value);
        return parsed == null ? OaConstants.DASH : SupplierMapping.vatText(parsed);
    }

}
