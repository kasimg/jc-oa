package com.jc.oa.asset.util;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.annotation.CsvColumn;
import com.jc.oa.asset.entity.AssetItemEntity;
import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.beans.PropertyDescriptor;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import com.jc.oa.asset.util.AssetCsvUtils;
import com.jc.oa.asset.service.AssetExcelRow;
import com.jc.oa.common.base.OaTime;

/**
 * CSV 声明式绑定原语: {@link AssetExcelRow} 各列按 {@link CsvColumn @CsvColumn}
 * 逐格归一进实体, 再经属性反射回写 {@link AssetItemEntity} / 与现值比对 ——
 * 原先散在解析、回写、比对三处的 17 列手工表, 收成实体注解一处声明。
 */
public final class AssetImportBindUtils {

    /** 声明序即处理序 (报错首因与 patch 键序的单一来源) */
    private static final List<Field> FIELDS = List.of(AssetExcelRow.class.getDeclaredFields());

    private static final Map<String, PropertyDescriptor> CELL_PROPS = propsOf(AssetExcelRow.class);
    private static final Map<String, PropertyDescriptor> ROW_PROPS = propsOf(AssetItemEntity.class);

    private AssetImportBindUtils() {
    }

    private static Map<String, PropertyDescriptor> propsOf(Class<?> type) {
        try {
            return Map.copyOf(Arrays.stream(Introspector.getBeanInfo(type).getPropertyDescriptors())
                    .collect(Collectors.toMap(PropertyDescriptor::getName, Function.identity())));
        } catch (IntrospectionException e) {
            throw new AssertionError(e); // 自有类内省失败属构造错误, 初始化即炸
        }
    }

    /** 行绑定: 逐格归一进实体, 返回首个值域/格式错 (照前端逐句; 空格跳过)。
     *  值域译码/可选值句由调用方注入 (bean 才能查库; 本类保持无 DB 纯函数)。
     *  cat 译码 = 归一三认 (字典行 id/dict_code/中文名); org 译码 = 部门 id/中文名双认 (V325 组织树) */
    public static String bind(AssetExcelRow e, List<String> r, Map<String, int[]> cols,
            Function<String, String> projectCode,
            Function<String, String> catIdOf, Supplier<String> catNames,
            Function<String, String> orgIdOf, Supplier<String> orgNames) {
        String bad = EMPTY;
        bad = orElse(bad, text(e::setCode, AssetCsvUtils.cell(r, cols, AssetConstants.ID)));
        bad = orElse(bad, text(e::setName, AssetCsvUtils.cell(r, cols, AssetConstants.NAME)));
        bad = orElse(bad, dict(catIdOf, e::setCat,
                AssetCsvUtils.cell(r, cols, AssetConstants.CAT),
                raw -> String.format(AssetConstants.FMT_CAT_UNKNOWN, raw, catNames.get())));
        bad = orElse(bad, dict(orgIdOf, e::setOrg,
                AssetCsvUtils.cell(r, cols, AssetConstants.ORG),
                raw -> String.format(AssetConstants.FMT_ORG_UNKNOWN, raw, orgNames.get())));
        bad = orElse(bad, text(e::setModel, AssetCsvUtils.cell(r, cols, AssetConstants.MODEL)));
        bad = orElse(bad, text(e::setSn, AssetCsvUtils.cell(r, cols, AssetConstants.SN)));
        bad = orElse(bad, text(e::setPlace, AssetCsvUtils.cell(r, cols, AssetConstants.PLACE)));
        bad = orElse(bad, text(e::setNote, AssetCsvUtils.cell(r, cols, AssetConstants.NOTE)));
        bad = orElse(bad, text(e::setDept, AssetCsvUtils.cell(r, cols, AssetConstants.DEPT)));
        String projRaw = AssetCsvUtils.cell(r, cols, AssetConstants.PROJECT);
        if (!projRaw.isEmpty()) { // 表里写项目名或 code 都认, 认不出原样存 (前端同)
            e.setProject(projectCode.apply(projRaw));
        }
        bad = orElse(bad, lease(e, AssetCsvUtils.cell(r, cols, AssetConstants.LEASE)));
        bad = orElse(bad, consumable(e, AssetCsvUtils.cell(r, cols, AssetConstants.CONSUMABLE)));
        bad = orElse(bad, publicFlag(e, AssetCsvUtils.cell(r, cols, AssetConstants.IS_PUBLIC)));
        bad = bindDates(e, r, cols, bad);
        bad = bindNums(e, r, cols, bad);
        return orElse(bad, bindHolder(e, AssetCsvUtils.cell(r, cols, AssetConstants.HOLDER),
                AssetCsvUtils.cell(r, cols, AssetConstants.FIRST_ON)));
    }

