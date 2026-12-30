package com.jc.oa.common.code;

/**
 * GET /api/next-code 返回体 (契约见前端仓 docs/api-contracts/system.md §4)。
 *
 * @param domain 回显入参域键，便于前端与日志对账
 * @param code 服务端算出的下一个号；<b>预览值</b>，不是预留号，真正落库由写路径在事务内重算
 */
public record NextCodeView(String domain, String code) {
}
