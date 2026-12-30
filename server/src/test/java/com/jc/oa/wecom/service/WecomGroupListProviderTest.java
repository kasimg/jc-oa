package com.jc.oa.wecom.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.BizException;
import com.jc.oa.wecom.WecomConstants;
import com.jc.oa.wecom.WecomProps;
import com.jc.oa.wecom.dto.WecomGroupListResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 企微群列表通道单测 (任务计划-企微群列表API §3.1 ✓1/✓2/✓3/✗4 + §3.2 顺序/缓存守恒):
 * groupchat/list 翻页、逐群 groupchat/get 详情顺序保持、快照复用与刷新替换/失败保留、上游错误折 WECOM-0002。
 * 企微 HTTP 全程经 MockRestServiceServer 打桩 —— CI 零真外呼。
 */
class WecomGroupListProviderTest {

    private static final String TOKEN_OK =
            "{\"errcode\":0,\"errmsg\":\"ok\",\"access_token\":\"T\",\"expires_in\":7200}";
    private static final String ONE_GROUP_LIST =
            "{\"errcode\":0,\"errmsg\":\"ok\",\"group_chat_list\":[{\"chat_id\":\"wrA\"}]}";
    private static final String GROUP_A_DETAIL =
            "{\"errcode\":0,\"errmsg\":\"ok\",\"group_chat\":{\"name\":\"A\",\"owner\":\"oA\"}}";

    private MockRestServiceServer server;
    private WecomProvider provider;

