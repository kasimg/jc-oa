package com.jc.oa.msg.service;

import com.jc.oa.msg.MsgConstants;
import com.jc.oa.msg.entity.SysMessageEntity;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 消息实时推送水位 + 手机推送筛选 (实时事件刀 2026-11-15) 表驱动钉测: 回看窗口防「PK 先分配后
 * 提交」乱序漏推, 去重集挡重复推送, 首轮只初始化不推, 窗口内旧 id 淘汰后不再当新行;
 * 手机推送只认「有启用 push 路由的模板 key」且「内部账号」 (供应商门户账号不上 app)。
 * 被测 = {@link MsgRealtimeSource.Watermark} 与 {@link MsgRealtimeSource#groupForPush} 纯逻辑
 * (不碰库、不起容器)。
 */
class MsgWatermarkTest {

    @Test
    @DisplayName("首轮初始化后同一窗口再出现 → 全部不算新行 (重启不补推历史)")
    void initThenSameBatchIsSilent() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        watermark.init(100, List.of(99L, 100L));
        assertThat(watermark.accept(List.of(99L, 100L))).isEmpty();
    }

    @Test
    @DisplayName("初始化前 accept → 空 (不得先推后初始化)")
    void acceptBeforeInitIsSilent() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        assertThat(watermark.accept(List.of(1L, 2L))).isEmpty();
        assertThat(watermark.lastSeen()).isNull();
    }

    @Test
    @DisplayName("水位 101 后到达 100/101/102 → 补推 100 与 102 (回看窗口接住迟到的 100)")
    void reorderedLateRowIsCaught() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        watermark.init(101, List.of(101L));
        assertThat(watermark.accept(List.of(100L, 101L, 102L))).containsExactly(100L, 102L);
        assertThat(watermark.lastSeen()).isEqualTo(102L);
    }

    @Test
    @DisplayName("同一批连续 accept 两次 → 第二次空 (去重集)")
    void repeatedBatchPushedOnce() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        watermark.init(100, List.of(100L));
        assertThat(watermark.accept(List.of(100L, 101L, 102L))).containsExactly(101L, 102L);
        assertThat(watermark.accept(List.of(100L, 101L, 102L))).isEmpty();
    }

    @Test
    @DisplayName("水位推进超过回看窗口后, 窗口外旧 id 不再算新行")
    void idsOutsideLookbackAreNotFresh() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        watermark.init(100, List.of(100L));
        long far = 100 + MsgConstants.REALTIME_LOOKBACK + 10;
        assertThat(watermark.accept(List.of(far))).containsExactly(far);
        assertThat(watermark.accept(List.of(far - MsgConstants.REALTIME_LOOKBACK - 5))).isEmpty();
        assertThat(watermark.lastSeen()).isEqualTo(far);
    }

    @Test
    @DisplayName("水位单调不减: 后到的更小 id 只补推不回落")
    void watermarkNeverGoesBackwards() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        watermark.init(50, List.of(49L, 50L));
        assertThat(watermark.accept(List.of(52L, 51L))).containsExactly(51L, 52L);
        assertThat(watermark.lastSeen()).isEqualTo(52L);
    }

    @Test
    @DisplayName("空库初始化 (maxId=0): 首行落库即推, 不当作历史")
    void emptyTablePushesFirstRow() {
        MsgRealtimeSource.Watermark watermark = new MsgRealtimeSource.Watermark();
        watermark.init(0, List.of());
        assertThat(watermark.accept(List.of(1L))).containsExactly(1L);
    }

    // ---------------------------------------------------------------- 手机推送筛选

    private static SysMessageEntity row(long id, long receiverId, String msgType, String title) {
        SysMessageEntity entity = new SysMessageEntity();
        entity.setId(id);
        entity.setReceiverId(receiverId);
        entity.setMsgType(msgType);
        entity.setTitle(title);
        entity.setContent(title);
        return entity;
    }

    @Test
    @DisplayName("手机推送: 内部账号 + 有 push 路由的模板 → 同模板同内容合并一次, 收件人并集")
    void groupForPushMergesSameContent() {
        Map<MsgRealtimeSource.PushKey, Set<Long>> groups = MsgRealtimeSource.groupForPush(
                List.of(row(1L, 10L, "settle_apply_gm", "待审批"), row(2L, 11L, "settle_apply_gm", "待审批")),
                Set.of("settle_apply_gm"), Set.of(10L, 11L));
        assertThat(groups).hasSize(1);
        assertThat(groups.values().iterator().next()).containsExactlyInAnyOrder(10L, 11L);
    }

    @Test
    @DisplayName("手机推送: 模板无启用 push 路由 (只有站内信) → 不上手机")
    void groupForPushSkipsTemplateWithoutPushRoute() {
        assertThat(MsgRealtimeSource.groupForPush(
                List.of(row(1L, 10L, "supplier_change_submit", "变更待确认")),
                Set.of("settle_apply_gm"), Set.of(10L))).isEmpty();
    }

    @Test
    @DisplayName("✗ 手机推送: 供应商门户账号 (user_type=1, 不在 internal) → 剔除, 即使模板有 push 路由")
    void groupForPushSkipsSupplierAccount() {
        // settle_apply_done 的 site 路由含 SUPPLIER 受众: 门户账号行只落站内信, 不推手机
        assertThat(MsgRealtimeSource.groupForPush(
                List.of(row(1L, 77L, "settle_apply_done", "结算完成")),
                Set.of("settle_apply_done"), Set.of(10L))).isEmpty();
        // 同一批里内部收件人照推
        assertThat(MsgRealtimeSource.groupForPush(
                List.of(row(1L, 77L, "settle_apply_done", "结算完成"),
                        row(2L, 10L, "settle_apply_done", "结算完成")),
                Set.of("settle_apply_done"), Set.of(10L)).values().iterator().next())
                .containsExactly(10L);
    }

    @Test
    @DisplayName("✗ 手机推送: 收件人为空 → 剔除 (不造空投递)")
    void groupForPushSkipsNullReceiver() {
        assertThat(MsgRealtimeSource.groupForPush(
                List.of(row(1L, 0L, "settle_apply_gm", "待审批")), Set.of("settle_apply_gm"), Set.of())).isEmpty();
    }
}
