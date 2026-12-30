package com.jc.oa.supplier.service;

import com.jc.oa.supplier.SupplierConstants;
import com.jc.oa.supplier.SupplierErrorCode;
import com.jc.oa.supplier.entity.SupSupplierEntity;
import com.jc.oa.system.sysadmin.service.SysPortalAccountQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 门户登录状态闸 (红线 24: 多行规则判断外置; 2026-11-07 待拍板清账 B6b 拍板, 2026-11-12 放行待完善续填)。
 *
 * <p>只在密码<b>验对之后</b>调用 —— 错密码 / 账号不存在 / 非门户账号仍统一 SUP-0008 (防账号枚举,
 * 在 {@link SupplierPortalService#login} 密码比对段, 不经本闸); 验对即身份已证:
 * 账号停用或档案停用 → SUP-0022; 待供应商完善 → 有待商务确认的单 SUP-0021 (审核中本就不能改资料),
 * 无单 (从未提交 / 已被驳回) → 放行进门户续填 / 改后重提 —— 「待完善只开首页/消息/资料」的受限导航
 * 由门户前端守卫与菜单承载, 会话权限面与激活即会话完全同构, 断线重登不再依赖商务重发链接; 启用 → 放行。
 * 档案状态值域外 (含 null) 按停用保守拒, 照 SupplierWriteService.toggle 先例。</p>
 */
@Component
@RequiredArgsConstructor
public class SupplierLoginValidator {

    private final SupplierQueryService queryService;
    private final SysPortalAccountQuery portalAccountQuery;

    /** 档案与账号状态闸: 启用档放行; 待完善无待审单放行 (续填), 有待审单 SUP-0021; 停用 SUP-0022 */
    public void checkLoginState(SupSupplierEntity supplier, long userId) {
        boolean enabled = Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_ENABLED).equals(supplier.getStatus());
        boolean pending = Integer.valueOf(SupplierConstants.ARCHIVE_STATUS_PENDING).equals(supplier.getStatus());
        if (!portalAccountQuery.enabledOf(userId) || !(enabled || pending)) {
            throw SupplierErrorCode.LOGIN_DISABLED.of();
        }
        // 待完善且已提交待商务确认 → 拒 (审核中不能改资料, 挡着无损失);
        // 无单 (从未提交 / 已被驳回) → 放行进门户续填 / 改后重提 (2026-11-12, 见类注)
        if (pending && queryService.hasPendingChange(supplier.getId())) {
            throw SupplierErrorCode.LOGIN_REVIEW_PENDING.of();
        }
    }
}
