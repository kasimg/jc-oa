package com.jc.oa.hros.checkin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * App 打卡记录 (V173 hros_checkin_record) —— append-only: 拒绝也落行, 永不 UPDATE/DELETE
 * (坐标/照片本身就是证据)。与考勤流水 hros_att_punch 物理隔离, 不接班次时段闸。
 * signals = 客户端上报原文 (JSONB 全量快照), reasons = 命中原因码数组 (CheckinReasonEnum.code)。
 */
@Getter
@Setter
@TableName("hros_checkin_record")
public class CheckinRecordEntity extends AppendOnlyEntity {

    private Long employeeId;

    /** 打卡类型 (CheckinTypeEnum: 1上班/2下班) */
    private Integer checkinType;

    /** 打卡时刻 (服务端时钟; timestamptz 经 TimestamptzTypeHandler 折东八区墙钟) */
    private LocalDateTime checkinTime;

    /** 归属日 (checkin_time 按 OaTime 东八区换算物化, 禁前端传) */
    private LocalDate workDate;

    /** 最近打卡点 (hros_att_card_point.id; 无点 = NULL) */
    private Long cardPointId;

    /** 与最近打卡点直线距离 (米; 无坐标 = NULL) */
    private Integer distanceM;

    /** 客户端上报纬度/经度 (原坐标系, 不做转换回写) */
    private BigDecimal lat;

    private BigDecimal lng;

    /** 客户端上报定位精度 (米) */
    private BigDecimal accuracyM;

    /** 坐标系词面 (gcj02 / wgs84) */
    private String coordType;

    /** 定位来源词面 (gps / wifi / cell / network) */
    private String locSource;

    /** 客户端定位时刻 (原样留证) */
    private LocalDateTime locTime;

    /** 设备指纹 (客户端生成, 用于「换设备」比对) */
    private String deviceId;

    /** 请求来源 IP */
    private String ip;

    /** 客户端与服务端时间偏差 (秒; 正 = 客户端快) */
    private Integer timeSkewSec;

    /** 客户端上报原文 (全量信号快照) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String signals;

    /** 判定结论 (CheckinResultEnum: 1通过/2可疑/3拒绝) */
    private Integer result;

    /** 命中原因码数组 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String reasons;

    /** 原图相对路径 (保 EXIF, 不对外分发) */
    private String photoPath;

    /** 缩略图相对路径 (列表展示用) */
    private String thumbPath;

    /** 人脸相似度 0.0000~1.0000 (腾讯云 Score/100; 未比对 = NULL) */
    private BigDecimal faceSimilarity;

    /** 比对结论 (未配置比对 = NULL, 不参与判定) */
    private Boolean facePass;

    /** 静态活体检测结论 (V181; 未执行/通道不提供 = NULL 不参与判定; FALSE = LIVENESS_FAIL 拒绝) */
    private Boolean livenessPass;
}
