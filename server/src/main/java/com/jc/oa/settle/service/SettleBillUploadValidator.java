package com.jc.oa.settle.service;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.mapping.SettleMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 结算单上传归属闸 (2026-11-07 从严刀): /bill-upload 的单据归属必须 = 会话自己的供应商 —— 供应商账号
 * 替别家上传盖章件/发票并把单子推进待财务确认 = 替别家确认结算材料。供应商会话判据与本批成单资格闸
 * ({@link SettleBillGenValidator}) 同源 {@link RoleView#supplierSession()} (角色为准, 读写两侧单源);
 * 本档 = sid 两级解析 (联系人挂载 / s00xx 编号约定), 供应商角色但 sid 解析不出 (身份链断) 给谁都拒,
 * 同码同文不给探子信号; 非供应商会话 (财务等内部角色) 不设此闸, 通路不变 (STL-0032)。
 */
@Component
@RequiredArgsConstructor
public class SettleBillUploadValidator {

    private final RoleViewSource roleViews;

    /** 供应商会话只能传自己的单: 本档 (sid 解析值) 缺失或 ≠ 单据归属即拒 */
    public void checkOwnBill(Long supplierId) {
        RoleView role = roleViews.current();
        if (!role.supplierSession()) {
            return;
        }
        Long self = SettleMapping.supIdValue(role.sid());
        if (self == null || !self.equals(supplierId)) {
            throw SettleErrorCode.SUP_SELF_UPLOAD.of();
        }
    }
}
