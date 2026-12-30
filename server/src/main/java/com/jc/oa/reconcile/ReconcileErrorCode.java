package com.jc.oa.reconcile;

import com.jc.oa.common.web.ErrorCode;

/**
 * 对账域错误码 (RCN-0001~0008): 逐票结算开票差异核对、说明、确认与依据版本校验。
 * 业务失败一律 HTTP 200 + envelope code; 越权由写闸 403 AUTH-403 另行拦截。
 */
public enum ReconcileErrorCode implements ErrorCode {

    /** RCN-0001 销项发票不存在或已删除 (含非销项方向) */
    INVOICE_NOT_FOUND("RCN-0001", "销项发票不存在或已删除"),

    /** RCN-0002 差异核对记录不存在 (需重新核对) */
    DIFF_NOT_FOUND("RCN-0002", "核对记录不存在，请重新核对"),

    /** RCN-0003 核对依据版本已过期 (依据已变化, 拦截旧确认并提示查看最新内容重新核对) */
    BASIS_STALE("RCN-0003", "核对依据已变化，请查看最新内容并重新核对后再确认"),

    /** RCN-0004 当前没有待确认的差异, 不能确认 */
    NOT_CONFIRMABLE("RCN-0004", "当前没有待确认的结算开票差异，不能确认"),

    /** RCN-0005 财务确认差异必须填写原因 (快照留原因与结论) */
    CONFIRM_REASON_REQUIRED("RCN-0005", "请填写差异确认原因"),

    /** RCN-0006 差异说明必填 */
    EXPLAIN_NOTE_REQUIRED("RCN-0006", "请填写差异说明"),

    /** RCN-0007 当前状态不可填写说明 */
    EXPLAIN_NOT_ALLOWED("RCN-0007", "当前状态不能填写差异说明（仅待确认差异可补充说明）"),

    /** RCN-0008 填写说明前核对依据已变化 (提示重新核对) */
    EXPLAIN_STALE("RCN-0008", "核对依据已变化，请查看最新内容并重新核对后再填写说明"),

    /** RCN-0009 仅财务可最终确认差异 (服务侧兜底, 写闸已按权限点拦截) */
    CONFIRM_FINANCE_ONLY("RCN-0009", "仅财务可按授权最终确认结算开票差异"),

    /** RCN-0010 商务仅可查看/处理自己负责项目的结算开票差异 */
    DIFF_FORBIDDEN("RCN-0010", "无权查看或处理该项目的结算开票差异"),

    /** RCN-0011 对账异常中心查询参数非法 (日期/月/账期/类型/分类) */
    FORM_INVALID("RCN-0011", "对账异常查询参数非法"),

    /** RCN-0012 对账差异并发修改版本冲突 (后到写请求被拒, 须刷新后重试) */
    VERSION_CONFLICT("RCN-0012", "对账差异已被其他操作修改，请刷新后重试");

    private final String code;
    private final String message;

    ReconcileErrorCode(String code, String message) {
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
