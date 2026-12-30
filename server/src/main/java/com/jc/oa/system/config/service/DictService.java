package com.jc.oa.system.config.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.dto.PayerView;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.jc.oa.common.base.OaTexts;
import org.springframework.util.CollectionUtils;

/**
 * 字典服务 (系统配置-字典管理; 契约 docs/api-contracts/system.md §1.1/§2)。
 *
 * <p>读: sys_dict_type × sys_dict_data 聚合为抓包 DICT 派生键 (键=字典编码, 值=枚举数组),
 * 另出两个派生子键 tagVals (tag_ 前缀类型) 与 payerInfo (payer 行 ext_json)。
 * 写: 抽屉覆写/行插入在 {@link DictWriteService} (keyed 先行刀 S2 自本类顶格拆出, FileLength);
 * 标签与打款公司共用写侧底座, 各自的动作在 TagService / PayerService。
 * 职责表见 docs/归档/任务计划-字典管理-2026-10-19.md 附录: 读出口统一 GET /api/DICT serialize 单口,
 * 特许直查两处 = 计价闸 {@link com.jc.oa.project.mapper.PrjDictRefMapper} 认 dict_value、
 * 资产发号 AssetQueryService 认 dict_code, facade 管不到, 新增直查 = 破封装评审拦。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DictService {

    /** 本仓 19 个展示类字典编码 (字面量单源 {@link SystemConstants#DISPLAY_CODES}, 顺序照 docs/dom/system.md) */
    public static final List<String> DISPLAY_CODES = SystemConstants.DISPLAY_CODES;

    /** 标签分类约定 (V5); 字面量单源 {@link SystemConstants#TAG_PREFIX} */
    public static final String TAG_PREFIX = SystemConstants.TAG_PREFIX;

    static final String PAYER_CODE = SystemConstants.PAYER_CODE;
    /** rewrite 遗留编码 (V5 seed), payer 无行时回落, 见契约 §5-⑥ */
    static final String PAYER_LEGACY_CODE = SystemConstants.PAYER_LEGACY_CODE;
    /** 字典行启用态 (DictWriteService 插行同引) */
    static final int STATUS_ENABLED = 0;
    /** 覆写序步长 (DictWriteService/TagService/PayerService 同引) */
    static final int SORT_STEP = 10;

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;
    private final ObjectMapper objectMapper;

    /** DICT 派生键聚合 */
    public Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, SysDictTypeEntity> types = enabledTypes();
        Map<String, List<SysDictDataEntity>> rows = enabledRows();
        rows.keySet().retainAll(types.keySet());
        for (String code : DISPLAY_CODES) {
            out.put(code, serialize(code, rows.get(code)));
        }
        rows.forEach((code, list) -> out.putIfAbsent(code, serialize(code, list)));
        out.put(SystemConstants.TAG_VALS, tagValues(types, rows));
        out.put(SystemConstants.PAYER_INFO, payerInfo(rows));
        return out;
    }

    Map<String, SysDictTypeEntity> enabledTypes() {
        Map<String, SysDictTypeEntity> map = new LinkedHashMap<>();
        for (SysDictTypeEntity t : typeMapper.selectList(Wrappers.<SysDictTypeEntity>lambdaQuery()
                .eq(SysDictTypeEntity::getStatus, STATUS_ENABLED).orderByAsc(SysDictTypeEntity::getId))) {
            map.put(t.getDictType(), t);
        }
        return map;
    }

    Map<String, List<SysDictDataEntity>> enabledRows() {
        List<SysDictDataEntity> all = dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getStatus, STATUS_ENABLED)
                .orderByAsc(SysDictDataEntity::getDictSort).orderByAsc(SysDictDataEntity::getId));
        Map<String, List<SysDictDataEntity>> map = new LinkedHashMap<>();
        for (SysDictDataEntity d : all) {
            map.computeIfAbsent(d.getDictType(), k -> new ArrayList<>()).add(d);
        }
        return map;
    }

    /** 全行 label==value 且无标识 → 字符串数组; 否则 {t,v} 对象数组 (抓包 payWay 形状)。v 取值: dict_value 与
     *  label 不同 (payWay 真内部码) → dict_value; 相同 → 英文标识 dictCode (CT1 空=null, 前端 keys 列回显,
     *  两轨不可互串)。keyed (KEYED_CODES 写死, 不认数据形状): 每行追加 id (行主键) 与 c (英文标识, 空出空串保键序稳定); 集合外零变化。 */
    private Object serialize(String code, List<SysDictDataEntity> list) {
        if (CollectionUtils.isEmpty(list)) {
            return List.of();
        }
        boolean keyed = SystemConstants.KEYED_CODES.contains(code);
        boolean coded = keyed || list.stream().anyMatch(d ->
                !Objects.equals(d.getDictLabel(), d.getDictValue()) || d.getDictCode() != null);
        if (!coded) {
            return list.stream().map(SysDictDataEntity::getDictLabel).toList();
        }
        return list.stream().map(d -> {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put(SystemConstants.KEY_T, d.getDictLabel());
            item.put(SystemConstants.KEY_V, Objects.equals(d.getDictLabel(), d.getDictValue())
                    ? d.getDictCode() : d.getDictValue());
            if (keyed) {
                item.put(SystemConstants.KEY_ID, d.getId());
                item.put(SystemConstants.KEY_C, d.getDictCode() == null ? EMPTY : d.getDictCode());
            }
            return item;
        }).toList();
    }

    /** tagVals: 有值的 tag_ 前缀类型 → {分类名: 标签值[]}; 空分类不出现 (与抓包 tagCat 单值对齐)。
     */
    private Map<String, Object> tagValues(Map<String, SysDictTypeEntity> types,
            Map<String, List<SysDictDataEntity>> rows) {
        Map<String, Object> out = new LinkedHashMap<>();
        types.forEach((code, type) -> {
            List<SysDictDataEntity> list = rows.get(code);
            if (code.startsWith(TAG_PREFIX) && list != null && !list.isEmpty()) {
                out.put(type.getDictName(), serialize(code, list));
            }
        });
        return out;
    }

    /** payerInfo: 付款主体行的 ext_json → {short,full,addr,tel} (字典管理页签底部「打款公司」卡) */
    List<PayerView> payerInfo(Map<String, List<SysDictDataEntity>> rows) {
        List<SysDictDataEntity> list = rows.getOrDefault(PAYER_CODE, rows.get(PAYER_LEGACY_CODE));
        if (CollectionUtils.isEmpty(list)) {
            return List.of();
        }
        return list.stream().map(row -> {
            Map<String, Object> ext = readExt(row.getExtJson());
            return new PayerView(row.getDictLabel(),
                    firstText(ext, SystemConstants.KEY_FULL, SystemConstants.KEY_FULL_NAME),
                    firstText(ext, SystemConstants.KEY_ADDR, SystemConstants.KEY_ADDRESS),
                    firstText(ext, SystemConstants.KEY_TEL, SystemConstants.KEY_PHONE));
        }).toList();
    }

    private Map<String, Object> readExt(String json) {
        if (!OaTexts.hasText(json)) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {
            });
        } catch (JsonProcessingException e) {
            throw SysConfigErrorCode.DICT_EXT_BAD.of(e.getMessage());
        }
    }

    private String firstText(Map<String, Object> ext, String... keys) {
        for (String key : keys) {
            Object v = ext.get(key);
            if (v != null && !String.valueOf(v).isBlank()) {
                return String.valueOf(v);
            }
        }
        return EMPTY;
    }
}
