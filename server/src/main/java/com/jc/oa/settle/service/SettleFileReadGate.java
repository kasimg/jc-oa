package com.jc.oa.settle.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.file.FileBizReadGate;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * settle 路径文件读闸 (V309): 实现 common SPI {@link FileBizReadGate}, 接管
 * settle/... 的 download/preview (两端口同闸)。内部角色持结算域任一点 (SETTLE_READ_POINTS 11 点)
 * 即读; admin 基线由 {@link PointGate} 恒通; 不做行级归属 (路径含 12hex 随机段)。
 *
 * <p>供应商会话 (2026-12-21): 结算申请附件不给供应商看 —— 只放行归属本档结算单的
 * stamp/inv 材料 (门户发票/盖章件下载既有通路); 申请附件、别家单据、身份链断一律拒。
 * 判据与写侧同源 {@link RoleView#supplierSession()}。</p>
 */
@Component
@RequiredArgsConstructor
public class SettleFileReadGate implements FileBizReadGate {

    private final PointGate pointGate;
    private final RoleViewSource roleViews;
    private final SettleBillMapper billMapper;

    @Override
    public String biz() {
        return SettleConstants.DOMAIN;
    }

    @Override
    public boolean allows(String path) {
        RoleView role = roleViews.current();
        if (role != null && role.supplierSession()) {
            return supplierAllows(path, SettleMapping.supIdValue(role.sid()));
        }
        return pointGate.holds(SettleConstants.SETTLE_READ_POINTS.toArray(new String[0]));
    }

    /** 供应商会话: 仅本档结算单 stamp/inv 材料可读 (path 空/无 sid = fail-closed) */
    private boolean supplierAllows(String path, Long self) {
        if (self == null || path == null || path.isBlank()) {
            return false;
        }
        String probe = OaJsonb.write(List.of(Map.of(SettleConstants.PATH, path)));
        return billMapper.countOwnBillFiles(self, probe) > 0;
    }
}
