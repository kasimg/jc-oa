package com.jc.oa.project.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.mapper.PrjDictRefMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 环节计价配置面共享小件: 入参数组归一 (trim 去空白去重保序) + 字典值集 (启用行)。
 * 校验规则外置 {@link com.jc.oa.project.service.ProjectPricingConfigValidator}。
 */
public final class PricingConfigSupport {

    private PricingConfigSupport() {
    }

    /** 入参数组归一: trim 去空白项去重保序 (stages / factorCodes 共用) */
    public static List<String> stageList(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String s : raw) {
            String v = OaTexts.trim(s);
            if (!v.isEmpty() && !out.contains(v)) {
                out.add(v);
            }
        }
        return out;
    }

    /** 字典值集 (启用行; 与前端 DICT snapshot 同源口径) */
    public static Set<String> dictValues(PrjDictRefMapper dictMapper, String dictType) {
        Set<String> out = new HashSet<>();
        for (String value : dictMapper.values(dictType)) {
            if (value != null && !value.isBlank()) {
                out.add(OaTexts.trim(value));
            }
        }
        return out;
    }
}
