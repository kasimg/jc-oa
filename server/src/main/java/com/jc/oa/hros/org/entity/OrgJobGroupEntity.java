package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 职级分组 (V127 hros_job_group) —— 三层之中 (挂在通道下, 职级可空挂分组)。
 * 分组删除前须清空其下职级 (写服务拦截)。
 */
@Getter
@Setter
@TableName("hros_job_group")
public class OrgJobGroupEntity extends BaseEntity {

    /** 分组名称 (同一通道内未删行唯一) */
    private String name;

    /** 所属通道 id (hros_job_channel) */
    private Long supChannelId;

    /** 排序 */
    private Integer sort;
}
