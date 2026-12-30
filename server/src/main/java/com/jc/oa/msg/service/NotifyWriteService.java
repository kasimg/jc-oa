package com.jc.oa.msg.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.msg.entity.SysMsgRouteEntity;
import com.jc.oa.msg.entity.SysMsgTemplateEntity;
import com.jc.oa.msg.mapping.MsgTemplateMapping;
import com.jc.oa.msg.mapper.MsgRouteMapper;
import com.jc.oa.msg.notify.AudienceSource;
import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyChannelWriter;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 通知发送单点: 模板 key → 读库正文 → 渲染 → 按路由解析受众 → 交渠道写入器。
 *
 * <p>一条路由 = 模板 × 受众 × 渠道 × 跳转; 模板缺失/契约失真/受众或渠道未注册都只记日志
 * 跳过, 无收件人也不报错 —— 配置问题不把业务写拖回滚; 写库异常仍随业务事务抛出。
 * 业务域只构造类型化变量集 + scope 调 {@link #send}, 不关心发到哪、发什么渠道;
 * 要在发送前给操作人看「将发出的原文」的业务 (结算催办) 调 {@link #render} —— send 内部即走它,
 * 预览与实发同函数同输入, 文案单源在库。</p>
 *
 * <p>push 渠道 (2026-11-15 实时事件刀) 不在本事务内同步外呼: {@link #send} 跳过 push 路由,
 * 手机推送改由 {@link MsgRealtimeSource} 扫已提交的 {@code sys_message} 行触发 —— 业务回滚不再
 * 发手机推送, 中继慢也不拖业务事务; 站内信写库仍在事务内 (与业务同一提交边界)。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotifyWriteService {

    private final MsgTemplateQuery templateQuery;
    private final MsgRouteMapper routeMapper;
    private final List<AudienceSource> audiences;
    private final List<NotifyChannelWriter> writers;

    /** 一条已渲染的通知 (标题 + 正文) */
    public record Rendered(String title, String body) {
    }

    /**
     * 只渲染不发送: 读库正文 → 变量契约校验 → 代入变量, 即 {@link #send} 的前半段。
     * 模板缺失/契约失真记日志并返回空 (与 send 跳过同口径)。
     */
    @Transactional(readOnly = true)
    public <T extends NotifyCatalog.Vars> Optional<Rendered> render(NotifyCatalog.Template<T> template, T vars) {
        SysMsgTemplateEntity config = templateQuery.find(template.key());
        if (config == null) {
            log.warn(NotifyConstants.WARN_TPL_MISSING, template.key());
            return Optional.empty();
        }
        String problem = MsgTemplateMapping.problem(config.getTitleTpl(), config.getContentTpl(),
                template.names());
        if (problem != null) {
            log.warn(NotifyConstants.WARN_TPL_CONTRACT, template.key(), problem);
            return Optional.empty();
        }
        return Optional.of(new Rendered(MsgTemplateMapping.render(config.getTitleTpl(), vars.values()),
                MsgTemplateMapping.render(config.getContentTpl(), vars.values())));
    }

    /** 发送一次业务通知, 返回实际投递行数 (站内信 = 收件人数) */
    @Transactional
    public <T extends NotifyCatalog.Vars> int send(NotifyCatalog.Template<T> template, T vars,
            Map<String, Object> scope) {
        Optional<Rendered> rendered = render(template, vars);
        if (rendered.isEmpty()) {
            return 0;
        }
        int sent = 0;
        for (SysMsgRouteEntity route : routesOf(template.key())) {
            // push 渠道不再在业务事务内同步外呼: 由 MsgRealtimeSource 扫 sys_message 后异步触发 (回滚不发/不拖事务)
            if (NotifyConstants.CHANNEL_PUSH.equals(route.getChannel())) {
                continue;
            }
            // jump_url 同样支持模板占位符 (V171 起结算域站内信路由带单号, app 深链直达详情);
            // 无占位符的路由渲染后原样, 老配置不受影响
            String jumpUrl = MsgTemplateMapping.render(route.getJumpUrl(), vars.values());
            sent = sent + deliver(route, template.key(), rendered.get().title(), rendered.get().body(),
                    jumpUrl, scope);
        }
        return sent;
    }

    private List<SysMsgRouteEntity> routesOf(String templateKey) {
        return routeMapper.selectList(Wrappers.<SysMsgRouteEntity>lambdaQuery()
                .eq(SysMsgRouteEntity::getTemplateKey, templateKey)
                .eq(SysMsgRouteEntity::getEnabled, true));
    }

    private int deliver(SysMsgRouteEntity route, String templateKey, String title, String body,
            String jumpUrl, Map<String, Object> scope) {
        AudienceSource audience = audienceOf(route.getAudienceCode());
        if (audience == null) {
            log.warn(NotifyConstants.WARN_AUDIENCE_MISSING, route.getId(), route.getAudienceCode());
            return 0;
        }
        NotifyChannelWriter writer = writerOf(route.getChannel());
        if (writer == null) {
            log.warn(NotifyConstants.WARN_CHANNEL_MISSING, route.getId(), route.getChannel());
            return 0;
        }
        List<Long> receiverIds = audience.resolve(route.getAudienceParam(), scope);
        if (receiverIds.isEmpty()) {
            return 0;
        }
        return writer.write(new NotifyChannelWriter.Message(receiverIds, templateKey, title, body,
                jumpUrl));
    }

    private AudienceSource audienceOf(String code) {
        for (AudienceSource source : audiences) {
            if (source.code().equals(code)) {
                return source;
            }
        }
        return null;
    }

    private NotifyChannelWriter writerOf(String channel) {
        for (NotifyChannelWriter writer : writers) {
            if (writer.channel().equals(channel)) {
                return writer;
            }
        }
        return null;
    }
}
