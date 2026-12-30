package com.jc.oa.wecom.service;

import com.jc.oa.common.web.BizException;
import com.jc.oa.wecom.dto.WecomBroadcastRequest;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 群发入参规则表驱动钉 (任务计划-企微群发API §3.1 例子表 ✗1~✗4 机械翻译):
 * 必填兜底 / 群 id 空元素折 WECOM-0003, 内容 UTF-8 字节长边界折 WECOM-0004 (超长拒不自拆)。
 * 纯逻辑直测, 不碰库不起容器不出网。
 */
class WecomBroadcastValidatorTest {

    private final WecomBroadcastValidator validator = new WecomBroadcastValidator();

    private static WecomBroadcastRequest req(String content) {
        return req(List.of("wrOgQCLAAAx"), "owner1", content);
    }

    private static WecomBroadcastRequest req(List<String> chatIdList, String sender, String content) {
        return new WecomBroadcastRequest(chatIdList, sender, content);
    }

    /** 断言折某域码 (业务异常唯一出口 ErrorCode.of, 信封 code 即该码) */
    private void assertCode(String code, WecomBroadcastRequest req) {
        assertThatThrownBy(() -> validator.assertSendable(req))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo(code));
    }

    @Test
    @DisplayName("✓1 合法入参 (群列表 + 群主 + 文本): 放行不抛")
    void validRequestPasses() {
        assertThatCode(() -> validator.assertSendable(req("今日日报：完成 3 项，风险 0 项")))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("✗1 内容空/缺/纯空白 → WECOM-0003 (不调企微)")
    void blankContentRejected() {
        assertCode("WECOM-0003", req(""));
        assertCode("WECOM-0003", req("   "));
        assertCode("WECOM-0003", req(List.of("wrOgQCLAAAx"), "owner1", null));
    }

    @Test
    @DisplayName("✗4 发送人空/缺 → WECOM-0003")
    void blankSenderRejected() {
        assertCode("WECOM-0003", req(List.of("wrOgQCLAAAx"), "", "今日日报"));
        assertCode("WECOM-0003", req(List.of("wrOgQCLAAAx"), null, "今日日报"));
    }

    @Test
    @DisplayName("✗3 群列表 null/空 → WECOM-0003 (条数上限 2000 由 DTO @Size 闸)")
    void emptyChatListRejected() {
        assertCode("WECOM-0003", req(null, "owner1", "今日日报"));
        assertCode("WECOM-0003", req(List.of(), "owner1", "今日日报"));
    }

    @Test
    @DisplayName("群 id 空元素 → WECOM-0003 (空串 chat_id 会白耗一次企微调用)")
    void blankChatIdRejected() {
        assertCode("WECOM-0003", req(Arrays.asList("wrOgQCLAAAx", " "), "owner1", "今日日报"));
        assertCode("WECOM-0003", req(Arrays.asList("wrOgQCLAAAx", null), "owner1", "今日日报"));
    }

    @Test
    @DisplayName("✗2 内容字节长边界: 4000 过 / 4001 拒 (ASCII 一字一字节)")
    void asciiByteBoundary() {
        assertThatCode(() -> validator.assertSendable(req("a".repeat(4000))))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.assertSendable(req("a".repeat(4001))))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("WECOM-0004"))
                .hasMessageContaining("4000");
    }

    @Test
    @DisplayName("✗2 中文按 UTF-8 三字节算: 1333 字 (3999) 过 / 1334 字 (4002) 拒, 不按字符数放行")
    void chineseCountsBytesNotChars() {
        assertThatCode(() -> validator.assertSendable(req("中".repeat(1333))))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> validator.assertSendable(req("中".repeat(1334))))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrorCode().code()).isEqualTo("WECOM-0004"));
    }
}