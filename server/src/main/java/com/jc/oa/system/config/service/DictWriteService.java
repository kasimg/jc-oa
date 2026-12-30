package com.jc.oa.system.config.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.dto.DictRowView;
import com.jc.oa.system.config.dto.DictView;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字典写侧 (S2 自 {@link DictService} 顶格拆出, FileLength 300 拆类非压注释; 读侧仍在 DictService)。
 * 抽屉保存两轨: 全量覆写该字典枚举 (旧行逻辑删 + 新行按序插, 缺省轨) / keyed 行级 diff (S2b, 保行 id)
 * + 保存后回读回行; 标签与打款公司共用这里的行插入/保留底座 (insertValue / labelToValue),
 * 各自动作在 TagService / PayerService。契约 docs/api-contracts/system.md §2。
 */
@Service
@RequiredArgsConstructor
public class DictWriteService {

    /** 覆写序步长 (dict_sort=10×(i+1)); 单源 {@link DictService#SORT_STEP}, TagService/PayerService 同引 */
    static final int SORT_STEP = DictService.SORT_STEP;

    private final SysDictTypeMapper typeMapper;
    private final SysDictDataMapper dataMapper;
    private final DictWriteValidator writeValidator;

    /** 覆写前的存量行快照: label→dict_value (同 label 保留内部码) / label→ext_json (打款公司扩展不可抹) /
     *  label→英文标识 (codes 空按同 label 保留兼容旧调用方, CT1)。字段包私有直读、无 accessor ——
     *  ArchUnit 拦 service 包 public Map 出参, record 形会被它误伤 */
    private static final class PreservedRows {
        final Map<String, String> valueByLabel = new LinkedHashMap<>();
        final Map<String, String> extByLabel = new LinkedHashMap<>();
        final Map<String, String> codeByLabel = new LinkedHashMap<>();
    }

