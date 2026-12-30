package com.jc.oa.msg.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.msg.MsgErrorCode;
import com.jc.oa.msg.notify.NotifyConstants;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模板占位符解析/渲染/契约校验 (纯函数)。占位符 = {@code {varName}}, 变量名限
 * 字母开头 + 字母数字下划线; 契约要求标题+正文的占位符集合与代码声明集合完全相等。
 */
public final class MsgTemplateMapping {

    private static final Pattern HOLDER = Pattern.compile(NotifyConstants.HOLDER_REGEX);

    private MsgTemplateMapping() {
    }

    /** 标题+正文里出现的占位符 (保序去重) */
    public static Set<String> placeholders(String title, String content) {
        Set<String> out = new LinkedHashSet<>();
        collect(OaTexts.text(title), out);
        collect(OaTexts.text(content), out);
        return out;
    }

    private static void collect(String text, Set<String> out) {
        Matcher matcher = HOLDER.matcher(text);
        while (matcher.find()) {
            out.add(matcher.group(1));
        }
    }

    /** 用变量值替换占位符; 未声明的残留原样保留 (保存/发送前已校验, 正常不会出现) */
    public static String render(String template, Map<String, String> values) {
        String out = OaTexts.text(template);
        for (Map.Entry<String, String> entry : values.entrySet()) {
            out = out.replace(String.format(NotifyConstants.FMT_PLACEHOLDER, entry.getKey()),
                    OaTexts.text(entry.getValue()));
        }
        return out;
    }

    /** 保存时严格校验: 未知变量 / 缺少占位都拒, 报第一个问题 */
    public static void requireContract(String title, String content, List<String> names) {
        Set<String> found = placeholders(title, content);
        for (String name : found) {
            if (!names.contains(name)) {
                throw MsgErrorCode.TPL_VAR_UNKNOWN.of(name);
            }
        }
        for (String name : names) {
            if (!found.contains(name)) {
                throw MsgErrorCode.TPL_VAR_MISSING.of(name);
            }
        }
    }

    /** 发送前快速校验: null = 通过, 否则返回问题描述 (只记日志, 不发已失真的文案) */
    public static String problem(String title, String content, List<String> names) {
        Set<String> found = placeholders(title, content);
        for (String name : found) {
            if (!names.contains(name)) {
                return String.format(NotifyConstants.FMT_PROBLEM_UNKNOWN, name);
            }
        }
        for (String name : names) {
            if (!found.contains(name)) {
                return String.format(NotifyConstants.FMT_PROBLEM_MISSING, name);
            }
        }
        return null;
    }
}
