package com.jc.oa.base.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地档案 (V219 base_info; V221 起名称自有列、挂接节点可空):
 * dept_id 非空时与组织树边界节点 (category ∈ 5/6/7) 一一对应, partial unique 兜死一对一;
 * 开支统计的挂靠锚点。未挂接 = 无边界无域限 (读侧行级随行放行)。
 */
@Getter
@Setter
@TableName("base_info")
public class BaseInfoEntity extends BaseEntity {

    /** 组织树边界节点 id (可空 = 未挂接; dept_id deleted=false 内唯一) */
    private Long deptId;

    /** 基地编码 (deleted=false 内唯一; V221 起可留空由服务端生成) */
    private String code;

    /** 基地名称 (V221 自有列; 存量行回填自挂接节点名) */
    private String name;

    /** 状态: 1 启用 / 2 停用 (BaseStatusEnum) */
    private Integer status;

    /** 备注 */
    private String remark;

    /** 是否启用基地经营核算 (默认 FALSE; 开启须满足边界节点三互斥校验) */
    private Boolean operatingEnabled;
}
