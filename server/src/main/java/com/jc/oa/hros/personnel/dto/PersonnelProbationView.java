package com.jc.oa.hros.personnel.dto;

/** 试用期字典视图 ({id:{text,type,value},name})。 */
public record PersonnelProbationView(PersonnelProbationValueView id, String name) {
}
