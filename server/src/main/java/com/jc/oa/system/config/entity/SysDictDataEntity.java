package com.jc.oa.system.config.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 字典数据 (V1 sys_dict_data + V5 ext_json)。
 * dict_label = 展示值 (系统配置页抽屉编辑的就是它);
 * dict_value = 内部码, 与 label 不同时 DICT 该键改输出 {t,v} 对象数组 (抓包 payWay 形状)。
 */
@Getter
@Setter
@TableName(value = "sys_dict_data", autoResultMap = true)
public class SysDictDataEntity extends BaseEntity {

    private String dictType;

    private String dictLabel;

    private String dictValue;

    /** 英文标识 (V39, CT1): 资产编码取号源, 空=未补填; 与覆写保留轨 dict_value 分列 (见 V39 注) */
    private String dictCode;

    private Integer dictSort;

    /** EP tag 类型 (success/info/warning/danger), 本仓展示不消费 */
    private String tagType;

    private Boolean isDefault;

    /** 0 启用 1 停用 */
    private Integer status;

    private String remark;

    /** jsonb 扩展位: 打款公司 full/addr/tel 等 */
    @TableField(value = "ext_json", typeHandler = JsonbTypeHandler.class)
    private String extJson;
}
