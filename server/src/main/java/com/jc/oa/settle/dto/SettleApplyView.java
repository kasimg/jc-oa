package com.jc.oa.settle.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.RowSupView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * 结算申请聚合行出参 (PR4-4.3 Map→DTO, 键序/形状与老 applyRowOf 逐键一致; steps/lines 嵌套具名)。
 *
 * <p>行谓词接驳 (FA2 面 5, 记录形直出后谓词不吃 Map): proj 喂 ③④ mine 连带行裁
 * ({@link RowProjView}), sup 喂 supplier self 白名单行归属 ({@link RowSupView})。
 * 本类行内无 fieldAcl 登记金额键 (hide 的 price/bonus 全在嵌套 {@link SettleLineView});
 * B6 起挂三件套 —— supplierName 为 Q-C 跨域显示格 (VISIBLE identity 入登记簿可配, 悬空
 * sup id 回空串), filter 对行内字段恒放行。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = BootstrapKeys.SETTLE_APPLIES)
public record SettleApplyView(String id, String at, String pm, String sup,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String supplierName,
        String proj, String month,
        String payMonth, String payer, String way, String state, Integer ver, String note,
        List<SettleStepView> steps, List<SettleLineView> lines,
        String batch,
        /** 该供应商是否已开通可登录门户的账号 (s00xx 约定, 停用/软删不算) —— PM 提交草稿的硬前置判据由
         *  服务端下发, 前端不再自己拉 /sysadmin/users (那个端点要 user.manage, PM 403 恒判「没开号」) */
        boolean supAccount,
        /** 申请附件 (V309 七键 {id,name,size,type,path,at,by}; 历史行空表) */
        List<SettleFileItemView> attachments,
        /** 待供应商确认且当前版本已有供应商确认留痕 (按批确认只记本家标记; 其余态恒 false) */
        boolean supplierConfirmed) implements RowProjView, RowSupView {

    /** ③④ mine 行裁 proj 读值 (与 Map 行的 proj 键同值同形) */
    @Override
    public Object rowProj() {
        return proj;
    }

    /** supplier self 白名单 sup 归属读值 (与 Map 行的 sup 键同值同形) */
    @Override
    public Object rowSup() {
        return sup;
    }
}
