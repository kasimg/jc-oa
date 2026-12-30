package com.jc.oa.settle.dto;

import java.util.List;

/**
 * 结算记录按发起人隔离的服务内部载体 (GET /api/mySettleApplies): row 集在服务内定 ——
 * admin = 全量申请行 (allVisible), 否则 = 我发起的 ∪ 待我处理; mine/pending/biz 是单号数组
 * ({@code SA-YYMM-NNN}, code DESC), 同一单号可多桶同现, 行对象只在 rows 里出现一次。biz = 全状态按
 * 登录昵称严格匹配项目商务负责人名单 (admin 不豁免)。
 * 壳 (hiddenColumns / 供应商会话整键不发) 由 controller 经 ReadGate 现场装配, 本件非响应 DTO。
 */
public record MySettleAppliesView(List<SettleApplyView> rows, List<String> mine, List<String> pending,
        List<String> biz, boolean allVisible) {
}
