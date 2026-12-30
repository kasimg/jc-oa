package com.jc.oa.project.mapping;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.dto.ComboTemplateView;
import com.jc.oa.project.dto.CustomerStageView;
import com.jc.oa.project.dto.FactorView;
import com.jc.oa.project.entity.PrjComboTemplateEntity;
import com.jc.oa.project.entity.PrjCustomerStageEntity;
import com.jc.oa.project.entity.PrjFactorEntity;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;

/** 环节计价配置面只读投影 (纯函数 entity → view, 读链单源)。 */
public final class PricingConfigMapping {

    private PricingConfigMapping() {
    }

    public static CustomerStageView stageView(PrjCustomerStageEntity e) {
        return new CustomerStageView(String.valueOf(e.getId()), OaTexts.text(e.getName()),
                ProjectMapping.parseList(e.getStages()), e.getSortNo() == null ? 0 : e.getSortNo());
    }

    public static FactorView factorView(PrjFactorEntity e) {
        return new FactorView(String.valueOf(e.getId()), OaTexts.text(e.getCode()), OaTexts.text(e.getLabel()),
                OaTexts.text(e.getDictType()), OaTexts.blankToNull(e.getSemantic()),
                e.getSortNo() == null ? 0 : e.getSortNo(), !Boolean.FALSE.equals(e.getActive()),
                seedFactor(OaTexts.text(e.getCode())));
    }

    public static ComboTemplateView templateView(PrjComboTemplateEntity e) {
        return new ComboTemplateView(String.valueOf(e.getId()), OaTexts.text(e.getName()),
                stringList(e.getFactorCodes()), e.getSortNo() == null ? 0 : e.getSortNo(),
                seedTemplate(OaTexts.text(e.getName())));
    }

    /** 种子因子 (数据类型/计价单位) 锁改删 */
    public static boolean seedFactor(String code) {
        return ProjectConstants.FACTOR_CODE_DATA_TYPE.equals(code)
                || ProjectConstants.FACTOR_CODE_UNIT.equals(code);
    }

    /** 默认模板「数据类型×单位」锁改删 */
    public static boolean seedTemplate(String name) {
        return ProjectConstants.DEFAULT_TEMPLATE_NAME.equals(OaTexts.trim(name));
    }


    /** 入参因子值归一: 键值 trim, 空值丢弃 */
    public static Map<String, String> normalizeVals(Map<String, String> raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, String> e : raw.entrySet()) {
            String code = OaTexts.trim(e.getKey());
            String value = OaTexts.trim(e.getValue());
            if (!code.isEmpty() && !value.isEmpty()) {
                out.put(code, value);
            }
        }
        return out;
    }

    /** JSONB 因子值 → Map (坏/空归空表) */
    public static Map<String, String> parseVals(String json) {
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : ProjectMapping.parseMap(json).entrySet()) {
            String value = e.getValue() == null ? OaConstants.EMPTY : OaTexts.trim(e.getValue().toString());
            String key = e.getKey() == null ? OaConstants.EMPTY : OaTexts.trim(e.getKey());
            if (!key.isEmpty() && !value.isEmpty()) {
                out.put(key, value);
            }
        }
        return out;
    }

    /** JSONB 字符串数组 → List<String> (坏/空值归空表, 元素 trim 去空白项) */
    public static List<String> stringList(String json) {
        List<String> out = new ArrayList<>();
        for (Object o : ProjectMapping.parseList(json)) {
            String text = o == null ? OaConstants.EMPTY : OaTexts.trim(o.toString());
            if (!text.isEmpty()) {
                out.add(text);
            }
        }
        return out;
    }
}
