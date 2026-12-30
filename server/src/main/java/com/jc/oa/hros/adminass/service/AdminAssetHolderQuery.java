package com.jc.oa.hros.adminass.service;

import com.jc.oa.hros.adminass.mapper.AdminAssetMapper;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 在用资产按持有人计数只读窗口 (2026-11-07 数据域清欠期② K 型: 资产占用口径属行政资产域,
 * 自 PersonnelAdminAssetRefMapper 原样搬入本域 mapper 后在此开口)。只暴露跨域消费方用到的
 * 方法, 返回窗口内嵌 record, 不出 entity; 人事域异动台账「数据资产」列经此取数。
 */
@Service
@RequiredArgsConstructor
public class AdminAssetHolderQuery {

    private final AdminAssetMapper assetMapper;

    /** 持有人资产计数行 (与 AdminAssetMapper.HolderCountRow 同构) */
    public record HolderCountRow(long employeeId, long cnt) {
    }

    /** 在用 (领用未归还) 资产按持有人分组计数 (一次分组查询, 禁写, 只读) */
    @Transactional(readOnly = true)
    public List<HolderCountRow> countsByHolder() {
        return assetMapper.countsByHolder().stream()
                .map(row -> new HolderCountRow(row.employeeId(), row.cnt()))
                .toList();
    }
}
