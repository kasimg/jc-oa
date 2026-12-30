package com.jc.oa.asset.dto;

import com.fasterxml.jackson.annotation.JsonFilter;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.common.permission.FieldAclCategoryConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 资产台账行出参 (契约 asset.md §1, 照前端 AssetItem 逐键): id=资产编号本体 (一物一码)、
 * org 统一出键 (空串 = 旧档无公司段)、price 出 number、buyOn/leaseTo/useTo 出 'YYYY-MM-DD' 缺→''。
 * lease 出原值 (null/false=购买 true=租赁, 存量不回填, 前端 assetLease 归一显示);
 * consumable 归一出键 (null 按 FALSE, AB4)。
 * 状态/持有人不出键 —— 前端从 assetLogs 现算 (原站 bootstrap 不发, 抓包可证);
 * warrantyTo 已随 AS6 停止读写不出键 (warranty_to 列保留不清洗)。
 *
 * <p>B8a: {@code projectName} 为 Q-C 项目显示格 (project code 反查项目名, 悬空回空串,
 * wire 键独立=独立 fieldAcl 开关); 挂 @JsonFilter 三件套后行过 fieldAcl 过闸 —— 登记挂本类一处
 * (聚合/写后整键/读端点三处同一 View 同格, 行 View 不重复挂)。</p>
 */
@JsonFilter(PermissionConstants.FILTER_ID)
@PolicyKey(keys = AssetConstants.KEY_ASSET_ITEMS)
public record AssetItemView(String id, String name, String org, String cat, String sn, String model,
        String dept, String project,
        @Masked(value = Masked.Mode.VISIBLE, category = FieldAclCategoryConstants.IDENTITY) String projectName,
        String place, String buyOn, Object price, Boolean lease,
        Boolean consumable, Boolean isPublic, String leaseTo, String useTo, String note, String at, String by) {
}
