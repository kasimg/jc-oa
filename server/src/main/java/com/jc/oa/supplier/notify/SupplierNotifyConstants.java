package com.jc.oa.supplier.notify;

/**
 * 供应商变更通知: 模板 key / 变量名 / 变量界面标签与示例 (与 V190 迁移逐字对应)。
 *
 * <p>直投时代借用 approval_todo 当 msg_type (商务侧) 与硬编码中文「公告」
 * (供应商侧), 收编后三枚独立 key; 跳转的 supplierCode 只喂路由 jump_url 渲染
 * (照 task 的 taskId 先例, 不入正文契约)。</p>
 */
public final class SupplierNotifyConstants {

    /** 变更提交 → 商务总监启用账号 */
    public static final String TPL_CHANGE_SUBMIT = "supplier_change_submit";
    /** 变更确认生效 → 该档门户账号 */
    public static final String TPL_CHANGE_APPROVED = "supplier_change_approved";
    /** 变更驳回 → 该档门户账号 */
    public static final String TPL_CHANGE_REJECTED = "supplier_change_rejected";

    /** 变量名 (英文; 前端显示 LABEL_*); supplierCode 只喂路由 jump_url 渲染, 不入模板契约 */
    public static final String VAR_SUPPLIER_NAME = "supplierName";
    public static final String VAR_REQ_CODE = "reqCode";
    public static final String VAR_FIELD_COUNT = "fieldCount";
    public static final String VAR_PROJECTS = "projects";
    public static final String VAR_REASON = "reason";
    public static final String VAR_SUPPLIER_CODE = "supplierCode";

    /** 变量界面标签 */
    public static final String LABEL_SUPPLIER_NAME = "供应商名称";
    public static final String LABEL_REQ_CODE = "变更单号";
    public static final String LABEL_FIELD_COUNT = "变更字段数";
    public static final String LABEL_PROJECTS = "涉及项目";
    public static final String LABEL_REASON = "驳回原因";

    /** 变量示例 (前端编辑/预览用) */
    public static final String SAMPLE_SUPPLIER_NAME = "成都云标建材";
    public static final String SAMPLE_REQ_CODE = "SR00AB12CD";
    public static final String SAMPLE_FIELD_COUNT = "3";
    public static final String SAMPLE_PROJECTS = "云标一号地块、云标二号地块";
    public static final String SAMPLE_REASON = "营业执照照片模糊";

    private SupplierNotifyConstants() {
    }
}
