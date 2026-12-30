package com.jc.oa.hros.checkin.service;

import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.checkin.CheckinConstants;
import com.jc.oa.hros.checkin.CheckinProps;
import java.math.BigDecimal;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Mock 人脸通道 (oa.face.provider=mock, 默认): 相似度恒 0.92 通过、活体恒通过 ——
 * 底片派生落盘/底片入库/逐次比对/活体结论/落库回显全链路真实跑通, 只是比对值不真。
 * 接百度 V3 前的链路点亮位; 每次比对留 debug 日志, 线上误用一眼可辨。
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "oa.face.provider", havingValue = "mock", matchIfMissing = true)
public class CheckinFaceMockProvider extends AbstractCheckinFaceProvider {

    public CheckinFaceMockProvider(OaProps props, CheckinProps checkinProps) {
        super(props);
        this.checkinProps = checkinProps;
    }

    private final CheckinProps checkinProps;

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public Optional<BigDecimal> compare(byte[] baseline, byte[] candidate) {
        log.debug(CheckinConstants.LOG_FACE_MOCK, checkinProps.mockSimilarity());
        return Optional.of(checkinProps.mockSimilarity());
    }

    @Override
    public Optional<Boolean> detectLiveness(byte[] candidate) {
        return Optional.of(Boolean.TRUE);
    }
}
