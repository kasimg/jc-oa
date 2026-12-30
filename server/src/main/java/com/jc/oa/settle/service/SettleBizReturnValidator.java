package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.settle.SettleBizReturnConstants;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.dto.SettleBizReturnRequest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 商务退回请求归一与入口值域校验 (条目数/单号/原因长度/快照必填)。 */
@Component
public class SettleBizReturnValidator {

    /** 归一后的条目 */
    public record ItemInput(String id, String reason, Integer expectedStatus, Integer expectedVersion) {
    }

    /** 归一后的请求 (去重保序, 原因已 trim) */
    public record Input(String reason, boolean communicated, List<ItemInput> items) {

        /** 按 id 取请求条目 (无则 null) */
        public ItemInput itemOf(String id) {
            for (ItemInput item : items) {
                if (item.id().equals(id)) {
                    return item;
                }
            }
            return null;
        }
    }

    /** 入口归一+校验: 条目 1..200、单号必填、原因长度受控; requireSnapshots=true 时每张须带状态版本快照 */
    public Input normalize(SettleBizReturnRequest req, boolean requireSnapshots) {
        if (req == null || req.items() == null || req.items().isEmpty()
                || req.items().size() > SettleBizReturnConstants.BATCH_MAX) {
            throw SettleErrorCode.BIZ_RETURN_ITEMS_INVALID.of();
        }
        String shared = checkedReason(req.reason());
        List<ItemInput> items = new ArrayList<>();
        Map<String, ItemInput> seen = new LinkedHashMap<>();
        for (SettleBizReturnRequest.Item raw : req.items()) {
            ItemInput item = normalizeItem(raw, requireSnapshots);
            if (!seen.containsKey(item.id())) {
                items.add(item);
                seen.put(item.id(), item);
            }
        }
        return new Input(shared, Boolean.TRUE.equals(req.communicatedWithSupplier()), items);
    }

    private static ItemInput normalizeItem(SettleBizReturnRequest.Item raw, boolean requireSnapshots) {
        if (raw == null || !hasText(trim(raw.id()))) {
            throw SettleErrorCode.BIZ_RETURN_ITEMS_INVALID.of();
        }
        if (requireSnapshots && (raw.expectedStatus() == null || raw.expectedVersion() == null)) {
            throw SettleErrorCode.BIZ_RETURN_SNAPSHOT_REQUIRED.of();
        }
        String reason = checkedReason(raw.reason());
        return new ItemInput(trim(raw.id()), reason, raw.expectedStatus(), raw.expectedVersion());
    }

    private static String checkedReason(String value) {
        String reason = trim(value);
        if (reason.length() > SettleBizReturnConstants.REASON_MAX) {
            throw SettleErrorCode.BIZ_RETURN_ITEMS_INVALID.of();
        }
        return reason;
    }
}
