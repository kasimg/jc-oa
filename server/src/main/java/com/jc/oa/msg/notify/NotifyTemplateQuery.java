package com.jc.oa.msg.notify;

import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 代码侧模板登记表 (收集各域 NotifyTemplateSource bean)。
 * 只回答「key 是否注册、变量契约是什么」, 不碰数据库正文。
 */
@Component
@RequiredArgsConstructor
public class NotifyTemplateQuery {

    private final List<NotifyTemplateSource> sources;

    /** 未注册返回 null (该模板不可编辑, 也不会被发送前契约校验放行) */
    public NotifyCatalog.Template<?> find(String key) {
        for (NotifyCatalog.Template<?> template : all()) {
            if (template.key().equals(key)) {
                return template;
            }
        }
        return null;
    }

    public List<NotifyCatalog.Template<?>> all() {
        List<NotifyCatalog.Template<?>> out = new ArrayList<>();
        for (NotifyTemplateSource source : sources) {
            out.addAll(source.templates());
        }
        return out;
    }
}