    /** 持有人+起提日期补记两列 (2026-10-21): 「在库」显式值按空收 (导出台账回导自洽);
     *  「公共」哨兵经 AssetHolderUtils 归一落常量 (公共设备, 2026-11-02; 与人名同路补记领用, 起提日期照旧必填);
     *  超 asset_log.who 列宽 100 拦在应用层 (撞 PG = 整批回滚, 一行炸全批);
     *  持有人非空 ⇒ 起提日期必填/合法/不晚于今天 (补记领用日志必须落日期, 宁拦不猜);
     *  持有人为空 ⇒ 起提日期单元格整体忽略、不 parse 不拦 (孤日期无意义, Q4 定案) */
    private static String bindHolder(AssetExcelRow e, String holderRaw, String firstOnRaw) {
        String holder = AssetHolderUtils.normalize(holderRaw);
        if (holder.isEmpty()) {
            return EMPTY;
        }
        if (holder.length() > AssetConstants.HOLDER_MAX) {
            return String.format(AssetConstants.FMT_HOLDER_TOO_LONG, holder);
        }
        e.setHolder(holder);
        if (firstOnRaw.isEmpty()) {
            return AssetConstants.ERR_FIRST_ON_REQUIRED;
        }
        LocalDate d = AssetCsvUtils.importDate(firstOnRaw);
        if (d == null) {
            return String.format(AssetConstants.FMT_NOT_DATE, AssetConstants.LABEL_FIRST_ON, firstOnRaw);
        }
        if (d.isAfter(OaTime.today())) {
            return String.format(AssetConstants.FMT_FIRST_ON_FUTURE, firstOnRaw);
        }
        e.setFirstOn(d);
        return EMPTY;
    }

    /** 是否租赁列: 空按购买收 (存量老资产同理解); 写了别的拦下 —— 它决定到期时间落哪个键,
     *  猜错等于存进错的那一栏 (oa-src 2792ce9 ④同判) */
    private static String lease(AssetExcelRow e, String raw) {
        if (raw.isEmpty() || AssetConstants.LEASE_BUY.equals(raw)) {
            e.setLease(false);
        } else if (AssetConstants.LEASE_RENT.equals(raw)) {
            e.setLease(true);
        } else {
            return String.format(AssetConstants.FMT_LEASE_BAD, raw);
        }
        return EMPTY;
    }

    /** 是否易耗品列 (AB4): 「是」→TRUE, 「否」或空→FALSE (存量按否同一口径, 恒出同 lease);
     *  其他值整行拦 —— 归一只有两值, 猜半截等于把非标物资混进固定资产 */
    private static String consumable(AssetExcelRow e, String raw) {
        if (raw.isEmpty() || AssetConstants.CONSUMABLE_NO.equals(raw)) {
            e.setConsumable(false);
        } else if (AssetConstants.CONSUMABLE_YES.equals(raw)) {
            e.setConsumable(true);
        } else {
            return String.format(AssetConstants.FMT_CONSUMABLE_BAD, raw);
        }
        return EMPTY;
    }

    /** 是否公共列 (V330): 「是」或「公共」→TRUE, 「否」或空→FALSE (存量按否同一口径);
     *  其他值整行拦 —— 纯性质标记, 只认这三词 */
    private static String publicFlag(AssetExcelRow e, String raw) {
        if (raw.isEmpty() || AssetConstants.PUBLIC_NO.equals(raw)) {
            e.setIsPublic(false);
        } else if (AssetConstants.PUBLIC_YES.equals(raw) || AssetConstants.PUBLIC_ALIAS.equals(raw)) {
            e.setIsPublic(true);
        } else {
            return String.format(AssetConstants.FMT_PUBLIC_BAD, raw);
        }
        return EMPTY;
    }

