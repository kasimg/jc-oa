package com.jc.oa.asset.dto;

import java.util.List;

/** CSV 批量导入出参: 写后整键两段 + 导入计数 (AS6 只建不覆盖: created/skipped;
 *  dups 随 2026-10-22 判重编码化退役, 编号重走 issues)
 *  与坏行提示 (issues=格式/值域/编号重坏行)。 */
public record AssetImportView(List<AssetItemView> assetItems, List<AssetLogView> assetLogs,
        int created, int skipped, List<AssetIssueView> issues) {
}
