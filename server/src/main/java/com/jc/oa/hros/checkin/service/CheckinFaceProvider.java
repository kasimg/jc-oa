package com.jc.oa.hros.checkin.service;

import java.math.BigDecimal;
import java.util.Optional;

/**
 * 打卡人脸通道 (能力契约, 本刀立; 真活体接百度 V3 时加第三实现)。
 *
 * <p>两能力: 1:1 比对 + 静态活体检测。实现经 {@code oa.face.provider} 切换 ——
 * mock (默认, 相似度/活体恒通过, 链路点亮) / tencent (真比对, 活体不提供)。</p>
 *
 * <p>降级契约: {@link #available()} false = 人脸/活体段整体跳过 (facePass/livenessPass 出 null,
 * 不参与判定); compare/detectLiveness 返回 empty = 本次不比对 (技术故障不把人挡在门外)。
 * 相似度统一 0.0000~1.0000 (分制换算归实现内部)。</p>
 */
public interface CheckinFaceProvider {

    /** 通道是否可用 (mock 恒可用; 云通道 = 密钥齐备) */
    boolean available();

    /** 1:1 比对: 底片与现场照的比对规格件 → 相似度 (0.0000~1.0000); empty = 本次不比对 */
    Optional<BigDecimal> compare(byte[] baseline, byte[] candidate);

    /** 静态活体: 现场照比对规格件 → 通过与否; empty = 通道不提供或本次不参与判定 */
    Optional<Boolean> detectLiveness(byte[] candidate);

    /** 相似度是否达到放行阈值 (阈值口径单源 = oa.faceThreshold, 云端 Score 0~100 制) */
    boolean pass(BigDecimal similarity);
}
