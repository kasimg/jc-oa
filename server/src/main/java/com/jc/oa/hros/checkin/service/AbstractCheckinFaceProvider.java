package com.jc.oa.hros.checkin.service;

import com.jc.oa.common.config.OaProps;
import com.jc.oa.hros.checkin.CheckinFaceConstants;
import java.math.BigDecimal;
import lombok.RequiredArgsConstructor;

/**
 * 人脸通道公共基类: 阈值判定单源 (云端 Score 0~100 制折算, 与 oa.faceThreshold 比)。
 */
@RequiredArgsConstructor
public abstract class AbstractCheckinFaceProvider implements CheckinFaceProvider {

    protected final OaProps props;

    @Override
    public boolean pass(BigDecimal similarity) {
        return similarity != null
                && similarity.multiply(CheckinFaceConstants.SCORE_MAX).compareTo(
                        BigDecimal.valueOf(props.faceThreshold())) >= 0;
    }
}
