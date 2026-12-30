package com.jc.oa.reim.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import com.jc.oa.reim.ReimConstants;
import java.util.List;

/**
 * 报销单聚合行出参 (契约 §1 逐键): amount=JSON number 口径 (outNum), logs 正序,
 * invFiles = 载体 JSONB 解析的动态数组 (发票附件条目, 结构照前端 ReimInvFile, 不具名化)。
 *
 * <p>脱敏三件套 (FA2 面 5, 判定源恒 permission-policy.json 的 fieldAcl[reimbursements]
 * .hide=["amount"]): 本键同属 moneyExempt —— 豁免语义 = 金额字段对<b>全员</b>恒明文
 * (与登记默认 HIDE 的金额键相反), 注解只作登记簿 + 生成链源材料, 运行期由 moneyExempt 早退兜住
 * (settle 两键同款划界)。行谓词接驳: proj 喂 ③④ mine 连带行裁 ({@link RowProjView});
 * supplier self 白名单无本键 (整键不发)。</p>
 *
 * <p>projName 为 B8b Q-C 项目显示格 (@Masked VISIBLE identity, code 反查 prj_project.name
 * 悬空回空串; wire 键独立 = 独立 fieldAcl 开关), 聚合/写回读/读端点行包三处同格。</p>
 *
 * <p>approvalFormId = 引擎单回写锚 (原生轨 /launch 单恒 null): 报销抽屉发票双读取数键
 * (杂项修复刀 2026-11-13, 镜像 invFiles 引擎轨恒空, 前端按此键拉审批单取行内附件)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ReimConstants.KEY_REIMBURSEMENTS)
public record ReimRowView(String id, int ver, String person, String account, String dept,
        String reason, String payNote, String feeType, String proj,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String projName,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount, String state,
        String month, String occurredOn, String attributionMonth, String node, String payAt, String rdCat, String rdProj,
        List<ReimLogView> logs, List<Object> invFiles, Long approvalFormId) implements RowProjView {

    /** ③④ mine 行裁 proj 读值 (与 Map 行的 proj 键同值同形) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
