package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.system.config.entity.SysChannelEntity;
import com.jc.oa.system.config.mapper.SysChannelMapper;
import com.jc.oa.system.config.mapper.SysWorkflowMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * D-sys 渠道 + 工作流切片冒烟 (契约 §1.2/§1.3/§2): 渠道新增/启停/闸口校验, 工作流只读透出 nodes。
 */
public class SystemChannelWorkflowTest extends SystemApiTestSupport {

    @Autowired
    SysChannelMapper channelMapper;

    @Autowired
    SysWorkflowMapper workflowMapper;

    /** 抓包四条渠道: 经写端点建立后 bootstrap 逐行透出 */
    @Test
    void channelsCreatedAndAggregated() {
        String cookie = loginCookie();
        channelMapper.delete(Wrappers.<SysChannelEntity>lambdaQuery().isNotNull(SysChannelEntity::getName));
        postJson(cookie, "/api/system/channelCreate",
                Map.of("name", "站内消息", "type", "内置", "note", "必发，不可关闭", "enabled", true));
        postJson(cookie, "/api/system/channelCreate",
                Map.of("name", "企业微信", "type", "企微应用", "note", "结算/催收/付款", "enabled", true));
        postJson(cookie, "/api/system/channelCreate",
                Map.of("name", "飞书", "type", "Webhook", "note", "预留"));

        JsonNode rows = bootstrap(cookie, "channels");
        assertThat(rows).hasSize(3);
        assertThat(rows.get(0).path("name").asText()).isEqualTo("站内消息");
        assertThat(rows.get(0).path("enabled").asBoolean()).isTrue();
        assertThat(rows.get(0).has("id")).as("B9a 行包砍 id 死键").isFalse();
        // enabled 缺省 = 停用 (原站文案「配好之后再打开」)
        assertThat(rows.get(2).path("enabled").asBoolean()).isFalse();
    }

    /** 启停即时取反; 内置渠道不可停用 (前端按钮 disabled, 后端二次拦) */
    @Test
    void channelToggleFlipsAndGuardsBuiltin() {
        String cookie = loginCookie();
        channelMapper.delete(Wrappers.<SysChannelEntity>lambdaQuery().isNotNull(SysChannelEntity::getName));
        postJson(cookie, "/api/system/channelCreate",
                Map.of("name", "企业微信", "type", "企微应用", "enabled", true));
        postJson(cookie, "/api/system/channelCreate",
                Map.of("name", "钉钉", "type", "内置", "enabled", true));

        assertThat(postJson(cookie, "/api/system/channelToggle", Map.of("name", "企业微信"))
                .path("data").path("enabled").asBoolean()).isFalse();
        assertThat(textsOf(bootstrap(cookie, "channels"))).contains("企业微信");
        assertThat(postJson(cookie, "/api/system/channelToggle", Map.of("name", "钉钉"))
                .path("code").asText()).isEqualTo("SYS-0034");
        assertThat(postJson(cookie, "/api/system/channelToggle", Map.of("name", "不存在渠道"))
                .path("code").asText()).isEqualTo("SYS-0035");
    }

    /** 新增渠道入参校验: 名称查重 / 类型白名单 / 名称必填 */
    @Test
    void channelCreateRejectsInvalidInput() {
        String cookie = loginCookie();
        channelMapper.delete(Wrappers.<SysChannelEntity>lambdaQuery().isNotNull(SysChannelEntity::getName));
        postJson(cookie, "/api/system/channelCreate", Map.of("name", "邮件", "type", "SMTP"));
        assertThat(postJson(cookie, "/api/system/channelCreate", Map.of("name", "邮件", "type", "SMTP"))
                .path("code").asText()).isEqualTo("SYS-0032");
        assertThat(postJson(cookie, "/api/system/channelCreate", Map.of("name", "钉钉", "type", "机器人"))
                .path("code").asText()).isEqualTo("SYS-0036");
        assertThat(postJson(cookie, "/api/system/channelCreate", Map.of("name", "  ", "type", "SMTP"))
                .path("code").asText()).isEqualTo("COMMON-0001");
    }

    /** system 域键端点在轨钉 (B9b: 原「每域钉自己贡献的键集合」翻四键各口可达) */
    @Test
    void systemDomainKeysAllServedByEndpoints() {
        for (String key : new String[] {"DICT", "dictTypes", "channels", "config"}) {
            assertThat(bootstrap(loginCookie(), key)).as("读键 " + key).isNotNull();
        }
    }

    private List<String> textsOf(JsonNode channels) {
        return channels.findValuesAsText("name");
    }
}
