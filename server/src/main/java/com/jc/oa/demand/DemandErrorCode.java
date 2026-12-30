package com.jc.oa.demand;

import com.jc.oa.common.web.ErrorCode;

/**
 * 需求管理域错误码 (DEMAND-1001~1013): 读写端点的业务失败面。HTTP 恒 200, 业务失败走 envelope code。
 *
 * <p>「谁的活」类拒绝 (只有受理人能受理/完成、只有提交人能验收/撤回) 走本域码而非 AUTH-403 ——
 * 当事人身份是可说清的业务约束, 照任务中心/结算单同族口径; 管理面缺失 (全部列表/全员统计/导出)
 * 也走本域码, 前端据码收敛入口而非整页报错。</p>
 */
public enum DemandErrorCode implements ErrorCode {

    /** DEMAND-1001 非受理人执行受理类动作 */
    NOT_HANDLER("DEMAND-1001", "只有该需求的受理人可以执行此操作"),

    /** DEMAND-1002 非法状态迁移 (状态机六条合法之外一律拒) */
    BAD_TRANSITION("DEMAND-1002", "当前状态不支持该操作"),

    /** DEMAND-1003 受理后/处理中不可编辑 (提交人侧) */
    EDIT_LOCKED("DEMAND-1003", "需求已受理, 不能再修改内容"),

    /** DEMAND-1004 完成时缺处理说明 */
    HANDLE_NOTE_EMPTY("DEMAND-1004", "请填写处理说明"),

    /** DEMAND-1005 完成时缺工作量档位 */
    WORKLOAD_EMPTY("DEMAND-1005", "请选择工作量档位"),

    /** DEMAND-1006 验收通过四维评分不齐 */
    RATING_EMPTY("DEMAND-1006", "请完成四项评分"),

    /** DEMAND-1007 驳回/退回/撤回/强制完成缺理由 */
    REASON_EMPTY("DEMAND-1007", "请填写理由"),

    /** DEMAND-1008 分类为空或不在字典 */
    CATEGORY_BAD("DEMAND-1008", "需求分类不存在或已停用"),

    /** DEMAND-1009 受理人为空或无 OA 账号 */
    HANDLER_BAD("DEMAND-1009", "受理人不存在或没有可用账号"),

    /** DEMAND-1010 终态 (已完成/已驳回/已取消) 再操作或留言 */
    CLOSED("DEMAND-1010", "需求已结束, 不能再操作"),

    /** DEMAND-1011 无全局权限 (全部列表/全员统计/导出) */
    MANAGE_DENIED("DEMAND-1011", "没有查看全部需求或导出的权限, 请联系管理员在权限页发放"),

    /** DEMAND-1012 同日取号撞唯一且重试耗尽 */
    CODE_EXHAUSTED("DEMAND-1012", "需求单号生成失败, 请重试"),

    /** DEMAND-1013 留言为空或超长 (V273 content TEXT, 限 DemandConstants.TEXT_MAX) */
    COMMENT_BAD("DEMAND-1013", "留言不能为空且不能超过 {} 字");

    private final String code;
    private final String message;

    DemandErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}