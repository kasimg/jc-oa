package com.jc.oa.wecom.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.web.BizException;
import com.jc.oa.wecom.WecomConstants;
import com.jc.oa.wecom.WecomErrorCode;
import com.jc.oa.wecom.WecomProps;
import com.jc.oa.wecom.dto.WecomBroadcastRequest;
import com.jc.oa.wecom.dto.WecomBroadcastResult;
import com.jc.oa.wecom.dto.WecomGroupListResult;
import com.jc.oa.wecom.dto.WecomGroupMsgResult;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * 企微客户群群发通道 (qyapi.weixin.qq.com externalcontact): 建群发任务 add_msg_template +
 * 回查执行结果 get_group_msg_result + 群列表 groupchat/list & groupchat/get, 纯透传不落库。
 *
 * <p>三条纪律: ① corpId/secret 未配置 = 折 WECOM-0001 <b>明确报错</b> (群发是用户主动动作,
 * 不照 push 渠道那套静默禁用); ② 上游 errcode≠0 = 折 WECOM-0002 带 errcode + errmsg 原文
 * (60020 可信 IP / 301002 互通 / 40001 secret 等, 人得知道为什么没发出去); ③ 外呼/解析失败
 * 同样折 WECOM-0002, 不裸抛 500。</p>
 *
 * <p>token 内存缓存 (每槽单实例, 不跨槽共享): 有效期内复用、到期前 300s 重取,
 * synchronized 单飞防并发重复 gettoken。</p>
 *
 * <p><b>钦定样板 (仓根模板映射表引用)</b>: 外部 HTTP 集成通道形状照此 —— RestClient 单例 +
 * 超时 factory + 凭据从配置读 + 报文键/URL 模板全落域 Constants + 上游错误折域 ErrorCode;
 * 禁在通道里堆业务规则 (校验外置 {@link WecomBroadcastValidator}), 禁静默降级。</p>
 */
@Slf4j
@Component
public class WecomProvider {

    private final WecomProps props;

    /** 单例长连客户端 (连接/读超时取配置, 不随调用变化) */
    private final RestClient rest;

    /** token 缓存与失效时刻 (已扣提前刷新窗口); token 空 = 尚未取过 */
    private String token;
    private LocalDateTime expiresAt;

    /** 群清单单飞锁 (与 token 的 this 锁分开, 避免群列表外呼阻塞群发/回查) */
    private final Object groupLock = new Object();

    /** 群清单快照 (定时任务/启动预热全量刷新; 仅成功时整表原子替换, 失败保留旧快照); null = 尚未拉过 */
    private volatile List<WecomGroupListResult.Group> groupCache;

    /** 逐群详情并发上限 (默认取协议常量; 反射注入可调) */
    private int groupDetailConcurrency = WecomConstants.GROUP_DETAIL_CONCURRENCY;

    public WecomProvider(WecomProps props) {
        this.props = props;
        this.rest = RestClient.builder().requestFactory(factory(props)).build();
    }

