package com.jc.oa.system.config.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 字典类型 (V1 sys_dict_type)。dict_type = 抓包 DICT 的键名 (camelCase, 如 payWay)。
 */
@Getter
@Setter
@TableName("sys_dict_type")
public class SysDictTypeEntity extends BaseEntity {

    private String dictName;

    private String dictType;

    /** 0 启用 1 停用 */
    private Integer status;

    private String remark;
}
