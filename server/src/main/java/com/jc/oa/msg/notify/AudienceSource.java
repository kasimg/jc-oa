package com.jc.oa.msg.notify;

import java.util.List;
import java.util.Map;

/**
 * 受众解析器: 把语义受众解析成 sys_user.id 集合 (只解析人, 不碰渠道地址)。
 * 渠道地址映射由 {@link NotifyChannelWriter} 负责 —— 换渠道不改受众。
 */
public interface AudienceSource {

    /** 路由行 audience_code 的值 */
    String code();

    /**
     * @param param 路由行 audience_param (POINT 受众 = 权限点; 其余可空)
     * @param scope 业务事件 scope (initiatorId/initiatorName/supplierId/projectId)
     */
    List<Long> resolve(String param, Map<String, Object> scope);
}
