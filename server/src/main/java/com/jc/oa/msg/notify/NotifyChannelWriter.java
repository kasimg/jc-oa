package com.jc.oa.msg.notify;

import java.util.List;

/**
 * 消息渠道写入器: 一条路由命中的渠道 = 一个实现 bean (当前仅站内信)。
 * 新增渠道只新增本接口实现文件 + 路由行, {@link com.jc.oa.msg.service.NotifyWriteService} 不改。
 */
public interface NotifyChannelWriter {

    /** 路由行 channel 的值 */
    String channel();

    /** 投递并返回实际写入行数; 收件人已去重且非空 */
    int write(Message message);

    /** 已渲染完成的一条消息 (渠道只负责投递, 不关心模板与变量) */
    record Message(List<Long> receiverIds, String templateKey, String title, String body,
            String jumpUrl) {
    }
}
