package com.jc.oa.settle.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import lombok.Getter;
import lombok.Setter;

/**
 * 经营看板个人常用视图 (V389 operating_saved_view): 按会话用户隔离保存筛选 JSON;
 * 逻辑删; 同用户同名在用视图唯一.
 */
@Getter
@Setter
@TableName(value = "operating_saved_view", autoResultMap = true)
public class OperatingSavedViewEntity extends BaseEntity {

    /** 会话用户 id (隔离键; 服务端从会话取, 不信前端) */
    private Long userId;

    /** 视图名称 (个人内唯一) */
    private String name;

    /** 筛选条件 JSON 对象 (key/value 字符串; 与经营看板查询串同源) */
    @TableField(value = "filters_json", typeHandler = JsonbTypeHandler.class)
    private String filtersJson;
}
