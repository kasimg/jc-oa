package com.jc.oa.system.config.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.dto.TagGroupView;
import com.jc.oa.system.config.dto.TagValueView;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.system.config.service.DictService;
import com.jc.oa.common.base.OaTexts;

/**
 * 标签维护服务 (系统配置-标签管理; 契约 docs/api-contracts/system.md §2)。
 *
 * <p>标签分类住在 tag_ 前缀的字典类型里 (V5 约定), 页面用的是分类显示名 = dict_name,
 * 所以本服务先按名字定位类型, 再走与字典抽屉同一套「全量覆写」写法。
 * 标识符落 dict_value: 名称随时能改、标识符一经保存不再改的凭据就在这一列。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TagService {

    private final DictService dictService;
    private final DictWriteService dictWriteService;
    private final SysDictDataMapper dataMapper;

    /** 标签维护保存: 全量覆写该分类的标签值 (顺序即展示顺序, 空列表=清空) */
    @Transactional
    public TagGroupView save(String cat, List<TagValueView> values) {
        SysDictTypeEntity type = requireTagType(cat);
        String code = type.getDictType();
        List<TagValueView> cleaned = cleanTags(values);
        Map<String, String> preserved = dictWriteService.labelToValue(code);
        dataMapper.delete(Wrappers.<SysDictDataEntity>lambdaQuery().eq(SysDictDataEntity::getDictType, code));
        int sort = DictService.SORT_STEP;
        List<TagValueView> saved = new ArrayList<>();
        for (TagValueView item : cleaned) {
            String label = item.t();
            String value = !label.equals(item.v()) && !item.v().isBlank()
                    ? item.v() : preserved.getOrDefault(label, label);
            dictWriteService.insertValue(code, label, value, sort, null, null);
            saved.add(new TagValueView(value, label));
            sort += DictService.SORT_STEP;
        }
        log.info(SystemConstants.LOG_TAG_SAVE, cat, saved.size());
        return new TagGroupView(type.getDictName(), saved);
    }

    /** 按分类显示名定位 tag_ 前缀字典类型 (本仓不提供新建分类入口, 对不上即拒) */
    private SysDictTypeEntity requireTagType(String cat) {
        String name = clean(cat);
        for (Map.Entry<String, SysDictTypeEntity> entry : dictService.enabledTypes().entrySet()) {
            if (entry.getKey().startsWith(DictService.TAG_PREFIX)
                    && name.equals(entry.getValue().getDictName())) {
                return entry.getValue();
            }
        }
        throw SysConfigErrorCode.TAG_CAT_NOT_FOUND.of();
    }

    /** 校验序: 名称必填 → 名称不重复 → 标识符不重复 (大小写不敏感, 与前端 tagsNext 同判据) */
    private List<TagValueView> cleanTags(List<TagValueView> values) {
        List<TagValueView> cleaned = (values == null ? List.<TagValueView>of() : values).stream()
                .map(item -> new TagValueView(clean(item == null ? EMPTY : item.v()),
                        clean(item == null ? EMPTY : item.t())))
                .toList();
        if (cleaned.stream().anyMatch(item -> item.t().isEmpty())) {
            throw SysConfigErrorCode.DICT_VALUE_BLANK.of();
        }
        if (cleaned.stream().map(TagValueView::t).distinct().count() != cleaned.size()) {
            throw SysConfigErrorCode.DICT_VALUE_DUPLICATED.of();
        }
        long used = cleaned.stream().filter(item -> !item.v().isEmpty()).count();
        if (cleaned.stream().filter(item -> !item.v().isEmpty())
                .map(item -> item.v().toLowerCase(Locale.ROOT)).distinct().count() != used) {
            throw SysConfigErrorCode.TAG_NAME_EXISTS.of();
        }
        return cleaned;
    }

    private String clean(String raw) {
        return raw == null ? EMPTY : OaTexts.trim(raw);
    }
}
