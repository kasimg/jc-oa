package com.jc.oa.common.trail.dto;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.trail.enums.TrailSourceEnum;

/**
 * 留痕操作来源: 人工操作 (取会话主体) 或系统触发 (定时/OCR/跑批等系统标识)。
 */
public record TrailActorInput(String source, Long actorId, String actorName) {

    /** 当前会话操作人 (业务域写端点默认传这个) */
    public static TrailActorInput currentUser() {
        return new TrailActorInput(TrailSourceEnum.USER.code(), ActorUtils.idOrNull(),
                ActorUtils.nicknameOrSystem());
    }

    public static TrailActorInput user(Long actorId, String actorName) {
        return new TrailActorInput(TrailSourceEnum.USER.code(), actorId, actorName);
    }

    public static TrailActorInput user(String actorName) {
        return user(null, actorName);
    }

    public static TrailActorInput system(String actorName) {
        return new TrailActorInput(TrailSourceEnum.SYSTEM.code(), null,
                actorName == null || actorName.isBlank() ? OaConstants.SYSTEM_NAME : actorName);
    }
}
