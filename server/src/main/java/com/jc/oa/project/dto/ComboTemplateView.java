package com.jc.oa.project.dto;

import java.util.List;

/** 组合模板行出参 ({id,name,factorCodes[],sortNo,locked})。locked = 默认模板「数据类型×单位」锁改删。 */
public record ComboTemplateView(String id, String name, List<String> factorCodes, int sortNo, boolean locked) {
}
