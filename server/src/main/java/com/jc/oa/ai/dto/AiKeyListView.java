package com.jc.oa.ai.dto;

import java.util.List;

/**
 * 本人密钥列表响应 (GET /api/aiKeys)。
 */
public record AiKeyListView(List<AiKeyView> keys) {
}
