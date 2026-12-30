package com.jc.oa.supplier.service;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.mapping.SupplierMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 供应商自助写口归属闸 (红线 24 外置; 2026-11-07 B6b 收尾从严刀): /draft-save 与 /change-submit 收前端
 * 传来的档案编号, 写闸只判功能点 (supplier.selfEdit) 不判归属 —— 供应商 A 传 B 的编号就能替 B 存草稿、
 * 提交变更 (商务确认后整份资料改成 A 填的内容)。
 *
 * <p>是不是供应商会话以角色为准 ({@link RoleView#supplierSession()} 单源, 与读侧 self 白名单、结算成单闸
 * 同判): 供应商会话的写入目标必须 = 自己的档案 (sid 两级解析: 联系人挂载 / s00xx 编号约定); 供应商角色但
 * sid 解析不出 (身份链断) 无本档, 写哪家都拒 (fail-closed, 此前被当内部角色放行); 非供应商会话 =
 * 内部角色 (商务直改、商务总监代填、管理员修数), 不设此闸, 原写闸通路不变。</p>
 *
 * <p>拒绝口径照行级写闸 (ScopeRules.touchable): 别家档案对供应商「不存在」, 回域 NOT_FOUND (SUP-0002),
 * 与读侧 self 白名单裁掉别家同源; 调用方须在取行之前调用 —— 别家编号、不存在的编号、身份链断三种拒绝
 * 同码同文, 不给探子「这个编号有档」或「你的账号坏了」的信号。</p>
 */
@Component
@RequiredArgsConstructor
public class SupplierSelfWriteValidator {

    private final RoleViewSource roleViews;

    /** 供应商会话只能写自己的档: 本档 (sid 解析值) 缺失或 ≠ 请求编号解析出的档案 id 即拒 (编号非法同拒) */
    public void checkOwnArchive(String code) {
        RoleView role = roleViews.current();
        if (!role.supplierSession()) {
            return;
        }
        Long self = SupplierMapping.parseCode(role.sid());
        if (self == null || !self.equals(SupplierMapping.parseCode(code))) {
            throw SupplierErrorCode.NOT_FOUND.of();
        }
    }
}
