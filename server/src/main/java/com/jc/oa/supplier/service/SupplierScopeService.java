package com.jc.oa.supplier.service;

import com.jc.oa.common.base.OaConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.SupplierScopeSource;
import com.jc.oa.supplier.entity.SupContactEntity;
import com.jc.oa.supplier.mapper.SupContactMapper;
import com.jc.oa.supplier.mapper.SupplierAccountRefMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.supplier.mapping.SupplierMapping;

/**
 * {@link SupplierScopeSource} 实现 (supplier self 白名单的 sid 来源)。
 *
 * <p>解析两级: ① sup_contact.user_id 反查 (BR-SUP-19 权威链「每人一系统账号」, seed 演示账号
 * 靠它挂 cruz 等非 s00xx 形状账号; 主联系人确认回填的运行期账号同链); ② 门户/演示账号编号
 * 约定 s00xx (user_type=1 供应商守卫; 门户激活账号不挂角色, NO_ROLE 会话全靠这一级)。</p>
 *
 * <p>非供应商账号两级全空 → null → 收窄链不进 self 白名单, 主站员工零影响。</p>
 */
@Component
@RequiredArgsConstructor
public class SupplierScopeService implements SupplierScopeSource {

    /** 供应商 user_type (V1 列注释; sys_user 无默认须显式给值的那个字段) */
    private static final Integer USER_TYPE_SUPPLIER = 1;

    private final SupContactMapper contactMapper;
    private final SupplierAccountRefMapper accountRefMapper;

    @Override
    @Transactional(readOnly = true)
    public String sidCodeOf(Long userId) {
        if (userId == null) {
            return null;
        }
        // ① 权威链: 联系人挂账号 (deleted 由 @TableLogic 自动过滤); 同账号多行理论可能, 取首行
        SupContactEntity contact = contactMapper.selectOne(Wrappers.<SupContactEntity>lambdaQuery()
                .eq(SupContactEntity::getUserId, userId)
                .last(OaConstants.SQL_LIMIT_ONE));
        if (contact != null) {
            return SupplierMapping.code(contact.getSupplierId());
        }
        // ② 编号约定: s00xx ↔ S-00xx (门户激活账号必然此形状; user_type 守卫挡住撞形状的员工号)
        SupplierAccountRefMapper.AccountTypeRef user = accountRefMapper.accountTypeOf(userId);
        if (user == null || !USER_TYPE_SUPPLIER.equals(user.utype())) {
            return null;
        }
        Long sid = SupplierMapping.parseAccount(user.uname());
        return sid == null ? null : SupplierMapping.code(sid);
    }
}