    /** 建企业群发任务 → msgid + 无效群清单 (chat_type=group / allow_select=false 服务端固定) */
    public WecomBroadcastResult broadcast(WecomBroadcastRequest req) {
        JsonNode resp = exchange(rest.post()
                .uri(String.format(WecomConstants.URL_ADD_MSG_TEMPLATE, token()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(OaJsonb.write(payload(req))));
        return new WecomBroadcastResult(resp.path(WecomConstants.KEY_MSGID).asText(),
                strings(resp.path(WecomConstants.KEY_FAIL_LIST)));
    }

    /** 回查群发执行结果 → 逐群主 status (0 未发 / 1 已发); 真进群须群主在企微客户端点发送 */
    public WecomGroupMsgResult result(String msgid) {
        JsonNode resp = exchange(rest.post()
                .uri(String.format(WecomConstants.URL_GET_GROUP_MSG_RESULT, token()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(OaJsonb.write(Map.of(WecomConstants.KEY_MSGID, msgid))));
        List<WecomGroupMsgResult.Detail> rows = new ArrayList<>();
        for (JsonNode row : resp.path(WecomConstants.KEY_DETAIL_LIST)) {
            rows.add(new WecomGroupMsgResult.Detail(row.path(WecomConstants.KEY_USERID).asText(),
                    row.path(WecomConstants.KEY_STATUS).asInt(),
                    row.path(WecomConstants.KEY_FAIL_REASON).asText()));
        }
        return new WecomGroupMsgResult(rows);
    }

    /** 客户群列表 (读定时任务维护的内存快照; 快照尚未就绪时同步拉一次兜底) */
    public WecomGroupListResult groups() {
        List<WecomGroupListResult.Group> snapshot = groupCache;
        if (snapshot == null) {
            synchronized (groupLock) {
                snapshot = groupCache;
                if (snapshot == null) {
                    snapshot = replaceSnapshot();
                }
            }
        }
        return new WecomGroupListResult(snapshot);
    }

    /** 全量刷新客户群快照: 成功后整表原子替换并返回新快照; 上游失败抛异常且保留上一份快照 (定时任务/启动预热/刷新端点) */
    public WecomGroupListResult refreshGroups() {
        synchronized (groupLock) {
            return new WecomGroupListResult(replaceSnapshot());
        }
    }

    private List<WecomGroupListResult.Group> replaceSnapshot() {
        List<WecomGroupListResult.Group> next = List.copyOf(fetchGroups(token()));
        groupCache = next;
        return next;
    }

    /** 翻页拿全部群 (只含 chatId/status) 后逐群并发取详情, 输出顺序保持列表顺序 */
    private List<WecomGroupListResult.Group> fetchGroups(String accessToken) {
        List<GroupRef> refs = fetchGroupRefs(accessToken);
        if (refs.isEmpty()) {
            return List.of();
        }
        List<WecomGroupListResult.Group> out = new ArrayList<>();
        List<Future<WecomGroupListResult.Group>> futures = new ArrayList<>();
        try (ExecutorService executor =
                Executors.newFixedThreadPool(Math.min(groupDetailConcurrency, refs.size()))) {
            for (GroupRef ref : refs) {
                futures.add(executor.submit(() -> groupDetail(accessToken, ref)));
            }
            for (Future<WecomGroupListResult.Group> future : futures) {
                out.add(awaitGroup(future));
            }
            return out;
        } catch (RuntimeException e) {
            futures.forEach(f -> f.cancel(true));
            throw e;
        }
    }

    private List<GroupRef> fetchGroupRefs(String accessToken) {
        List<GroupRef> refs = new ArrayList<>();
        String cursor = null;
        do {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put(WecomConstants.KEY_LIMIT, WecomConstants.GROUP_LIST_PAGE_SIZE);
            if (OaTexts.hasText(cursor)) {
                body.put(WecomConstants.KEY_CURSOR, cursor);
            }
            JsonNode resp = exchange(rest.post()
                    .uri(String.format(WecomConstants.URL_GROUP_CHAT_LIST, accessToken))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(OaJsonb.write(body)));
            for (JsonNode item : resp.path(WecomConstants.KEY_GROUP_CHAT_LIST)) {
                String chatId = item.path(WecomConstants.KEY_CHAT_ID).asText();
                int status = item.path(WecomConstants.KEY_STATUS).asInt();
                if (status == WecomConstants.GROUP_CHAT_STATUS_NORMAL) {
                    refs.add(new GroupRef(chatId, status));
                } else {
                    log.warn(WecomConstants.LOG_GROUP_SKIPPED, chatId, status);
                }
            }
            cursor = resp.path(WecomConstants.KEY_NEXT_CURSOR).asText();
        } while (OaTexts.hasText(cursor));
        return refs;
    }

    /** 单群详情 (并发任务内): groupchat/get → name/owner (chatId/status 取列表项) */
    private WecomGroupListResult.Group groupDetail(String accessToken, GroupRef ref) {
        JsonNode resp = exchange(rest.post()
                .uri(String.format(WecomConstants.URL_GROUP_CHAT_GET, accessToken))
                .contentType(MediaType.APPLICATION_JSON)
                .body(OaJsonb.write(Map.of(WecomConstants.KEY_CHAT_ID, ref.chatId()))));
        JsonNode chat = resp.path(WecomConstants.KEY_GROUP_CHAT);
        return new WecomGroupListResult.Group(ref.chatId(),
                chat.path(WecomConstants.KEY_NAME).asText(),
                chat.path(WecomConstants.KEY_OWNER).asText(),
                ref.status());
    }

    private static WecomGroupListResult.Group awaitGroup(Future<WecomGroupListResult.Group> future) {
        try {
            return future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw WecomErrorCode.UPSTREAM.of(WecomConstants.ERRCODE_LOCAL, e.getClass().getSimpleName());
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof BizException biz) {
                throw biz;
            }
            throw WecomErrorCode.UPSTREAM.of(WecomConstants.ERRCODE_LOCAL,
                    cause == null ? e.getClass().getSimpleName() : cause.getClass().getSimpleName());
        }
    }

    private record GroupRef(String chatId, int status) {
    }

    /** access_token: 未配置即折 WECOM-0001 (零外呼); 有效期内复用, 过期前 300s 重取; 单飞 */
    private synchronized String token() {
        if (!OaTexts.hasText(props.corpId()) || !OaTexts.hasText(props.secret())) {
            throw WecomErrorCode.NOT_CONFIGURED.of();
        }
        if (OaTexts.hasText(token) && OaTime.now().isBefore(expiresAt)) {
            return token;
        }
        JsonNode resp = exchange(rest.get()
                .uri(String.format(WecomConstants.URL_GET_TOKEN, props.corpId(), props.secret())));
        token = resp.path(WecomConstants.KEY_ACCESS_TOKEN).asText();
        expiresAt = OaTime.now().plusSeconds(resp.path(WecomConstants.KEY_EXPIRES_IN).asLong()
                - WecomConstants.TOKEN_REFRESH_AHEAD_SEC);
        return token;
    }

    /** 外呼统一出口: 失败折 WECOM-0002 (本地失败无上游码, errcode 槽落 -1), 回包交 fold */
    private JsonNode exchange(RestClient.RequestHeadersSpec<?> spec) {
        String resp;
        try {
            resp = spec.retrieve().body(String.class);
        } catch (RestClientResponseException e) {
            // 凭据走 URL query (corpsecret/access_token), getMessage() 带完整 URI 与回体 → 只出状态码
            String detail = String.format(WecomConstants.FMT_HTTP_STATUS, e.getStatusCode().value());
            log.warn(WecomConstants.LOG_UPSTREAM_FAILED, detail);
            throw WecomErrorCode.UPSTREAM.of(WecomConstants.ERRCODE_LOCAL, detail);
        } catch (RuntimeException e) {
            // 同上: ResourceAccessException 的 message 含带 corpsecret 的整条 URI, 只出异常类名
            String detail = e.getClass().getSimpleName();
            log.warn(WecomConstants.LOG_UPSTREAM_FAILED, detail);
            throw WecomErrorCode.UPSTREAM.of(WecomConstants.ERRCODE_LOCAL, detail);
        }
        return fold(resp);
    }

    /** 回包折叠: 非 JSON / 缺 errcode / errcode≠0 → WECOM-0002 带上游原文; 成功原样交节点 */
    private static JsonNode fold(String resp) {
        JsonNode node;
        try {
            node = OaJsonb.mapper().readTree(OaTexts.text(resp));
        } catch (JsonProcessingException e) {
            // 解析异常 message 可能带响应片段 (gettoken 成功回包含 access_token), 只出类名
            String detail = e.getClass().getSimpleName();
            log.warn(WecomConstants.LOG_PARSE_FAILED, detail);
            throw WecomErrorCode.UPSTREAM.of(WecomConstants.ERRCODE_LOCAL, detail);
        }
        int errcode = node.path(WecomConstants.KEY_ERRCODE).asInt(WecomConstants.ERRCODE_LOCAL);
        if (errcode != WecomConstants.ERRCODE_OK) {
            // 企微 errmsg 不含凭据, 原文透传 (调用方要看得出 60020 可信 IP / 40001 secret 等)
            throw WecomErrorCode.UPSTREAM.of(errcode, node.path(WecomConstants.KEY_ERRMSG).asText());
        }
        return node;
    }

    /** add_msg_template 报文 (键序 = 企微文档序; 内容原样透传不裁剪) */
    private static Map<String, Object> payload(WecomBroadcastRequest req) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put(WecomConstants.KEY_CHAT_TYPE, WecomConstants.CHAT_TYPE_GROUP);
        body.put(WecomConstants.KEY_CHAT_ID_LIST, req.chatIdList());
        body.put(WecomConstants.KEY_SENDER, req.sender());
        body.put(WecomConstants.KEY_ALLOW_SELECT, WecomConstants.ALLOW_SELECT);
        body.put(WecomConstants.KEY_TEXT, Map.of(WecomConstants.KEY_CONTENT, req.content()));
        return body;
    }

    /** 字符串数组节点 → List (缺节点 = 空表: 企微全部受理时可不回 fail_list) */
    private static List<String> strings(JsonNode node) {
        List<String> out = new ArrayList<>();
        for (JsonNode item : node) {
            out.add(item.asText());
        }
        return out;
    }

    private static SimpleClientHttpRequestFactory factory(WecomProps props) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(props.connectTimeoutMs());
        factory.setReadTimeout(props.readTimeoutMs());
        return factory;
    }
}