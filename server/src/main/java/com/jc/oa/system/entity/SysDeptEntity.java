package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/** 部门树 (V1 sys_dept; 数据范围载体) */
@Getter
@Setter
@TableName("sys_dept")
public class SysDeptEntity extends BaseEntity {

    private Long parentId;

    /** 祖级路径 "0,1,3" */
    private String ancestors;

    private String name;

    private Integer orderNum;

    private String leader;

    private String phone;

    private String email;

    /** 0 启用 1 停用 */
    private Integer status;
}
