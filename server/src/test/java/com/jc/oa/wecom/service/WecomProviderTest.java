package com.jc.oa.wecom.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.BizException;
import com.jc.oa.wecom.WecomConstants;
import com.jc.oa.wecom.WecomProps;
import com.jc.oa.wecom.dto.WecomBroadcastRequest;
import com.jc.oa.wecom.dto.WecomBroadcastResult;
import com.jc.oa.wecom.dto.WecomGroupMsgResult;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.client.ResponseCreator;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 企微通道行为钉 (任务计划-企微群发API §3.1 ✓1/✓2/✗5/✗6 + §3.2 token 不变量机械翻译):
 * 报文形状 (chat_type=group / allow_select=false / text.content)、回包透传、未配置零外呼、
 * errcode≠0 带上游原文、token 有效期复用与提前 300s 重取。
 * 企微 HTTP 全程经 MockRestServiceServer 打桩 —— CI 零真外呼。
 */
class WecomProviderTest {

    private static final String CHAT = "wrOgQCLAAAx";
    private static final String TOKEN_OK =
            "{\"errcode\":0,\"errmsg\":\"ok\",\"access_token\":\"T\",\"expires_in\":7200}";
    /** 建群发报文期望 (严格比对: 服务端固定值与五键不多不少) */
    private static final String PAYLOAD = """
            {"chat_type":"group","chat_id_list":["wrOgQCLAAAx"],"sender":"owner1",
             "allow_select":false,"text":{"content":"今日日报"}}""";

    private MockRestServiceServer server;
    private WecomProvider provider;

    @BeforeEach
    void setUp() {
        provider = fresh("corp", "secret");
    }

    /** 拨钟用例收尾必复位 (OaTime 静态时钟同 JVM 共享, 留着会污染后跑的类) */
    @AfterEach
    void resetClock() {
        OaTime.pinForTest(null);
    }

    /** 新桩新通道 (每例独立期望队列; 未配置例换凭据重开) */
    private WecomProvider fresh(String corpId, String secret) {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        WecomProvider target = new WecomProvider(new WecomProps(corpId, secret, 5000, 10000));
        // 客户端是构造期建好的单例, 打桩换字段即可 —— 主代码不留测试专用构造器 (零 @Autowired, 红线⑥)
        ReflectionTestUtils.setField(target, "rest", builder.build());
        return target;
    }

