package com.jc.oa.msg.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.config.OaProps;
import com.jc.oa.msg.entity.SysPushDeviceEntity;
import com.jc.oa.msg.mapper.PushDeviceMapper;
import com.jc.oa.msg.notify.NotifyChannelWriter;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.PushProps;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * push 渠道: 把已提交的站内消息推 UniPush (经 uniCloud unipush-relay 中继, 协议照搬)。
 * 收件人 → sys_push_device 查 CID → 按 {@code {secret, pushes:[{cid,title,content,payload:{link}}]}}
 * POST 中继; 中继单批上限 100 (超批切开)。
 *
 * <p><b>调用方 = {@link MsgRealtimeSource}</b> (扫描线程, 2s 一轮读已提交的 {@code sys_message} 行):
 * 业务事务不再外呼, 回滚行不发推送, 中继慢也不拖业务写。外呼失败只记日志并返回 0 (站内信兜底),
 * 未配置 relay 地址/密钥 = 渠道静默禁用。</p>
 */
@Slf4j
@Component
public class PushChannelWriter implements NotifyChannelWriter {

    private final PushDeviceMapper devices;
    private final OaProps props;
    private final PushProps pushProps;

    /** 单例长连客户端 (连接/读超时取中继可接受上限, 不随调用变化) */
    private final RestClient rest;

    public PushChannelWriter(PushDeviceMapper devices, OaProps props, PushProps pushProps) {
        this.devices = devices;
        this.props = props;
        this.pushProps = pushProps;
        this.rest = RestClient.builder().requestFactory(factory(pushProps)).build();
    }

    @Override
    public String channel() {
        return NotifyConstants.CHANNEL_PUSH;
    }

    @Override
    public int write(Message message) {
        if (!OaTexts.hasText(props.pushRelayUrl()) || !OaTexts.hasText(props.pushRelaySecret())) {
            log.debug(NotifyConstants.DEBUG_PUSH_DISABLED);
            return 0;
        }
        List<SysPushDeviceEntity> bound = devices.selectList(Wrappers.<SysPushDeviceEntity>lambdaQuery()
                .in(SysPushDeviceEntity::getUserId, message.receiverIds()));
        List<String> iosCids = new ArrayList<>();
        List<String> otherCids = new ArrayList<>();
        for (SysPushDeviceEntity device : bound) {
            if (NotifyConstants.PUSH_PLATFORM_IOS.equalsIgnoreCase(device.getPlatform())) {
                iosCids.add(device.getCid());
            } else {
                otherCids.add(device.getCid());
            }
        }
        return sendAll(iosCids, message, true) + sendAll(otherCids, message, false);
    }

    /** 一批平台的下发 (iOS 走系统通知消息, 其余走透传 + app 本地渲染); 按配置批上限切块 */
    private int sendAll(List<String> cids, Message message, boolean forceNotification) {
        int sent = 0;
        for (int from = 0; from < cids.size(); from += pushProps.batchMax()) {
            int to = Math.min(from + pushProps.batchMax(), cids.size());
            sent = sent + sendChunk(cids.subList(from, to), message, forceNotification);
        }
        return sent;
    }

    /** 一批下发; 全部受理才算数 (中继逐条失败会回 errors, 这里不逐条补发 —— 站内信兜底) */
    private int sendChunk(List<String> cids, Message message, boolean forceNotification) {
        List<Map<String, Object>> pushes = new ArrayList<>();
        for (String cid : cids) {
            pushes.add(Map.of(NotifyConstants.PUSH_KEY_CID, cid,
                    NotifyConstants.PUSH_KEY_TITLE, message.title(),
                    NotifyConstants.PUSH_KEY_CONTENT, message.body(),
                    NotifyConstants.PUSH_KEY_FORCE_NOTIFICATION, forceNotification,
                    NotifyConstants.PUSH_KEY_PAYLOAD,
                    Map.of(NotifyConstants.PUSH_KEY_LINK, OaTexts.text(message.jumpUrl()))));
        }
        try {
            ResponseEntity<Void> resp = rest.post()
                    .uri(props.pushRelayUrl())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of(NotifyConstants.PUSH_KEY_SECRET, props.pushRelaySecret(),
                            NotifyConstants.PUSH_KEY_PUSHES, pushes))
                    .retrieve()
                    .toBodilessEntity();
            if (resp.getStatusCode().is2xxSuccessful()) {
                return cids.size();
            }
            log.warn(NotifyConstants.WARN_PUSH_HTTP, resp.getStatusCode());
            return 0;
        } catch (RuntimeException e) {
            log.warn(NotifyConstants.WARN_PUSH_FAIL, e.getMessage());
            return 0;
        }
    }

    private static SimpleClientHttpRequestFactory factory(PushProps pushProps) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(pushProps.connectTimeoutMs());
        factory.setReadTimeout(pushProps.readTimeoutMs());
        return factory;
    }
}
