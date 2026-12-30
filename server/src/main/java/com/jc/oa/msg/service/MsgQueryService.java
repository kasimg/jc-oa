package com.jc.oa.msg.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.msg.MsgConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.msg.dto.MsgRowView;
import com.jc.oa.msg.entity.SysMessageEntity;
import com.jc.oa.msg.entity.SysMessageStatusEntity;
import com.jc.oa.msg.mapper.SysMessageMapper;
import com.jc.oa.msg.mapper.SysMessageStatusMapper;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * msg 读服务 —— 唯一读轨 = {@code GET /api/messages} (MsgReadController; 契约 message.md §1)。
 * 组装: receiver_id = 当前会话人 AND 接收侧未软删, created_at DESC + id DESC
 * (rewrite SysMessageMapper.pageForUser 排序照抄); 行形状照原站 oa-index.js notify
 * 构造器键集 {id,type,title,body,link,to,at,createdAt,read}; read 由接收侧 status.read_at
 * 现算 (无 status 行 = 未读, 契约 §5-B5); at 服务端现算中文相对时间 (契约 §5-B2);
 * to = 本行收件人 username 单元素数组 (契约 §5-B3)。
 */
@Transactional(readOnly = true)
@Service
public class MsgQueryService {

    private final SysMessageMapper messageMapper;
    private final SysMessageStatusMapper statusMapper;

    public MsgQueryService(SysMessageMapper messageMapper, SysMessageStatusMapper statusMapper) {
        this.messageMapper = messageMapper;
        this.statusMapper = statusMapper;
    }

    /** 读端点用: 同一装配的行 View 直出 (GET /api/messages 唯一读轨) */
    public List<MsgRowView> msgViews() {
        return assemble();
    }

    /** 当前登录人视角的消息装配 (receiver 过滤 + 接收侧未软删, created_at DESC + id DESC) */
    private List<MsgRowView> assemble() {
        Long userId = ActorUtils.idOrNull();
        if (userId == null) {
            return List.of();
        }
        List<SysMessageEntity> rows = messageMapper.selectList(Wrappers.<SysMessageEntity>lambdaQuery()
                .eq(SysMessageEntity::getReceiverId, userId)
                .orderByDesc(SysMessageEntity::getCreatedAt)
                .orderByDesc(SysMessageEntity::getId));
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, SysMessageStatusEntity> statuses = statusMapper.selectList(Wrappers.<SysMessageStatusEntity>lambdaQuery()
                        .eq(SysMessageStatusEntity::getUserId, userId)).stream()
                .collect(Collectors.toMap(SysMessageStatusEntity::getMessageId, Function.identity(), (a, b) -> a));
        String username = ActorUtils.usernameOrNull();
        LocalDateTime now = OaTime.now();
        return rows.stream()
                .filter(r -> {
                    SysMessageStatusEntity s = statuses.get(r.getId());
                    return s == null || s.getHiddenAt() == null;
                })
                .map(r -> rowOf(r, statuses.get(r.getId()), username, now))
                .collect(Collectors.toList());
    }

    /** 单行组装 (契约 §1 逐键): read 由 read_at 现算, 无 status 行 = 未读 */
    private MsgRowView rowOf(SysMessageEntity r, SysMessageStatusEntity status, String username, LocalDateTime now) {
        return new MsgRowView(r.getId(),
                r.getMsgType() == null ? EMPTY : r.getMsgType(),
                r.getTitle() == null ? EMPTY : r.getTitle(),
                r.getContent() == null ? EMPTY : r.getContent(),
                r.getJumpUrl() == null ? EMPTY : r.getJumpUrl(),
                List.of(username == null ? EMPTY : username),
                relativeAt(r.getCreatedAt(), now),
                r.getCreatedAt() == null ? EMPTY : OaTime.ISO.format(r.getCreatedAt()),
                status != null && status.getReadAt() != null);
    }


    /** 相对时间中文文案 (契约 §5-B2): 刚刚/N 分钟前/N 小时前/N 天前, ≥30 天落日期 */
    static String relativeAt(LocalDateTime createdAt, LocalDateTime now) {
        if (createdAt == null) {
            return EMPTY;
        }
        long seconds = Duration.between(createdAt, now).getSeconds();
        if (seconds < 60) {
            return MsgConstants.TIME_JUST_NOW;
        }
        if (seconds < 3600) {
            return String.format(MsgConstants.FMT_MIN_AGO, seconds / 60);
        }
        if (seconds < 86400) {
            return String.format(MsgConstants.FMT_HOUR_AGO, seconds / 3600);
        }
        long days = seconds / 86400;
        if (days < 30) {
            return String.format(MsgConstants.FMT_DAY_AGO, days);
        }
        return createdAt.format(OaTime.DATE);
    }
}
