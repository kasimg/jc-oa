package com.jc.oa.system.config.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.system.SystemConstants;
import com.jc.oa.system.config.SysConfigErrorCode;
import com.jc.oa.system.config.entity.SysDictDataEntity;
import com.jc.oa.system.config.mapper.SysDictDataMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 字典写侧校验闸 (红线 I 节 24: 规则块外置, *Service 只留单行委托; 自 DictWriteService 拆出,
 * FileLength 300 拆类先例): 标识格式 SYS-0052 / 同批标识查重 SYS-0056 / 撞值预检 SYS-0059
 * (S2c, 2026-11-10 生产 SYS-500 根修 —— 新行 value=label 回落撞存量内部值转业务码, 并发撞库
 * 兜底归全局翻译器另立刀)。
 */
@Component
@RequiredArgsConstructor
public class DictWriteValidator {

    private static final Pattern DICT_CODE_RE = Pattern.compile(SystemConstants.DICT_CODE_PATTERN);

    private final SysDictDataMapper dataMapper;

    /** 逐项校验英文标识: 非 null 截断到 values 长度 (短处按空), 非空项过格式正则 (SYS-0052, CT1) */
    public List<String> cleanCodes(List<String> codes, int size) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            String c = codes != null && i < codes.size() && codes.get(i) != null ? OaTexts.trim(codes.get(i)) : EMPTY;
            if (!c.isEmpty() && !DICT_CODE_RE.matcher(c).matches()) {
                throw SysConfigErrorCode.DICT_CODE_INVALID.of(c);
            }
            out.add(c);
        }
        return out;
    }

    /** 同批重复 (忽略大小写) 统一查 dict_code —— 全轨一处兜 (S2 并轨, SYS-0056); 跨批并发 uk 兜底 */
    public void claimCode(String dictCode, List<String> seenLower) {
        if (!OaTexts.hasText(dictCode)) {
            return;
        }
        String lower = dictCode.toLowerCase();
        if (seenLower.contains(lower)) {
            throw SysConfigErrorCode.DICT_CODE_EXISTS.of(dictCode);
        }
        seenLower.add(lower);
    }

    /** 快捷追加标识格式闸 (CT1/SYS-0052; 与覆写轨 cleanCodes 同 regex 单源) */
    public void assertIdentFormat(String ident) {
        if (!DICT_CODE_RE.matcher(ident).matches()) {
            throw SysConfigErrorCode.DICT_CODE_INVALID.of(ident);
        }
    }

    /** 执行环节 (acceptStage) 值不能带 +/＋: 复合环节须拆成原子环节分别维护 */
    public void assertStageValues(String code, List<String> values) {
        if (!SystemConstants.ACCEPT_STAGE.equals(code)) {
            return;
        }
        for (String value : values) {
            String v = OaTexts.trim(value);
            if (v.indexOf('+') >= 0 || v.indexOf('＋') >= 0) {
                throw SysConfigErrorCode.STAGE_PLUS_INVALID.of(v);
            }
        }
    }

    /** 快捷追加闸 (S2c): 新 label 撞同字典存量内部值 (改名残留形) → SYS-0059, 不再裸 DuplicateKey SYS-500 */
    public void assertAppendValueFree(String code, String label) {
        Long hit = dataMapper.selectCount(Wrappers.<SysDictDataEntity>lambdaQuery()
                .eq(SysDictDataEntity::getDictType, code).eq(SysDictDataEntity::getDictValue, label));
        if (hit != null && hit > 0) {
            throw SysConfigErrorCode.DICT_VALUE_CONFLICT.of(label);
        }
    }

    /** 覆写轨批内撞值闸 (S2c): 本轨 delete-then-insert 同事务只对同批, distinct label 不保证 distinct
     *  value —— A 行保留的旧 value 撞 B 行 label 回落 (改名残留场景) → SYS-0059 点名冲突行 */
    public void assertBatchValueFree(List<String> labels, List<String> values) {
        List<String> seen = new ArrayList<>();
        for (int i = 0; i < values.size(); i++) {
            if (seen.contains(values.get(i))) {
                throw SysConfigErrorCode.DICT_VALUE_CONFLICT.of(labels.get(i));
            }
            seen.add(values.get(i));
        }
    }
}
