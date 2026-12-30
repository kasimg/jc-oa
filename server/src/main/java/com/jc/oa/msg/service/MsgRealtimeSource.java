package com.jc.oa.msg.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.realtime.EventRegistry;
import com.jc.oa.common.realtime.RealtimeSource;
import com.jc.oa.msg.MsgConstants;
import com.jc.oa.msg.entity.SysMessageEntity;
import com.jc.oa.msg.entity.SysMsgRouteEntity;
import com.jc.oa.msg.mapper.MsgRouteMapper;
import com.jc.oa.msg.mapper.MsgUserRefMapper;
import com.jc.oa.msg.mapper.SysMessageMapper;
import com.jc.oa.msg.notify.NotifyChannelWriter;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 消息域脉冲源 (实时事件刀 2026-11-15): 扫 {@code sys_message} 新行 → 定向推网页信号 + 触发手机推送。
 *
 * <p>口径 (逐条都是刻意的):
 * <ol>
 *   <li><b>回看 64 行</b> ({@link MsgConstants#REALTIME_LOOKBACK}): PG identity 是「先分配后提交」,
 *       A 会话拿到 id=100 未提交、B 会话拿到 101 先提交; 若水位直接推到 101, 100 永久漏推。
 *       故每轮重读最近一窗口的行, 窗口内的行都参与判新。</li>
 *   <li><b>去重集</b>: 回看窗口会让已推过的 id 在后续轮次重新出现。网页事件重复推送无害 (前端幂等
 *       重拉), 但仍用 {@code pushed} 集挡掉同一 id 的重复信号; 手机推送靠它防重复响铃。</li>
 *   <li><b>重启首轮只初始化</b>: 首轮把最近一窗口的既有行全标为已处理 (水位 = 窗口最大 id),
 *       不回推历史行 (前端重连后必补拉覆盖) —— 只记 maxId 不够: 下一轮回看窗口会把窗口内历史行
 *       当新行重推一遍手机通知。</li>
 *   <li><b>手机推送只认库内有启用 push 路由的模板 key, 且只推内部账号</b>: 保住既有路由语义 ——
 *       只有站内信的通知 (模板无 push 路由) 不上手机; 供应商门户账号 (user_type=1) 不上 app
 *       (V81 口径), 故 {@code settle_apply_done} 这类同时带 SUPPLIER 受众的站内信行只推内部收件人。</li>
 *   <li><b>本类是 uniPush 解耦落点</b>: 推送改由扫描线程读已提交行, 业务事务不再同步外呼 ——
 *       回滚行永远不可见故不发手机推送, 中继慢也拖不住业务事务。</li>
 * </ol>
 *
 * <p>同批行按 {@code (msg_type, title, content)} 合并成一次渠道调用 (收件人合并), 同模板同文案只发一次。
 */
@Component
@RequiredArgsConstructor
public class MsgRealtimeSource implements RealtimeSource {

    private final SysMessageMapper messageMapper;
    private final MsgRouteMapper routeMapper;
    private final MsgUserRefMapper userRefMapper;
    private final EventRegistry registry;
    private final PushChannelWriter pushWriter;

    /** 网页推送水位 (与扫描线程同线程访问, 无须同步) */
    private final Watermark watermark = new Watermark();

    @Override
    public void pulse() {
        if (watermark.lastSeen() == null) {
            initWatermark();
            return;
        }
        long floor = Math.max(0L, watermark.lastSeen() - MsgConstants.REALTIME_LOOKBACK);
        List<SysMessageEntity> rows = recentRows(floor);
        if (rows.isEmpty()) {
            return;
        }
        Map<Long, SysMessageEntity> byId = new LinkedHashMap<>();
        rows.forEach(row -> byId.put(row.getId(), row));
        List<Long> fresh = watermark.accept(rows.stream().map(SysMessageEntity::getId).toList());
        for (Long id : fresh) {
            registry.pushMessage(byId.get(id).getReceiverId());
        }
        pushMobile(fresh.stream().map(byId::get).toList());
    }

    /** 首轮基线: 最近一窗口的行全部视为已处理 (重启不补推历史), 水位 = 窗口最大 id */
    private void initWatermark() {
        List<SysMessageEntity> window = messageMapper.selectList(Wrappers.<SysMessageEntity>lambdaQuery()
                .orderByDesc(SysMessageEntity::getId)
                .last(String.format(MsgConstants.FMT_SQL_LIMIT, MsgConstants.REALTIME_LOOKBACK)));
        long maxId = window.isEmpty() ? 0L : window.get(0).getId();
        watermark.init(maxId, window.stream().map(SysMessageEntity::getId).toList());
    }

    /** 回看窗口内的可见行 (id > floor 升序); 未提交行天然不可见, 不产生幻影信号 */
    private List<SysMessageEntity> recentRows(long floor) {
        return messageMapper.selectList(Wrappers.<SysMessageEntity>lambdaQuery()
                .gt(SysMessageEntity::getId, floor)
                .orderByAsc(SysMessageEntity::getId));
    }

    /** 手机推送: 只推「库内有启用 push 路由的模板 key」且「内部账号」; 同模板同内容合并一次渠道调用 */
    private void pushMobile(List<SysMessageEntity> rows) {
        if (rows.isEmpty()) {
            return;
        }
        Map<String, String> pushJump = pushRoutes();
        if (pushJump.isEmpty()) {
            return;
        }
        // 供应商门户账号不上 app (V81 路由口径): 只按模板 key 判可推会把 settle_apply_done 这类
        // 同时带 SUPPLIER 受众的站内信行推进门户账号手机 —— 旧实现按 push 路由受众投递从不含供应商,
        // 故此处再按 user_type=0 收一道, 保持投递集合逐字不变。
        Set<Long> internal = new LinkedHashSet<>(userRefMapper.internalUserIds());
        Map<PushKey, Set<Long>> groups = groupForPush(rows, pushJump.keySet(), internal);
        for (Map.Entry<PushKey, Set<Long>> entry : groups.entrySet()) {
            PushKey key = entry.getKey();
            pushWriter.write(new NotifyChannelWriter.Message(List.copyOf(entry.getValue()), key.msgType(),
                    key.title(), key.content(), pushJump.get(key.msgType())));
        }
    }

    /**
     * 可推手机的新行 → 合并分组 (纯逻辑, 表驱动单测): 收件人空 / 模板 key 无启用 push 路由 /
     * 收件人非内部账号 (供应商门户账号 user_type=1 不上 app) 一律剔除; 同模板同标题同正文合并成一次投递。
     */
    static Map<PushKey, Set<Long>> groupForPush(List<SysMessageEntity> rows, Set<String> pushable,
            Set<Long> internal) {
        Map<PushKey, Set<Long>> groups = new LinkedHashMap<>();
        for (SysMessageEntity row : rows) {
            if (row.getReceiverId() == null || !pushable.contains(row.getMsgType())
                    || !internal.contains(row.getReceiverId())) {
                continue;
            }
            groups.computeIfAbsent(new PushKey(row.getMsgType(), row.getTitle(), row.getContent()),
                    key -> new LinkedHashSet<>()).add(row.getReceiverId());
        }
        return groups;
    }

    /** 库内启用中的 push 路由: 模板 key → 跳转地址 (app 深链; 同 key 多行取首行, 站内信-only 模板不在内) */
    private Map<String, String> pushRoutes() {
        List<SysMsgRouteEntity> routes = routeMapper.selectList(Wrappers.<SysMsgRouteEntity>lambdaQuery()
                .eq(SysMsgRouteEntity::getChannel, NotifyConstants.CHANNEL_PUSH)
                .eq(SysMsgRouteEntity::getEnabled, true));
        Map<String, String> jump = new LinkedHashMap<>();
        for (SysMsgRouteEntity route : routes) {
            jump.putIfAbsent(route.getTemplateKey(), route.getJumpUrl());
        }
        return jump;
    }

    /** 同模板同标题同正文的合并键 (收件人不同也并成一次投递) */
    record PushKey(String msgType, String title, String content) {
    }

    /**
     * 网页推送水位 (纯内存, 单线程访问): 回看窗口内「已处理 id」集 + 单调不减的水位。
     * 判新 = {@code id > lastSeen} 或 {@code id} 落在回看窗口内且未处理过; 每次推进后按窗口淘汰。
     */
    static final class Watermark {

        /** 已处理到的最新 id (null = 未建基线, 此时 accept 恒空 —— 不得先推后初始化) */
        private Long lastSeen;
        /** 窗口内已处理 id (有界: 淘汰到 lastSeen - LOOKBACK 之后) */
        private final Set<Long> pushed = new LinkedHashSet<>();

        Long lastSeen() {
            return lastSeen;
        }

        /** 首轮基线: 该 id 为水位, 窗口内既有 id 一并标为已处理 (重启那轮不把历史行当新行) */
        void init(long maxId, List<Long> existing) {
            lastSeen = maxId;
            pushed.add(maxId);
            pushed.addAll(existing);
        }

        /** 本轮可见 id → 需处理的 id (升序); 推进水位 (单调不减) 并按窗口淘汰已处理集 */
        List<Long> accept(List<Long> visibleIds) {
            if (lastSeen == null) {
                return List.of();
            }
            long floor = Math.max(0L, lastSeen - MsgConstants.REALTIME_LOOKBACK);
            List<Long> fresh = new ArrayList<>();
            long max = lastSeen;
            for (Long id : visibleIds) {
                if (id == null) {
                    continue;
                }
                if (id > lastSeen || (id > floor && !pushed.contains(id))) {
                    fresh.add(id);
                }
                pushed.add(id);
                max = Math.max(max, id);
            }
            lastSeen = max;
            pushed.removeIf(id -> id <= lastSeen - MsgConstants.REALTIME_LOOKBACK);
            fresh.sort(null);
            return fresh;
        }
    }
}