    /** 实体 → patch (键序 = 声明序; 仅非空字段, 空 = 不改; lease/consumable/isPublic 三布尔恒出 —— 购买/否也显式落库) */
    public static Map<String, Object> patchOf(AssetExcelRow e) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Field f : FIELDS) {
            Object v = read(e, f.getName());
            if (v != null) {
                out.put(f.getAnnotation(CsvColumn.class).key(), v);
            }
        }
        return out;
    }

    /** patch 回写资产行 (绑定层已归一); 键不在 patch 里的不写 —— 空 = 不改;
     *  补记两列 (holder/firstOn) 无实体落点, 由写服务消费 ImportRow 上的类型化值 */
    public static void apply(AssetItemEntity row, Map<String, Object> patch) {
        for (Field f : FIELDS) {
            if (!ROW_PROPS.containsKey(f.getName())) {
                continue;
            }
            Object v = patch.get(f.getAnnotation(CsvColumn.class).key());
            if (v != null) {
                write(row, f.getName(), v);
            }
        }
    }

    // ---------- 归一族 (空原文一律静默跳过; 值域/格式错返回人话) ----------

    private static String text(Consumer<String> setter, String raw) {
        if (!raw.isEmpty()) {
            setter.accept(raw);
        }
        return EMPTY;
    }

    /** 值域列 (cat 字典/org 部门): 原文非空才译码; 译不出报错不入实体 */
    private static String dict(Function<String, String> decoder, Consumer<String> setter,
            String raw, Function<String, String> error) {
        if (raw.isEmpty()) {
            return EMPTY;
        }
        String code = decoder.apply(raw);
        if (code.isEmpty()) {
            return error.apply(raw);
        }
        setter.accept(code);
        return EMPTY;
    }

    /** 日期两格: 购入日期 + 到期时间 —— 到期一格按是否租赁落 leaseTo/useTo 哪个字段
     *  (界面上只有一个日期框, 库里分两键, 口径见 AssetExcelRow; AS6 保修至列退役) */
    private static String bindDates(AssetExcelRow e, List<String> r, Map<String, int[]> cols, String bad) {
        String out = bad;
        out = orElse(out, date(e::setBuyOn, AssetConstants.LABEL_BUY_ON,
                AssetCsvUtils.cell(r, cols, AssetConstants.BUY_ON)));
        out = orElse(out, date(Boolean.TRUE.equals(e.getLease()) ? e::setLeaseTo : e::setUseTo,
                AssetConstants.LABEL_DUE, AssetCsvUtils.cell(r, cols, AssetConstants.DUE)));
        return out;
    }

    private static String date(Consumer<LocalDate> setter, String label, String raw) {
        if (raw.isEmpty()) {
            return EMPTY;
        }
        LocalDate d = AssetCsvUtils.importDate(raw);
        if (d == null) {
            return String.format(AssetConstants.FMT_NOT_DATE, label, raw);
        }
        setter.accept(d);
        return EMPTY;
    }

    private static String bindNums(AssetExcelRow e, List<String> r, Map<String, int[]> cols, String bad) {
        String out = bad;
        out = orElse(out, num(e::setPrice, AssetConstants.LABEL_PRICE,
                AssetCsvUtils.cell(r, cols, AssetConstants.PRICE)));
        return out;
    }

    private static String num(Consumer<BigDecimal> setter, String label, String raw) {
        if (raw.isEmpty()) {
            return EMPTY;
        }
        BigDecimal n = AssetCsvUtils.importNum(raw);
        if (n == null) {
            return String.format(AssetConstants.FMT_NOT_NUM, label, raw);
        }
        if (n.signum() < 0) {
            return String.format(AssetConstants.FMT_NEGATIVE, label);
        }
        setter.accept(n);
        return EMPTY;
    }

    // ---------- 反射读写 (属性表与类同源构造, 失配即 AssertionError) ----------

    private static Object read(Object bean, String prop) {
        Map<String, PropertyDescriptor> props = bean instanceof AssetItemEntity ? ROW_PROPS : CELL_PROPS;
        try {
            return props.get(prop).getReadMethod().invoke(bean);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void write(AssetItemEntity row, String prop, Object v) {
        PropertyDescriptor pd = ROW_PROPS.get(prop);
        Class<?> pt = pd.getPropertyType();
        try {
            if ((pt == int.class || pt == Integer.class) && v instanceof BigDecimal n) {
                pd.getWriteMethod().invoke(row, n.intValueExact());
            } else {
                pd.getWriteMethod().invoke(row, v);
            }
        } catch (ReflectiveOperationException | ArithmeticException e) {
            throw new AssertionError(e); // 类型由归一层保证
        }
    }

    private static String orElse(String bad, String next) {
        return bad.isEmpty() ? next : bad;
    }
}