    private PreservedRows preservedRows(String code) {
        PreservedRows out = new PreservedRows();
        for (SysDictDataEntity d : dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, code))) {
            out.valueByLabel.putIfAbsent(d.getDictLabel(), d.getDictValue());
            if (d.getExtJson() != null && !d.getExtJson().isBlank()) {
                out.extByLabel.putIfAbsent(d.getDictLabel(), d.getExtJson());
            }
            if (d.getDictCode() != null && !d.getDictCode().isBlank()) {
                out.codeByLabel.putIfAbsent(d.getDictLabel(), d.getDictCode());
            }
        }
        return out;
    }

    /** 抽屉保存 (keyed 先行刀 S2 语义并轨 + S2b 行级 diff, 计划 §一3/6/§三 S2b): 全量覆写枚举值集合
     *  (顺序即展示顺序, 空列表=清空)。codes 一律落 dict_code, 两轨同语义: 非空来者不拒 (格式仍过 SYS-0052),
     *  空/缺省按同 label 保留兼容旧调用方 —— 旧 keyed 轨 (codes→dict_value、dict_code 按 value 关联) 整体退役,
     *  请求不再收 dict_value。dict_value 走纯保留轨: 存量同 label 行保留原值 (keyed 老行两位码照旧),
     *  改名/新增行回落 label (value 漂移无害已裁决, keyed 轨 S2c 起 value 跟随 label 走 diffSave;
     *  本覆写轨仍保留语义, 批内撞值 SYS-0059 预检替代裸 uk 兜底; keyedTrack 数据判据
     *  随之退役, S1 起 serialize 按 KEYED_CODES 写死集合出 keyed 特权不依赖它)。同批查重全轨统一查
     *  dict_code 忽略大小写 (SYS-0056)。保存后回读全行出 rows (前端本地合并要真行 id, 定案 §一8)。
     *  keyed 字典且 ids 含非空项 (S2b) → 行级 diff 分支 (覆写=删+插致全表行 id 每存必换, id 引用稳定性
     *  前提被保存链破坏, §二 W1 实证); ids 缺省/全空与 plain 走覆写 = 兼容窗口零变化。 */
    @Transactional
    public DictView saveValues(String code, List<String> values, List<String> codes, List<String> ids) {
        if ("base_expense_category".equals(code)) {
            throw SysConfigErrorCode.DICT_NOT_APPENDABLE.of();
        }
        SysDictTypeEntity type = requireType(code);
        List<String> cleaned = cleanValues(values);
        writeValidator.assertStageValues(code, cleaned);
        List<String> nextCodes = writeValidator.cleanCodes(codes, cleaned.size());
        if (SystemConstants.KEYED_CODES.contains(code) && hasRowId(ids)) {
            return diffSave(code, type, cleaned, nextCodes, ids);
        }
        PreservedRows old = preservedRows(code);
        List<String> seenLower = new ArrayList<>();
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery().eq(SysDictDataEntity::getDictType, code));
        // 保留轨 distinct label 不保证 distinct value (A 行保留旧 value 撞 B 行 label 回落), 批内撞值闸先过
        List<String> nextValues = cleaned.stream()
                .map(label -> old.valueByLabel.getOrDefault(label, label)).toList();
        writeValidator.assertBatchValueFree(cleaned, nextValues);
        int sort = SORT_STEP;
        for (int i = 0; i < cleaned.size(); i++) {
            String label = cleaned.get(i);
            String sent = nextCodes.get(i);
            String dictCode = sent.isEmpty() ? old.codeByLabel.getOrDefault(label, EMPTY) : sent;
            writeValidator.claimCode(dictCode, seenLower);
            insertValue(code, label, nextValues.get(i), sort,
                    old.extByLabel.get(label), dictCode.isEmpty() ? null : dictCode);
            sort += SORT_STEP;
        }
        return new DictView(code, type.getDictName(), cleaned, readRows(code));
    }

    /** 快捷入口单条追加 (CT5 二期 T1, 独立 dict.add 点; 前端 biz/dict.ts dictAppend/keyedDictNext 同语义)。
     *  三分支: keyed 走 INSERT-only 单插 (存量行 id 是资产引用锚点, 一个不动一行不删); coded 只改叫法型
     *  (CODE_BOUND_CODES) / 打款公司 payer 轨拒 SYS-0058; plain 现行全量带标识尾插一条走覆写轨 (plain 行 id
     *  无引用锚点语义, 覆写换 id 无害 —— CT4 前端本就回整表走 saveDictValues 全量覆写合并); 未知 code 由
     *  saveValues 的 requireType 拒 SYS-0030。tag_ 前缀 (tag_project) 三期翻案 CT5 二期 F117 放开, 同落
     *  plain 覆写轨: 标签行 id 无引用锚点语义 (TagService 本就 DELETE+重插全量覆写, 项目侧存标签名文本
     *  不存行 id), 英文标识可选照标签管理页现状 (只填名称可建); 新建字典类型仍拒 tag_ 前缀串键
     *  (DictTypeService SYS-0055 不变, 本方法不再引用)。 */
    @Transactional
    public DictView appendValue(String code, String label, String ident) {
        writeValidator.assertStageValues(code, List.of(label == null ? EMPTY : label));
        if (SystemConstants.KEYED_CODES.contains(code)) {
            return appendKeyed(code, label, ident);
        }
        if (SystemConstants.CODE_BOUND_CODES.contains(code) || SystemConstants.PAYER_CODE.equals(code)
                || "base_expense_category".equals(code)) {
            throw SysConfigErrorCode.DICT_NOT_APPENDABLE.of();
        }
        List<DictRowView> old = readRows(code);
        List<String> labels = old.stream().map(DictRowView::label)
                .collect(Collectors.toCollection(ArrayList::new));
        List<String> codes = old.stream().map(DictRowView::code)
                .collect(Collectors.toCollection(ArrayList::new));
        labels.add(OaTexts.trim(label));
        codes.add(ident == null ? EMPTY : OaTexts.trim(ident));
        return saveValues(code, labels, codes, null);
    }

    /** keyed 快捷追加: INSERT-only —— 存量行原样保留 (id 引用锚点, 拒走覆写/diff 删轨), 新行尾插
     *  (value=label 照 diffSave 新行轨, sort=max+步长); ident 必填 SYS-0057 → 格式 SYS-0052 →
     *  同字典忽略大小写查重 SYS-0056 (现有行码同批入账); label 照 cleanValues 口径查重 SYS-0033;
     *  value 撞存量内部值 SYS-0059 (S2c 同批预检, 残留场景见 DICT_VALUE_CONFLICT)。 */
    private DictView appendKeyed(String code, String label, String ident) {
        SysDictTypeEntity type = requireType(code);
        String trimmedLabel = OaTexts.trim(label);
        String codeIdent = ident == null ? EMPTY : OaTexts.trim(ident);
        if (codeIdent.isEmpty()) {
            throw SysConfigErrorCode.DICT_CODE_REQUIRED.of();
        }
        writeValidator.assertIdentFormat(codeIdent);
        List<SysDictDataEntity> old = dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, code));
        if (old.stream().map(SysDictDataEntity::getDictLabel).anyMatch(trimmedLabel::equals)) {
            throw SysConfigErrorCode.DICT_VALUE_DUPLICATED.of();
        }
        writeValidator.assertAppendValueFree(code, trimmedLabel);
        List<String> seenLower = old.stream().map(SysDictDataEntity::getDictCode)
                .filter(OaTexts::hasText).map(String::toLowerCase)
                .collect(Collectors.toCollection(ArrayList::new));
        writeValidator.claimCode(codeIdent, seenLower);
        int maxSort = old.stream().mapToInt(SysDictDataEntity::getDictSort).max().orElse(0);
        insertValue(code, trimmedLabel, trimmedLabel, maxSort + SORT_STEP, null, codeIdent);
        List<String> labels = old.stream().map(SysDictDataEntity::getDictLabel)
                .collect(Collectors.toCollection(ArrayList::new));
        labels.add(trimmedLabel);
        return new DictView(code, type.getDictName(), labels, readRows(code));
    }

    /** keyed 行级 diff 保存 (keyed 先行刀 S2b; S2c value 影子化, 2026-11-10 生产 SYS-500 根修):
     *  按送入行 id 对账 —— 命中存量 → UPDATE 保行 id (label/code/sort/value 更新, code 送空保留原值;
     *  ext_json 等 null 字段不进 SET); 无 id/未命中 → INSERT (value=label); 存量 id 不在送入集 → 逻辑删
     *  (「已存不可删」由前端抽屉无删除钮拦)。value≡label: 改名残留是撞键祸源, 引用锚行 id / 资产编号
     *  吃 dict_code 快照, value 无独立语义, distinct label 恒不撞 uk; 并发撞库兜底归全局翻译器另立刀。
     *  同批 dict_code 查重照覆写轨 (SYS-0056); 响应 readRows 天然回新表。 */
    private DictView diffSave(String code, SysDictTypeEntity type, List<String> cleaned,
            List<String> nextCodes, List<String> ids) {
        Map<Long, SysDictDataEntity> old = dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                        .eq(SysDictDataEntity::getDictType, code)).stream()
                .collect(Collectors.toMap(SysDictDataEntity::getId, Function.identity(), (a, b) -> a));
        List<String> seenLower = new ArrayList<>();
        List<Long> kept = new ArrayList<>();
        int sort = SORT_STEP;
        for (int i = 0; i < cleaned.size(); i++) {
            String label = cleaned.get(i);
            String sent = nextCodes.get(i);
            SysDictDataEntity exist = i < ids.size() ? old.get(rowId(ids.get(i))) : null;
            if (exist != null) {
                // 查重查生效码 (送空保留原值时原值也进同批账, 与覆写轨同口径)
                String dictCode = sent.isEmpty() ? exist.getDictCode() : sent;
                writeValidator.claimCode(dictCode, seenLower);
                SysDictDataEntity upd = new SysDictDataEntity();
                upd.setId(exist.getId());
                upd.setDictLabel(label);
                upd.setDictCode(dictCode);
                upd.setDictSort(sort);
                // S2c: dict_value 影子化跟随 label (含未改名行, 下次保存自愈历史残留) —— 引用锚是
                // 行 id、资产编号吃 dict_code 快照, value 无独立语义, 同批 distinct label 恒不撞 uk
                upd.setDictValue(label);
                dataMapper.updateById(upd);
                kept.add(exist.getId());
            } else {
                writeValidator.claimCode(sent, seenLower);
                insertValue(code, label, label, sort, null, sent.isEmpty() ? null : sent);
            }
            sort += SORT_STEP;
        }
        List<Long> gone = old.keySet().stream().filter(id -> !kept.contains(id)).toList();
        if (!gone.isEmpty()) {
            dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery()
                    .eq(SysDictDataEntity::getDictType, code).in(SysDictDataEntity::getId, gone));
        }
        return new DictView(code, type.getDictName(), cleaned, readRows(code));
    }

    /** 送入行 id 解析: 空串/非数字 → null (走 INSERT), 不抛 (旧页面缓存等异常输入容错) */
    private Long rowId(String raw) {
        String s = raw == null ? EMPTY : OaTexts.trim(raw);
        if (s.isEmpty()) {
            return null;
        }
        return OaTexts.longOr(s, null);
    }

    /** diff 分支开关: ids 至少一项非空 (全空/缺省 = 前端无行账, 退覆写兼容窗口) */
    private boolean hasRowId(List<String> ids) {
        return ids != null && ids.stream().anyMatch(s -> s != null && !s.isBlank());
    }

    /** 覆写后回读该字典全部行 (sort 序) 出回行列表: id=行主键 (Long 出 JSON 串), code 空出空串照 DICT 读侧 c 口径 */
    private List<DictRowView> readRows(String code) {
        return dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                        .eq(SysDictDataEntity::getDictType, code)
                        .orderByAsc(SysDictDataEntity::getDictSort).orderByAsc(SysDictDataEntity::getId))
                .stream()
                .map(d -> new DictRowView(d.getId(), d.getDictLabel(), d.getDictValue(),
                        d.getDictCode() == null ? EMPTY : d.getDictCode()))
                .toList();
    }

    private SysDictTypeEntity requireType(String code) {
        return SysConfigErrorCode.DICT_TYPE_NOT_FOUND.require(typeMapper.selectOne(
                Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, code)));
    }

    private List<String> cleanValues(List<String> values) {
        if (CollectionUtils.isEmpty(values)) {
            return List.of();
        }
        List<String> cleaned = values.stream().map(v -> v == null ? EMPTY : OaTexts.trim(v)).toList();
        if (cleaned.stream().anyMatch(String::isEmpty)) {
            throw SysConfigErrorCode.DICT_VALUE_BLANK.of();
        }
        if (cleaned.stream().distinct().count() != cleaned.size()) {
            throw SysConfigErrorCode.DICT_VALUE_DUPLICATED.of();
        }
        return cleaned;
    }

    /** 标签保留轨: label→标识符 (TagService 全量覆写时同 label 保留原 dict_value) */
    Map<String, String> labelToValue(String code) {
        Map<String, String> map = new LinkedHashMap<>();
        for (SysDictDataEntity d : dataMapper.selectList(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, code))) {
            map.putIfAbsent(d.getDictLabel(), d.getDictValue());
        }
        return map;
    }

    /**
     * 标签/打款公司写链共用的行插入 (dict_value 由调用方决定: 标签传标识符, 打款公司 ext_json 传扩展;
     * dictCode 仅字典抽屉轨传, 标签/打款公司两轨标识住 dict_value 不走本列)。
     */
    void insertValue(String code, String label, String value, int sort, String extJson, String dictCode) {
        SysDictDataEntity row = new SysDictDataEntity();
        row.setDictType(code);
        row.setDictLabel(label);
        row.setDictValue(value);
        row.setDictCode(dictCode);
        row.setDictSort(sort);
        row.setStatus(DictService.STATUS_ENABLED);
        row.setIsDefault(Boolean.FALSE);
        row.setExtJson(extJson);
        dataMapper.insert(row);
    }
}
