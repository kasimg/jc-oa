package com.jc.oa.msg.notify;

import java.util.List;
import java.util.Map;

/**
 * 通知目录: 代码侧登记「模板 key + 类型化变量契约」。
 *
 * <p>数据库存正文, 代码存契约 —— 前端可改文案, 但不能改变量集合; 保存与发送前都按
 * {@link #vars()} 校验占位符集合完全相等。新增模板 = 新增一个 {@link Template} 常量 +
 * V 迁移一行模板/路由; 新增渠道 = 新增一个 {@link NotifyChannelWriter} bean + 路由行。</p>
 */
public final class NotifyCatalog {

    private NotifyCatalog() {
    }

    /** 业务事件变量集: values() 的键 = 本模板契约里声明的变量名 */
    public interface Vars {

        Map<String, String> values();
    }

    /** 单个变量的界面契约 (label/sample 只供前端编辑与预览) */
    public record Var(String name, String label, String type, String sample) {
    }

    /** 类型化模板: T 是这次事件携带的变量集, 编译器保证调用方给出的变量形状 */
    public record Template<T extends Vars>(String key, List<Var> vars) {

        public List<String> names() {
            return vars.stream().map(Var::name).toList();
        }
    }
}
