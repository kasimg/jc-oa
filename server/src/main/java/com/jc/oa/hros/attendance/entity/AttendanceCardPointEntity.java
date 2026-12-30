package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 打卡地点台账 (V144 hros_att_card_point): 名称/详细地址/有效范围米/经纬度。
 * 结构照企微 card_point 必填链取证 (recon probe: POST 必填 name/address_name/
 * card_range/longitude/latitude); 打卡写侧仅做引用落列, 不做真实距离判定 (无 GPS)。
 */
@Getter
@Setter
@TableName("hros_att_card_point")
public class AttendanceCardPointEntity extends BaseEntity {

    /** 地点名称 (未删行内唯一, ATT-1053) */
    private String name;

    /** 详细地址 */
    private String addressName;

    /** 有效打卡范围 (米, ≥1) */
    private Integer cardRangeM;

    /** 经度 */
    private BigDecimal longitude;

    /** 纬度 */
    private BigDecimal latitude;

    /** 组织工作地点引用 (hros_work_place.id, 台账语义可空; V297 组织页签打卡配置联动) */
    private Long workPlaceId;
}
