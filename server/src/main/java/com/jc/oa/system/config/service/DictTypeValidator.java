package com.jc.oa.system.config.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.entity.SysDictTypeEntity;
import com.jc.oa.system.config.mapper.SysDictTypeMapper;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 字典类型轨校验闸 (红线 I 节 24: 规则块外置, {@link DictTypeService} 只留单行委托):
 * 新建的编码格式/查重/tag_ 前缀三道闸, 改名的取行与 tag_ 前缀闸。名称不查重 —— 与新建同口径,
 * dict_name 本无唯一约束, 重名不影响按编码引用的任何逻辑。
 */
@Component
@RequiredArgsConstructor
public class DictTypeValidator {

    private static final Pattern TYPE_CODE_RE = Pattern.compile(SystemConstants.DICT_TYPE_PATTERN);

    private final SysDictTypeMapper typeMapper;

    /** 新建闸: 编码格式 SYS-0052 → tag_ 前缀 SYS-0055 → 编码查重 SYS-0054; 回修剪后的编码 */
    public String checkCreate(String dictType) {
        String code = OaTexts.trim(dictType);
        if (!TYPE_CODE_RE.matcher(code).matches()) {
            throw SysConfigErrorCode.DICT_CODE_INVALID.of(code);
        }
        checkPrefixReserved(code);
        if (typeMapper.selectCount(Wrappers.<SysDictTypeEntity>lambdaQuery()
                .eq(SysDictTypeEntity::getDictType, code)) > 0) {
            throw SysConfigErrorCode.DICT_TYPE_EXISTS.of();
        }
        return code;
    }

    /** 改名闸: 取行 SYS-0030 → tag_ 前缀 SYS-0055 (名称即标签分类的业务键, 见 TagService.requireTagType) */
    public SysDictTypeEntity requireRenamable(String dictType) {
        String code = OaTexts.trim(dictType);
        SysDictTypeEntity row = SysConfigErrorCode.DICT_TYPE_NOT_FOUND.require(typeMapper.selectOne(
                Wrappers.<SysDictTypeEntity>lambdaQuery().eq(SysDictTypeEntity::getDictType, code)));
        checkPrefixReserved(code);
        return row;
    }

    /** tag_ 前缀保留给标签轨 (名称被 TagService 当业务键用, 改名会让标签维护失联) */
    private void checkPrefixReserved(String code) {
        if (code.startsWith(DictService.TAG_PREFIX)) {
            throw SysConfigErrorCode.DICT_TYPE_PREFIX_RESERVED.of();
        }
    }
}