    @BeforeEach
    void setUp() {
        provider = fresh();
    }

    
    private WecomProvider fresh() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        WecomProvider target = new WecomProvider(new WecomProps("corp", "secret", 5000, 10000));
        ReflectionTestUtils.setField(target, "rest", builder.build());
        // MockRestServiceServer 期望队列非线程安全: 单测逐群并发降为 1 保证顺序确定
        ReflectionTestUtils.setField(target, "groupDetailConcurrency", 1);
        return target;
    }

    private void stubToken() {
        server.expect(requestTo(String.format(WecomConstants.URL_GET_TOKEN, "corp", "secret")))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(TOKEN_OK, MediaType.APPLICATION_JSON));
    }

    private void stubGroupList(String cursor, String resp) {
        String body = OaTexts.hasText(cursor)
                ? String.format("{\"limit\":%d,\"cursor\":\"%s\"}",
                        WecomConstants.GROUP_LIST_PAGE_SIZE, cursor)
                : String.format("{\"limit\":%d}", WecomConstants.GROUP_LIST_PAGE_SIZE);
        server.expect(requestTo(String.format(WecomConstants.URL_GROUP_CHAT_LIST, "T")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(body, JsonCompareMode.STRICT))
                .andRespond(withSuccess(resp, MediaType.APPLICATION_JSON));
    }

    private void stubGroupDetail(String chatId, String resp) {
        server.expect(requestTo(String.format(WecomConstants.URL_GROUP_CHAT_GET, "T")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(String.format("{\"chat_id\":\"%s\"}", chatId),
                        JsonCompareMode.STRICT))
                .andRespond(withSuccess(resp, MediaType.APPLICATION_JSON));
    }

    private static String codeOf(Throwable e) {
        return ((BizException) e).getErrorCode().code();
    }

    @Test
    @DisplayName("✓1 群列表: 翻页 cursor 合并 + 逐群 get 详情 → 保持列表顺序 chatId/name/owner/status")
    void groupsPaginateAndMergeDetailsInOrder() {
        stubToken();
        stubGroupList("", """
                {"errcode":0,"errmsg":"ok","group_chat_list":[
                  {"chat_id":"wrA","status":0},{"chat_id":"wrB","status":0}],"next_cursor":"C2"}""");
        stubGroupList("C2", """
                {"errcode":0,"errmsg":"ok","group_chat_list":[
                  {"chat_id":"wrC","status":0}],"next_cursor":""}""");
        stubGroupDetail("wrA", """
                {"errcode":0,"errmsg":"ok","group_chat":{
                  "chat_id":"wrA","name":"客户群A","owner":"ownerA"}}""");
        stubGroupDetail("wrB", """
                {"errcode":0,"errmsg":"ok","group_chat":{"name":"客户群B","owner":"ownerB"}}""");
        stubGroupDetail("wrC", """
                {"errcode":0,"errmsg":"ok","group_chat":{"name":"客户群C","owner":"ownerC"}}""");
        WecomGroupListResult out = provider.groups();
        assertThat(out.groups()).extracting(WecomGroupListResult.Group::chatId)
                .containsExactly("wrA", "wrB", "wrC");
        assertThat(out.groups()).extracting(WecomGroupListResult.Group::name)
                .containsExactly("客户群A", "客户群B", "客户群C");
        assertThat(out.groups()).extracting(WecomGroupListResult.Group::owner)
                .containsExactly("ownerA", "ownerB", "ownerC");
        assertThat(out.groups()).extracting(WecomGroupListResult.Group::status)
                .containsExactly(0, 0, 0);
        server.verify();
    }

    @Test
    @DisplayName("✓1 非正常状态群跳过: status!=0 不拉详情不返回 (跟进人离职群 60011 不拖垮整单)")
    void groupsSkipNonNormalStatus() {
        stubToken();
        stubGroupList("", """
                {"errcode":0,"errmsg":"ok","group_chat_list":[
                  {"chat_id":"wrA","status":0},{"chat_id":"wrLeave","status":1},
                  {"chat_id":"wrInherit","status":2}]}""");
        stubGroupDetail("wrA", GROUP_A_DETAIL);
        WecomGroupListResult out = provider.groups();
        assertThat(out.groups()).extracting(WecomGroupListResult.Group::chatId)
                .containsExactly("wrA");
        server.verify();
    }

    @Test
    @DisplayName("✓2 全为非正常状态群 → groups 空数组, 零次 groupchat/get、不报错")
    void groupsAllNonNormalStatusIsEmpty() {
        stubToken();
        stubGroupList("", """
                {"errcode":0,"errmsg":"ok","group_chat_list":[
                  {"chat_id":"wrLeave","status":1}]}""");
        assertThat(provider.groups().groups()).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("✓2 群列表为空 → groups 空数组, 零次 groupchat/get")
    void groupsEmptyWithoutDetailCalls() {
        stubToken();
        stubGroupList("", "{\"errcode\":0,\"errmsg\":\"ok\",\"group_chat_list\":[]}");
        assertThat(provider.groups().groups()).isEmpty();
        server.verify();
    }

    @Test
    @DisplayName("✓3 群快照复用: 首次调用拉全量后重复调用零外呼 (定时刷新负责更新)")
    void groupsReuseSnapshot() {
        stubToken();
        stubGroupList("", ONE_GROUP_LIST);
        stubGroupDetail("wrA", GROUP_A_DETAIL);
        assertThat(provider.groups().groups()).hasSize(1);
        assertThat(provider.groups().groups()).hasSize(1);
        server.verify();
    }

    @Test
    @DisplayName("✓1/✓3 刷新成功返回并整表替换快照; 刷新失败折 WECOM-0002 且保留旧快照")
    void refreshReplacesSnapshotAndFailureKeepsOld() {
        stubToken();
        stubGroupList("", ONE_GROUP_LIST);
        stubGroupDetail("wrA", GROUP_A_DETAIL);
        stubGroupList("", """
                {"errcode":0,"errmsg":"ok","group_chat_list":[{"chat_id":"wrB","status":0}]}""");
        stubGroupDetail("wrB", """
                {"errcode":0,"errmsg":"ok","group_chat":{"name":"B","owner":"oB"}}""");
        stubGroupList("", "{\"errcode\":48002,\"errmsg\":\"api forbidden\"}");
        assertThat(provider.groups().groups()).extracting(WecomGroupListResult.Group::chatId)
                .containsExactly("wrA");
        assertThat(provider.refreshGroups().groups()).extracting(WecomGroupListResult.Group::chatId)
                .containsExactly("wrB");
        assertThat(provider.groups().groups()).extracting(WecomGroupListResult.Group::chatId)
                .containsExactly("wrB");
        assertThatThrownBy(provider::refreshGroups)
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                .hasMessageContaining("48002");
        assertThat(provider.groups().groups()).extracting(WecomGroupListResult.Group::chatId)
                .containsExactly("wrB");
        server.verify();
    }

    @Test
    @DisplayName("✓1 群详情缺字段: name/owner 落空串, status 缺省 0 (不造 null)")
    void groupsDetailMissingFieldsFallbackEmpty() {
        stubToken();
        stubGroupList("", ONE_GROUP_LIST);
        stubGroupDetail("wrA", "{\"errcode\":0,\"errmsg\":\"ok\",\"group_chat\":{}}");
        WecomGroupListResult.Group group = provider.groups().groups().get(0);
        assertThat(group.chatId()).isEqualTo("wrA");
        assertThat(group.name()).isEmpty();
        assertThat(group.owner()).isEmpty();
        assertThat(group.status()).isZero();
        server.verify();
    }

    @Test
    @DisplayName("✗4 群列表上游 errcode≠0 → WECOM-0002 带原文 (不静默跳过)")
    void groupsListErrcodeFolds() {
        stubToken();
        stubGroupList("", "{\"errcode\":48002,\"errmsg\":\"api forbidden\"}");
        assertThatThrownBy(() -> provider.groups())
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                .hasMessageContaining("48002")
                .hasMessageContaining("api forbidden");
        server.verify();
    }

    @Test
    @DisplayName("✗4 逐群详情上游 errcode≠0 → WECOM-0002 带原文 (不返回半截列表)")
    void groupsDetailErrcodeFolds() {
        stubToken();
        stubGroupList("", ONE_GROUP_LIST);
        stubGroupDetail("wrA", "{\"errcode\":84101,\"errmsg\":\"chat not exist\"}");
        assertThatThrownBy(() -> provider.groups())
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(codeOf(e)).isEqualTo("WECOM-0002"))
                .hasMessageContaining("84101")
                .hasMessageContaining("chat not exist");
        server.verify();
    }
}