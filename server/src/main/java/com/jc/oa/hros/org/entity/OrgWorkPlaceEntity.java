package com.jc.oa.hros.org.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作地点 (V130 hros_work_place) —— name/address/province_id 必填, city_id 可空 (§7.7)。
 * 区划列存 GB/T 2260 码 (原站内部区划 id 体系不可观测, 偏离见 V130 头注)。
 */
@Getter
@Setter
@TableName("hros_work_place")
public class OrgWorkPlaceEntity extends BaseEntity {

    /** 地点名称 */
    private String name;

    /** 详细地址 (原站 create 必填) */
    private String address;

    /** 省份码 (GB/T 2260) */
    private String provinceId;

    /** 城市码 (GB/T 2260, 可空) */
    private String cityId;

    /** 全局排序 */
    private Integer sort;
}
