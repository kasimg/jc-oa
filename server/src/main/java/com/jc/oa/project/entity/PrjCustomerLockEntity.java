package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 项目所属客户永久锁定事实 (V443 prj_customer_lock, append-only): 首次出现生产/业务事实即记一行,
 * 后续删除记录或归零不解锁. 唯一键 (project_id, lock_type) 保证同类型只一条.
 */
@Getter
@Setter
@TableName("prj_customer_lock")
public class PrjCustomerLockEntity extends AppendOnlyEntity {

    /** 项目 id (prj_project.id) */
    private Long projectId;

    /** 锁定事实类型 (ProjectCustomerLockTypeEnum.code) */
    private String lockType;

    /** 事实来源通道 (审计用) */
    private String source;
}
