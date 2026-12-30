package com.jc.oa.msg.notify;

import java.util.List;

/**
 * 模板登记源: 各业务域把自己的类型化模板注册成 bean, msg 域只收口不反向依赖业务域。
 * 新增业务通知 = 新域实现本接口 + 新增模板/路由迁移行, 基座零改动。
 */
public interface NotifyTemplateSource {

    List<NotifyCatalog.Template<?>> templates();
}
