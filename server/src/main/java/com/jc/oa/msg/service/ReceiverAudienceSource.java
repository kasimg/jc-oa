package com.jc.oa.msg.service;

import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * RECEIVERS 受众: 收件人由事件方现算后放进 scope (任务中心按「这一行的目标人/发起人」取人)。
 *
 * <p>与 INITIATOR/POINT/ADMIN 的区别: 那几种受众能从业务行或角色反推, 任务的收件人是
 * 逐行决定的 (一条任务一条消息), 反推不了 —— 与其在受众解析器里 join 业务表, 不如让调用方
 * 把 id 交给 scope, 受众解析器保持「只解析、不查库」的形态。</p>
 */
@Component
public class ReceiverAudienceSource implements AudienceSource {

    @Override
    public String code() {
        return NotifyConstants.AUDIENCE_RECEIVERS;
    }

    @Override
    public List<Long> resolve(String param, Map<String, Object> scope) {
        Object raw = scope.get(NotifyConstants.SCOPE_RECEIVER_IDS);
        if (!(raw instanceof List<?> list)) {
            return List.of();
        }
        return list.stream().filter(Long.class::isInstance).map(Long.class::cast).toList();
    }
}