    private void stubToken() {
        server.expect(requestTo(String.format(WecomConstants.URL_GET_TOKEN, "corp", "secret")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(TOKEN_OK, MediaType.APPLICATION_JSON));
    }

    private void stubBroadcast(String resp) {
        server.expect(requestTo(String.format(WecomConstants.URL_ADD_MSG_TEMPLATE, "T")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(PAYLOAD, JsonCompareMode.STRICT))
                .andRespond(withSuccess(resp, MediaType.APPLICATION_JSON));
    }

    private static WecomBroadcastRequest req() {
        return new WecomBroadcastRequest(List.of(CHAT), "owner1", "今日日报");
    }

    private static String codeOf(Throwable e) {
        return ((BizException) e).getErrorCode().code();
    }

    @Test
    @DisplayName("✓1 建群发: chat_type=group / allow_select=false / text.content → 透传 msgid + failList")
    void broadcastSendsFixedShapeAndPassesThrough() {
        stubToken();
        stubBroadcast("{\"errcode\":0,\"errmsg\":\"ok\",\"msgid\":\"MSG1\",\"fail_list\":[\"wrBad\"]}");
        WecomBroadcastResult out = provider.broadcast(req());
        assertThat(out.msgid()).isEqualTo("MSG1");
        assertThat(out.failList()).containsExactly("wrBad");
        server.verify();
    }

    @Test
    @DisplayName("✓1 全部受理: 上游不回 fail_list → 空表 (不造 null)")
    void broadcastWithoutFailListIsEmpty() {
        stubToken();
        stubBroadcast("{\"errcode\":0,\"errmsg\":\"ok\",\"msgid\":\"MSG1\"}");
        assertThat(provider.broadcast(req()).failList()).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("✓2 回查: POST get_group_msg_result {msgid} → 透传 detail_list (userid/status/failReason)")
    void resultPassesThroughDetailList() {
        stubToken();
        server.expect(requestTo(String.format(WecomConstants.URL_GET_GROUP_MSG_RESULT, "T")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"msgid\":\"MSG1\"}", JsonCompareMode.STRICT))
                .andRespond(withSuccess("""
                        {"errcode":0,"errmsg":"ok","detail_list":[
                          {"userid":"owner1","status":1,"fail_reason":""},
                          {"userid":"owner2","status":0}]}""", MediaType.APPLICATION_JSON));
        WecomGroupMsgResult out = provider.result("MSG1");
        assertThat(out.detailList()).hasSize(2);
        assertThat(out.detailList().get(0).userid()).isEqualTo("owner1");
        assertThat(out.detailList().get(0).status()).isEqualTo(1);
        assertThat(out.detailList().get(1).status()).isZero();
        assertThat(out.detailList().get(1).failReason()).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("✗5 corpId/secret 任一为空 → WECOM-0001, 零外呼 (不静默降级)")
    void unconfiguredFoldsWithoutHttp() {
        for (String[] creds : List.of(new String[] {"", "secret"}, new String[] {"corp", ""},
                new String[] {"", ""})) {
            provider = fresh(creds[0], creds[1]);
            assertThatThrownBy(() -> provider.broadcast(req()))
                    .isInstanceOf(BizException.class)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0001"));
            assertThatThrownBy(() -> provider.result("MSG1"))
                    .isInstanceOf(BizException.class)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0001"));
            assertThatThrownBy(() -> provider.groups())
                    .isInstanceOf(BizException.class)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0001"));
            server.verify();
        }
    }

    @Test
    @DisplayName("✗6 上游 errcode≠0 (60020 可信IP / 301002 互通 / 40001 secret) → WECOM-0002 带原文")
    void upstreamErrcodeFoldsWithOriginalText() {
        List.of(new String[] {"60020", "not allow to access from your ip"},
                new String[] {"301002", "no interop permission"},
                new String[] {"40001", "invalid credential"}).forEach(pair -> {
            provider = fresh("corp", "secret");
            stubToken();
            stubBroadcast(String.format("{\"errcode\":%s,\"errmsg\":\"%s\"}", pair[0], pair[1]));
            assertThatThrownBy(() -> provider.broadcast(req()))
                    .isInstanceOf(BizException.class)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                    .hasMessageContaining(pair[0])
                    .hasMessageContaining(pair[1]);
            server.verify();
        });
    }

    @Test
    @DisplayName("外呼 5xx / 回包非 JSON / 回包空 → WECOM-0002 (不裸抛 500, errcode 槽落 -1)")
    void transportAndParseFailuresFold() {
        for (ResponseCreator resp : List.of(
                withServerError(),
                withSuccess("<html>502 Bad Gateway</html>", MediaType.TEXT_HTML),
                withSuccess("", MediaType.APPLICATION_JSON))) {
            provider = fresh("corp", "secret");
            stubToken();
            server.expect(requestTo(String.format(WecomConstants.URL_ADD_MSG_TEMPLATE, "T")))
                    .andRespond(resp);
            assertThatThrownBy(() -> provider.broadcast(req()))
                    .isInstanceOf(BizException.class)
                    .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                    .hasMessageContaining("-1")
                    .hasMessageNotContaining("Bad Gateway");
            server.verify();
        }
    }

    @Test
    @DisplayName("凭据不泄: 外呼异常 message 带 corpsecret 整条 URI → 信封只出异常类名")
    void transportFailureDoesNotLeakCredentials() {
        provider = fresh("corp", "SECRET-DO-NOT-LEAK");
        server.expect(requestTo(String.format(WecomConstants.URL_GET_TOKEN, "corp", "SECRET-DO-NOT-LEAK")))
                .andRespond(request -> {
                    throw new ResourceAccessException("I/O error on GET request for \""
                            + String.format(WecomConstants.URL_GET_TOKEN, "corp", "SECRET-DO-NOT-LEAK")
                            + "\": connect timed out");
                });
        assertThatThrownBy(() -> provider.broadcast(req()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                .hasMessageNotContaining("SECRET-DO-NOT-LEAK")
                .hasMessageNotContaining("qyapi.weixin.qq.com")
                .hasMessageContaining("ResourceAccessException");
        server.verify();
    }

    @Test
    @DisplayName("凭据不泄: 上游 5xx 回体带 token → 信封只出 HTTP 状态码, 不带回体")
    void httpStatusFoldsWithoutBody() {
        stubToken();
        server.expect(requestTo(String.format(WecomConstants.URL_ADD_MSG_TEMPLATE, "T")))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body("{\"access_token\":\"TOKEN-DO-NOT-LEAK\"}"));
        assertThatThrownBy(() -> provider.broadcast(req()))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                .hasMessageContaining("HTTP 500")
                .hasMessageNotContaining("TOKEN-DO-NOT-LEAK");
        server.verify();
    }

    @Test
    @DisplayName("token 有效期内复用: 两次群发只取一次 gettoken (synchronized 单飞的可见面)")
    void tokenReusedWithinValidity() {
        stubToken();
        stubBroadcast("{\"errcode\":0,\"msgid\":\"M1\"}");
        stubBroadcast("{\"errcode\":0,\"msgid\":\"M2\"}");
        assertThat(provider.broadcast(req()).msgid()).isEqualTo("M1");
        assertThat(provider.broadcast(req()).msgid()).isEqualTo("M2");
        server.verify();
    }

    @Test
    @DisplayName("token 提前 300s 重取: 6900s 内复用, 越过窗口即重取 (expires_in=7200)")
    void tokenRefreshedAheadOfExpiry() {
        LocalDateTime base = LocalDateTime.of(2026, 12, 15, 10, 0);
        OaTime.pinForTest(base);
        stubToken();
        stubBroadcast("{\"errcode\":0,\"msgid\":\"M1\"}");
        stubBroadcast("{\"errcode\":0,\"msgid\":\"M2\"}");
        stubToken();
        stubBroadcast("{\"errcode\":0,\"msgid\":\"M3\"}");
        provider.broadcast(req());
        OaTime.pinForTest(base.plusSeconds(6899));
        assertThat(provider.broadcast(req()).msgid()).isEqualTo("M2");
        OaTime.pinForTest(base.plusSeconds(6901));
        assertThat(provider.broadcast(req()).msgid()).isEqualTo("M3");
        server.verify();
    }
}