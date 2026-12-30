package com.jc.oa.hros.adminass.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 行政资产台账行 (V124 hros_adm_asset; 台账桩: 无采购/盘点/维修流程)。
 * status 1 在用 / 2 闲置 (登记默认) / 3 报废 (终态 ADM-1006) ——
 * 状态列不经 save 写入, 只经 领用/归还/报废 三动作口流转 (建档/编辑不碰状态, 同招聘候选人口径);
 * holder_employee_id 闲置/报废 = null, 在用 = 领用员工 (写侧 ADM-1004 存在性守卫)。
 */
@Getter
@Setter
@TableName("hros_adm_asset")
public class AdminAssetEntity extends BaseEntity {

    /** 资产编号 (未删行内唯一, 写侧 ADM-1002) */
    private String assetNo;

    /** 资产名称 */
    private String assetName;

    /** 类别 1 办公设备 / 2 办公用品 / 3 印章证照 */
    private Integer category;

    /** 状态 1 在用 / 2 闲置 / 3 报废 */
    private Integer status;

    /** 领用员工 id (hros_employee 逻辑外键, 可空) */
    private Long holderEmployeeId;

    /** 备注 (可空) */
    private String remark;
}
