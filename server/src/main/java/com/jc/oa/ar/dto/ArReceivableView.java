package com.jc.oa.ar.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.ar.ArConstants;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.RowProjView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;
import java.util.List;

/**
 * receivables 详情行出参 (契约 §1 逐键; 嵌套 logs/dunLogs 正序、settleFiles 附件) ——
 * 聚合 contributor 与写端点回读共用 (B5 起定位详情 View); 读端点行包见
 * {@link ArReceivableRowView} (砍 4 零消费死键, 两包形状有意不同不对拍, B2 customers 同款)。
 * 脱敏三件套同 {@link com.jc.oa.fin.dto.FinFlowRowView}: fieldAcl.hide 命中 amount
 * (tax 词表键本行无)。嵌套三层经老链递归核对无词表键, 无需标注。
 * customerShort 为 Q-C 跨域显示格 (B5 新挂 VISIBLE identity, wire 键独立 = 独立开关,
 * 与 customers 键 short 格互不牵连; 悬空 customerId 回空串与 customer "" 同律)。
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = ArConstants.KEY_RECEIVABLES)
public record ArReceivableView(String id, String customer,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String customerShort, String proj,
        @Masked(value = Masked.Mode.HIDE, category = FieldAclCategoryConstants.MONEY) Object amount, String state, String due, String gotAt,
        String invoice, int dunning, String remark, List<ArLogView> logs,
        List<ArDunLogView> dunLogs, List<ArFileView> settleFiles) implements RowProjView {

    /** ③④ mine 行裁 proj 读值 (FA2 面 2: 行直出记录形, 谓词不再吃 Map) */
    @Override
    public Object rowProj() {
        return proj;
    }
}
