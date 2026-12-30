package com.jc.oa.project.dto;

import java.util.List;

/** 客户环节字典行出参 ({id,name,stages[],sortNo})。 */
public record CustomerStageView(String id, String name, List<Object> stages, int sortNo) {
}
