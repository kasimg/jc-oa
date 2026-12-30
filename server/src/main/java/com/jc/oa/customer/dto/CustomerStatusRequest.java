package com.jc.oa.customer.dto;

import jakarta.validation.constraints.NotBlank;

/**
 * POST /api/customer/status 请求体 —— 本仓自定义 (契约 §2)。
 *
 * <p>详情页「停用/启用」是同一个切换按钮: status 显式传目标态时幂等, 传空则服务端按当前态取反。
 * 取反在并发下结果不确定, 故前端恒显式传 (契约 §2「幂等与并发」)。</p>
 *
 * @param status "启用" | "停用" | 空 = 取反当前态; 值域外 → COMMON-0001
 */
public record CustomerStatusRequest(
        @NotBlank(message = "客户 id 为必填") String id,
        String status) {
}
