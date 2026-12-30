package com.jc.oa.msg.notify;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.UserPointsSource;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * POINT 受众: 持权限点的启用账号 (audience_param = 权限点)。
 * 点集单源 {@link UserPointsSource} —— 与写闸判定同一份, 不会出现「能审却收不到」。
 */
@Component
@RequiredArgsConstructor
public class PointHolderAudienceSource implements AudienceSource {

    private final UserPointsSource userPointsSource;

    @Override
    public String code() {
        return NotifyConstants.AUDIENCE_POINT;
    }

    @Override
    public List<Long> resolve(String param, Map<String, Object> scope) {
        return OaTexts.hasText(param) ? userPointsSource.holdersOf(param) : List.of();
    }
}
