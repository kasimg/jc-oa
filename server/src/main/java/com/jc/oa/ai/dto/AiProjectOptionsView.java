package com.jc.oa.ai.dto;

import java.util.List;

/**
 * 项目业务选项壳: 客户环节 (prj_customer_stage live 行) / 数据类型 / 计价单位
 * (后两者 = sys_dict_data 指定 dict_type 启用行, 出 {value,label})。
 */
public record AiProjectOptionsView(List<CustomerStage> customerStages,
        List<DictOption> dataTypes, List<DictOption> units) {

    /** 客户环节项 (stages = 执行环节值数组) */
    public record CustomerStage(String id, String name, List<String> stages, int sortNo) {
    }

    /** 字典选项项 */
    public record DictOption(String value, String label) {
    }
}
