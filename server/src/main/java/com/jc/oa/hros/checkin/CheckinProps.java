package com.jc.oa.hros.checkin;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 打卡防作弊判定阈值 (oa.checkin.*, 改配置重启生效; 台账 server/docs/业务参数配置.md)。
 * 默认值 = 迁移前常量同值, 不配置 = 行为不变。安全注意: 这组键属后端判定线, **永不经 /api/config 下发前端**。
 */
@Validated
@ConfigurationProperties(prefix = "oa.checkin")
public record CheckinProps(

        /** 定位精度上限 (米, 超过 = 可疑) */
        @DefaultValue("100") @DecimalMin("1") BigDecimal accuracyMaxM,

        /** 客户端与服务端时间偏差上限 (秒, 超过 = 可疑) */
        @DefaultValue("120") @Min(1) int timeSkewMaxSec,

        /** 同点聚集判定窗口 (秒) */
        @DefaultValue("60") @Min(1) int crowdWindowSec,

        /** 同点窗口内记录数达到该值 (含本次之前) = 可疑 */
        @DefaultValue("3") @Min(2) long crowdMinCount,

        /** 照片 EXIF 坐标与上报坐标偏差上限 (米, 超过 = 可疑) */
        @DefaultValue("500") @Min(1) int exifMaxDiffM,

        /** 瞬移判定速度上限 (km/h, 与本人上次打卡折算速度超过 = 可疑) */
        @DefaultValue("300") @Min(1) int teleportSpeedKmh,

        /** 打卡间隔下限 (秒, 距本人上一条不足该值 = 拒绝) */
        @DefaultValue("300") @Min(1) int punchIntervalSec,

        /** mock 人脸通道恒过相似度 (oa.face.provider=mock 链路点亮用) */
        @DefaultValue("0.92") @DecimalMin("0") BigDecimal mockSimilarity) {
}
