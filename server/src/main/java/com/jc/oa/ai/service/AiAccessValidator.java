package com.jc.oa.ai.service;

import com.jc.oa.ai.AiErrorCode;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 口读键过闸 (权限同源): 授权只经 {@link ReadGate} 窄化链, 不在 service 手判 role/base 名单;
 * 整键不发 (不可读) 一律 {@code AI-0008} → HTTP 403 FORBIDDEN。
 */
@Component
@RequiredArgsConstructor
public class AiAccessValidator {

    private final ReadGate readGate;
    private final RoleViewSource roleViews;

    /** rows 过 readKey 窄化链; 整键不发 (不可读) 抛 AI-0008, 可读原样返回 */
    @SuppressWarnings("unchecked")
    public <T> T readable(String readKey, T rows) {
        Object narrowed = readGate.page(readKey, rows, roleViews.current(), (r, hidden) -> r);
        if (narrowed == null) {
            throw AiErrorCode.FORBIDDEN.of();
        }
        return (T) narrowed;
    }

    /** rows 过 readKey 窄化链, 返回可见行列表; 整键不发/空 → 空表 (不抛 403, 供可见集判定) */
    @SuppressWarnings("unchecked")
    public <T> List<T> visibleList(String readKey, List<T> rows) {
        if (rows == null) {
            return List.of();
        }
        Object narrowed = readGate.page(readKey, rows, roleViews.current(), (r, hidden) -> r);
        return narrowed == null ? List.of() : (List<T>) narrowed;
    }
}
