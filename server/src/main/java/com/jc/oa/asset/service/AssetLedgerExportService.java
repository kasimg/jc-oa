package com.jc.oa.asset.service;

import com.jc.oa.asset.AssetConstants;
import com.jc.oa.asset.dto.AssetLedgerView;
import com.jc.oa.asset.enums.AssetColumnEnum;
import com.jc.oa.asset.util.AssetSheetUtils;
import com.jc.oa.common.base.OaConstants;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 台账 xlsx 生成 (POST /api/asset/ledger-export) —— 数据行装配走 {@link AssetQueryService#ledgerRows}
 * (与前端 exportLedgerCsv 18 列同构, 行集吃域内读闸), 本类只定「哪几列挂下拉」: 使用部门吃组织树
 * 全量未删部门 (V325), 类别吃字典实时启用行, 是否租赁/是否易耗品是固定两值 (与导入绑定词表同源)。
 * 使用区域/项目维持自由文本 (Q7 裁:
 * 无字典源 / 列表长且会变, 手输错名由导入 issues 兜底)。持有人列挂「在库 / 公共」两值哨兵下拉
 * (2026-11-02 公共持有人刀; 下拉本就不锁输入 —— AssetSheetUtils 注, 人名照手打); 起提日期自由文本。
 * hideData=true = 纯表头 + 下拉的「下载模板」(Q9 裁: 与导出台账同一副 18 列列头)。
 */
@Service
@RequiredArgsConstructor
public class AssetLedgerExportService {

    /** 台账 18 列里挂数据验证的五列列号 (0 基, 单源在此) */
    private static final int COL_ORG = 1;
    private static final int COL_CAT = 3;
    private static final int COL_LEASE = 8;
    private static final int COL_CONSUMABLE = 9;
    private static final int COL_IS_PUBLIC = 10;
    private static final int COL_HOLDER = 16;

    private final AssetQueryService query;

    /** 生成台账/模板 xlsx 字节 (template=true 剥数据行只留表头+下拉) */
    public byte[] exportXlsx(boolean template) {
        List<AssetLedgerView> rows = template ? List.of() : query.ledgerRows();
        return AssetSheetUtils.writeLedger(AssetColumnEnum.ledgerHeaders(), cells(rows), dropdowns(), template);
    }

    /** 行 → 单元格列表 (全文本; 顺序 = 表头 18 列)。字段非空由 ledgerRow 侧 text() 保证,
     *  唯 price 可空 (null → 空串, 与 CSV 轨 0→空/空值留空同形) */
    private static List<List<Object>> cells(List<AssetLedgerView> rows) {
        List<List<Object>> out = new ArrayList<>();
        for (AssetLedgerView r : rows) {
            out.add(List.of(r.code(), r.org(), r.name(), r.cat(), r.model(), r.sn(),
                    r.buyOn(), r.price() == null ? OaConstants.EMPTY : r.price().toPlainString(),
                    r.lease(), r.consumable(), r.isPublic(), r.due(), r.place(), r.dept(),
                    r.project(), r.note(), r.holder(), r.firstOn(), r.status()));
        }
        return out;
    }

    /** 下拉选项 (列号 → 值列表, LinkedHashMap 保持列序): 使用部门取组织树部门名 (V325),
     *  类别取字典启用行中文名, 租赁/易耗品取固定两值词 (导入只认这两值, 下拉与拒收句自洽);
     *  持有人取两哨兵 (在库/公共, 与导入 AssetHolderUtils 归一同源; 下拉不锁输入, 人名照手打) */
    private Map<Integer, List<String>> dropdowns() {
        Map<Integer, List<String>> out = new LinkedHashMap<>();
        out.put(COL_ORG, new ArrayList<>(query.orgLabels().values()));
        out.put(COL_CAT, new ArrayList<>(query.dictLabels(AssetConstants.DICT_TYPE_CAT).values()));
        out.put(COL_LEASE, List.of(AssetConstants.LEASE_BUY, AssetConstants.LEASE_RENT));
        out.put(COL_CONSUMABLE, List.of(AssetConstants.CONSUMABLE_NO, AssetConstants.CONSUMABLE_YES));
        out.put(COL_IS_PUBLIC, List.of(AssetConstants.PUBLIC_NO, AssetConstants.PUBLIC_YES));
        out.put(COL_HOLDER, List.of(AssetConstants.HOLDER_IN_STOCK, AssetConstants.HOLDER_PUBLIC));
        return out;
    }
}
