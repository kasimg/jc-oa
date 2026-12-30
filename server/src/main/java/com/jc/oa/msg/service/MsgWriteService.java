package com.jc.oa.msg.service;

import com.jc.oa.common.base.OaTime;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.msg.MsgErrorCode;
import com.jc.oa.msg.dto.MsgPublishView;
import com.jc.oa.msg.dto.MsgReadView;
import com.jc.oa.msg.entity.SysMessageEntity;
import com.jc.oa.msg.entity.SysMessageStatusEntity;
import com.jc.oa.msg.mapper.MsgUserRefMapper;
import com.jc.oa.msg.mapper.SysMessageMapper;
import com.jc.oa.msg.mapper.SysMessageStatusMapper;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.msg.MsgConstants;
import com.jc.oa.msg.factory.MsgFactory;
import com.jc.oa.common.base.OaTexts;

/**
 * msg 写服务 (契约 message.md §2) —— publish 全员广播 / read-all 幂等置读。
 * publish: 标题必填 (MSG-0001), 不做角色闸口 (照 reim 惯例), 给全部启用账号每人一行
 * (receiver_id NOT NULL 的 V6 模型), 不预建 status 行 (无行 = 未读, §5-B5);
 * read-all: 当前人全部未读置 read_at, 走 mapper 单源 upsert (ON CONFLICT 唯一键仲裁), 幂等 (再点 updated=0)。
 */
@Service
public class MsgWriteService {

    /** 公告 msg_type (V6 种子同 key; category 0 普通) */
    static final String NOTICE_TYPE = MsgConstants.NOTICE_BROADCAST_TYPE;

    private final SysMessageMapper messageMapper;
    private final SysMessageStatusMapper statusMapper;
    private final MsgUserRefMapper userRefMapper;
    private final MsgFactory factory;

    public MsgWriteService(SysMessageMapper messageMapper, SysMessageStatusMapper statusMapper,
            MsgUserRefMapper userRefMapper, MsgFactory factory) {
        this.messageMapper = messageMapper;
        this.statusMapper = statusMapper;
        this.userRefMapper = userRefMapper;
        this.factory = factory;
    }

    /** 发布公告 → {inserted: 收件账号数} */
    @Transactional
    public MsgPublishView publish(String title, String body) {
        if (!OaTexts.hasText(title)) {
            throw MsgErrorCode.TITLE_REQUIRED.of();
        }
        Long senderId = ActorUtils.idOrNull();
        // 全部启用账号 (status 0 启用 + 未软删; 投影在 MsgUserRefMapper.enabledUserIds)
        List<Long> receivers = userRefMapper.enabledUserIds();
        for (Long receiverId : receivers) {
            messageMapper.insert(factory.message(NOTICE_TYPE, title, body, null,
                    receiverId, senderId));
        }
        return new MsgPublishView(receivers.size());
    }

    /**
     * 定向落库原语 (V190 起包私有): 基座 site 渠道的落行实现
     * ({@link SiteMessageChannelWriter} 同包调用), 业务侧一律走
     * {@link NotifyWriteService#send} —— 文案进模板可改、push 可配路由,
     * 不再允许绕过基座直投。
     *
     * <p>空收件集直接回 0 —— 找不到收件人不能让业务主档写入跟着回滚; 收件人去重保序;
     * sender_id 落当前会话人, 会话外 (定时任务等) 落 NULL = 系统触发 (V6 列注释同口径);
     * 不预建 status 行 (§5-B5 无行即未读)。sys_message append-only, 本方法只 insert。</p>
     */
    @Transactional
    int notifyReceivers(List<Long> receiverIds, String msgType, String title,
            String body, String jumpUrl) {
        List<Long> unique = new ArrayList<>(new LinkedHashSet<>(
                receiverIds == null ? List.of() : receiverIds));
        unique.removeIf(Objects::isNull);
        if (unique.isEmpty()) {
            return 0;
        }
        Long senderId = ActorUtils.idOrNull();
        for (Long receiverId : unique) {
            messageMapper.insert(factory.message(msgType, title, body, jumpUrl,
                    receiverId, senderId));
        }
        return unique.size();
    }

    /**
     * 单条已读 → {updated: 0|1}。
     * 只动自己的行: 行不存在 / 不是发给当前人的 / 已被隐藏 三种一律 MSG-0002 (读侧
     * receiver_id = me AND hidden_at IS NULL 同一口径, 视角隔离不泄露他人行的存在);
     * 置读走 mapper 单源 upsert (无行 insert / 未读行置 read_at / 已读行幂等回 0),
     * 并发同条已读由唯一键仲裁, 不再撞 uk_sys_message_status。
     */
    @Transactional
    public MsgReadView readOne(Long messageId) {
        Long userId = ActorUtils.idOrNull();
        if (userId == null || messageId == null) {
            throw MsgErrorCode.NOT_FOUND.of();
        }
        SysMessageEntity msg = messageMapper.selectById(messageId);
        if (msg == null || !userId.equals(msg.getReceiverId())) {
            throw MsgErrorCode.NOT_FOUND.of();
        }
        SysMessageStatusEntity status = statusMapper.selectOne(Wrappers.<SysMessageStatusEntity>lambdaQuery()
                .eq(SysMessageStatusEntity::getMessageId, messageId)
                .eq(SysMessageStatusEntity::getUserId, userId));
        if (status != null && status.getHiddenAt() != null) {
            throw MsgErrorCode.NOT_FOUND.of();
        }
        return new MsgReadView(statusMapper.insertOrUpdateRead(messageId, userId, OaTime.now()));
    }

    /** 全部已读 → {updated: 本次置态行数}; 幂等 (一次批量 upsert, 并发与 readOne 互不撞键) */
    @Transactional
    public MsgReadView readAll() {
        Long userId = ActorUtils.idOrNull();
        if (userId == null) {
            return new MsgReadView(0);
        }
        List<Long> mineIds = messageMapper.selectList(Wrappers.<SysMessageEntity>lambdaQuery()
                        .eq(SysMessageEntity::getReceiverId, userId)).stream()
                .map(SysMessageEntity::getId).toList();
        if (mineIds.isEmpty()) {
            return new MsgReadView(0);
        }
        return new MsgReadView(statusMapper.insertOrUpdateReadAll(mineIds, userId, OaTime.now()));
    }
}
