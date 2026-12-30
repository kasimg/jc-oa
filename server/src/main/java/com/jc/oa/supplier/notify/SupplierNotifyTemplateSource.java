package com.jc.oa.supplier.notify;

import com.jc.oa.msg.notify.NotifyCatalog;
import com.jc.oa.msg.notify.NotifyConstants;
import com.jc.oa.msg.notify.NotifyTemplateSource;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 供应商变更通知模板登记 (三枚): 提交 / 生效 / 驳回。
 *
 * <p>契约边界照 task 的 taskId 先例: 标题+正文的占位符集合 = Template 声明的
 * vars 集合 (完全相等, 多声明少占位都跳过发送); supplierCode 只喂路由 jump_url
 * 渲染, 不进声明 —— 由 {@link ReviewVars}/{@link SubmitVars#values()} 额外带出。
 * 生效模板正文无 {reason} 占位, 故 approved/rejected 各自声明
 * ({@link ReviewVars} 的 values() 两个键都给, 多出的键不影响契约)。
 * 正文在库 (V190), 契约在此。</p>
 */
@Component
public class SupplierNotifyTemplateSource implements NotifyTemplateSource {

    private static final NotifyCatalog.Var V_SUPPLIER_NAME = new NotifyCatalog.Var(
            SupplierNotifyConstants.VAR_SUPPLIER_NAME, SupplierNotifyConstants.LABEL_SUPPLIER_NAME,
            NotifyConstants.VAR_TYPE_TEXT, SupplierNotifyConstants.SAMPLE_SUPPLIER_NAME);
    private static final NotifyCatalog.Var V_REQ_CODE = new NotifyCatalog.Var(
            SupplierNotifyConstants.VAR_REQ_CODE, SupplierNotifyConstants.LABEL_REQ_CODE,
            NotifyConstants.VAR_TYPE_TEXT, SupplierNotifyConstants.SAMPLE_REQ_CODE);
    private static final NotifyCatalog.Var V_FIELD_COUNT = new NotifyCatalog.Var(
            SupplierNotifyConstants.VAR_FIELD_COUNT, SupplierNotifyConstants.LABEL_FIELD_COUNT,
            NotifyConstants.VAR_TYPE_TEXT, SupplierNotifyConstants.SAMPLE_FIELD_COUNT);
    private static final NotifyCatalog.Var V_PROJECTS = new NotifyCatalog.Var(
            SupplierNotifyConstants.VAR_PROJECTS, SupplierNotifyConstants.LABEL_PROJECTS,
            NotifyConstants.VAR_TYPE_TEXT, SupplierNotifyConstants.SAMPLE_PROJECTS);
    private static final NotifyCatalog.Var V_REASON = new NotifyCatalog.Var(
            SupplierNotifyConstants.VAR_REASON, SupplierNotifyConstants.LABEL_REASON,
            NotifyConstants.VAR_TYPE_TEXT, SupplierNotifyConstants.SAMPLE_REASON);

    private static final List<NotifyCatalog.Var> SUBMIT_VARS = List.of(
            V_SUPPLIER_NAME, V_REQ_CODE, V_FIELD_COUNT, V_PROJECTS);
    private static final List<NotifyCatalog.Var> APPROVED_VARS = List.of(V_REQ_CODE);
    private static final List<NotifyCatalog.Var> REJECTED_VARS = List.of(V_REQ_CODE, V_REASON);

    public static final NotifyCatalog.Template<SubmitVars> SUBMIT =
            new NotifyCatalog.Template<>(SupplierNotifyConstants.TPL_CHANGE_SUBMIT, SUBMIT_VARS);
    public static final NotifyCatalog.Template<ReviewVars> APPROVED =
            new NotifyCatalog.Template<>(SupplierNotifyConstants.TPL_CHANGE_APPROVED, APPROVED_VARS);
    public static final NotifyCatalog.Template<ReviewVars> REJECTED =
            new NotifyCatalog.Template<>(SupplierNotifyConstants.TPL_CHANGE_REJECTED, REJECTED_VARS);

    @Override
    public List<NotifyCatalog.Template<?>> templates() {
        return List.of(SUBMIT, APPROVED, REJECTED);
    }

    /** 变更提交通知变量 (projects = 项目名串, 由调用方拼装) */
    public record SubmitVars(String supplierName, String reqCode, String fieldCount,
            String projects, String supplierCode) implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SupplierNotifyConstants.VAR_SUPPLIER_NAME, supplierName,
                    SupplierNotifyConstants.VAR_REQ_CODE, reqCode,
                    SupplierNotifyConstants.VAR_FIELD_COUNT, fieldCount,
                    SupplierNotifyConstants.VAR_PROJECTS, projects,
                    SupplierNotifyConstants.VAR_SUPPLIER_CODE, supplierCode);
        }
    }

    /** 变更结果通知变量 (reason 生效分支传空串, 该模板正文无此占位) */
    public record ReviewVars(String reqCode, String reason, String supplierCode)
            implements NotifyCatalog.Vars {

        @Override
        public Map<String, String> values() {
            return Map.of(SupplierNotifyConstants.VAR_REQ_CODE, reqCode,
                    SupplierNotifyConstants.VAR_REASON, reason,
                    SupplierNotifyConstants.VAR_SUPPLIER_CODE, supplierCode);
        }
    }
}
