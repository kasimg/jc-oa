package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 打卡 WiFi 台账 (V144 hros_att_card_wifi): ssid + mac 未删行内唯一。
 * 结构照企微 card_wifi 必填链取证 (recon probe: POST 必填 ssid/mac)。
 */
@Getter
@Setter
@TableName("hros_att_card_wifi")
public class AttendanceCardWifiEntity extends BaseEntity {

    /** WiFi 名称 */
    private String ssid;

    /** MAC 地址 (与 ssid 成对唯一) */
    private String mac;

    /** 所属打卡点引用 (hros_att_card_point.id, 台账语义可空; V297 一地点多 WiFi, App 匹配仅取非空行)。
     *  ALWAYS: 整单覆盖须能置 null (取消挂接), 默认 NOT_NULL 会跳过 null 使 unlink 静默失效 (照 CusContract 先例) */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Long cardPointId;
}
