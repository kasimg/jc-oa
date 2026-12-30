package com.jc.oa.settle.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.common.trail.enums.TrailActionEnum;
import com.jc.oa.settle.dto.SettleCustomerHistoryView;
import com.jc.oa.settle.mapper.SettleCustomerHistoryRefMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 客户结算时间线留痕行 → 更正历史视图 (ticket 07) */
public final class SettleCustomerHistoryMapping {

    private SettleCustomerHistoryMapping() {
    }

    /** 多行 ← 留痕投影 (保持传入顺序) */
    public static List<SettleCustomerHistoryView> views(
            List<SettleCustomerHistoryRefMapper.TrailRow> rows) {
        List<SettleCustomerHistoryView> out = new ArrayList<>();
        for (SettleCustomerHistoryRefMapper.TrailRow row : rows == null
                ? List.<SettleCustomerHistoryRefMapper.TrailRow>of() : rows) {
            out.add(view(row));
        }
        return out;
    }

    /** 单行留痕 → 历史视图 (动作码转中文展示词, 变更前后值原样) */
    public static SettleCustomerHistoryView view(SettleCustomerHistoryRefMapper.TrailRow row) {
        return new SettleCustomerHistoryView(
                row.id() == null ? "" : String.valueOf(row.id()),
                OaTexts.text(row.action()), TrailActionEnum.textOf(row.action()),
                row.docVersion(), OaTexts.text(row.actorName()),
                SettleMapping.minute(row.createdAt()),
                row.occurredOn() == null ? "" : row.occurredOn().toString(),
                OaTexts.text(row.reason()), changesOf(row.payload()));
    }

    /** payload.changes → field/label/before/after 视图列表 */
    private static List<SettleCustomerHistoryView.Change> changesOf(String payload) {
        List<SettleCustomerHistoryView.Change> out = new ArrayList<>();
        Object raw = OaJsonb.readMap(payload).get(TrailConstants.KEY_CHANGES);
        if (!(raw instanceof List<?> list)) {
            return out;
        }
        for (Object item : list) {
            if (item instanceof Map<?, ?> map) {
                out.add(new SettleCustomerHistoryView.Change(
                        OaTexts.text(map.get(TrailConstants.KEY_FIELD)),
                        OaTexts.text(map.get(TrailConstants.KEY_LABEL)),
                        map.get(TrailConstants.KEY_BEFORE), map.get(TrailConstants.KEY_AFTER)));
            }
        }
        return out;
    }
}
