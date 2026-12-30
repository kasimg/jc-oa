package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaTexts.hasText;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.settle.SettleBizReturnConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.service.SettleBizReturnValidator.Input;
import com.jc.oa.settle.service.SettleBizReturnValidator.ItemInput;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 商务退回单元可退性判定 (锁后与预检共用同一口径): 状态窗/快照/在用结算单/原因/沟通确认。 */
@Component
@RequiredArgsConstructor
public class SettleBizReturnGuard {

    private final SettleBillApplyMapper billApplyMapper;
    private final SettleBillMapper billMapper;

    /** 阻断码与文案; null 表示可退 */
    public record Block(String code, String message) {
    }

    /** 一个执行单元的判定结果 (reasons: 行 id → 生效退回原因) */
    public static final class Evaluation {
        private final boolean reversible;
        private final Block block;
        private final boolean needCommunication;
        private final Map<Long, String> reasons;
        private final int status;
        private final Integer version;

        Evaluation(boolean reversible, Block block, boolean needCommunication,
                Map<Long, String> reasons, int status, Integer version) {
            this.reversible = reversible;
            this.block = block;
            this.needCommunication = needCommunication;
            this.reasons = reasons;
            this.status = status;
            this.version = version;
        }

        boolean reversible() {
            return reversible;
        }

        Block block() {
            return block;
        }

        boolean needCommunication() {
            return needCommunication;
        }

        Map<Long, String> reasons() {
            return reasons;
        }

        int status() {
            return status;
        }

        Integer version() {
            return version;
        }
    }

    /** 判定整单元 (BT 整批或单张); 任一条件不满足整单元不可退 */
    public Evaluation evaluate(List<SettleApplyEntity> rows, String batchCode, Input input) {
        int status = rows.get(0).getStatus() == null ? -1 : rows.get(0).getStatus();
        Integer version = rows.get(0).getVersion();
        boolean needCommunication = needCommunicate(status);
        Map<Long, String> reasons = reasonsOf(rows, batchCode, input);
        Block block = blockOf(rows, status, version, batchCode, input, reasons);
        return new Evaluation(block == null, block, needCommunication, reasons, status, version);
    }

    private Block blockOf(List<SettleApplyEntity> rows, int status, Integer version,
            String batchCode, Input input, Map<Long, String> reasons) {
        if (!uniform(rows, status, version)) {
            return new Block(SettleBizReturnConstants.BLOCK_BAD_STATE,
                    SettleBizReturnConstants.MSG_BATCH_INCONSISTENT);
        }
        if (!snapshotsMatch(rows, status, version, batchCode, input)) {
            return new Block(SettleBizReturnConstants.BLOCK_SNAPSHOT_MISMATCH,
                    SettleBizReturnConstants.MSG_SNAPSHOT_MISMATCH);
        }
        Block stateBlock = stateBlock(status, boundActiveBill(rows));
        if (stateBlock != null) {
            return stateBlock;
        }
        if (reasons.values().stream().anyMatch(reason -> !hasText(reason))) {
            return new Block(SettleBizReturnConstants.BLOCK_REASON_REQUIRED,
                    SettleBizReturnConstants.MSG_REASON_REQUIRED);
        }
        if (needCommunicate(status) && !input.communicated()) {
            return new Block(SettleBizReturnConstants.BLOCK_NEED_COMMUNICATION,
                    SettleBizReturnConstants.MSG_NEED_COMMUNICATION);
        }
        return null;
    }

    /** 状态窗与挂单边界单源: 草稿/已回退一律 BAD_STATE, 已结算按挂单与否区分, 在途挂单先拦 */
    private static Block stateBlock(int status, boolean bound) {
        if (status == SettleConstants.APPLY_STATUS_SETTLED) {
            return bound ? block(SettleBizReturnConstants.BLOCK_BOUND_ACTIVE_BILL,
                    SettleBizReturnConstants.MSG_BOUND_ACTIVE_BILL)
                    : block(SettleBizReturnConstants.BLOCK_SETTLED_FIN_REJECT,
                            SettleBizReturnConstants.MSG_SETTLED_FIN_REJECT);
        }
        if (!inFlight(status)) {
            return block(SettleBizReturnConstants.BLOCK_BAD_STATE,
                    SettleBizReturnConstants.MSG_BAD_STATE);
        }
        return bound ? block(SettleBizReturnConstants.BLOCK_BOUND_ACTIVE_BILL,
                SettleBizReturnConstants.MSG_BOUND_ACTIVE_BILL) : null;
    }

    /** AI 只读提示复用同源状态窗判定 (owner=操作人是否具备项目商务退回资格) */
    Block hint(boolean owner, int status, boolean bound) {
        if (!owner) {
            return block(SettleBizReturnConstants.BLOCK_FORBIDDEN,
                    SettleBizReturnConstants.MSG_FORBIDDEN);
        }
        return stateBlock(status, bound);
    }

    private static boolean inFlight(int status) {
        return status >= SettleConstants.APPLY_STATUS_BIZ
                && status <= SettleConstants.APPLY_STATUS_FIN;
    }

    private static boolean needCommunicate(int status) {
        return status >= SettleConstants.APPLY_STATUS_SUP
                && status <= SettleConstants.APPLY_STATUS_FIN;
    }

    private static Block block(String code, String message) {
        return new Block(code, message);
    }

    private static boolean uniform(List<SettleApplyEntity> rows, int status, Integer version) {
        return rows.stream().allMatch(r -> Objects.equals(r.getStatus(), status)
                && Objects.equals(r.getVersion(), version));
    }

    private static boolean snapshotsMatch(List<SettleApplyEntity> rows, int status, Integer version,
            String batchCode, Input input) {
        for (SettleApplyEntity row : rows) {
            ItemInput binding = bindingOf(row, batchCode, input);
            if (binding == null) {
                continue;
            }
            if (binding.expectedStatus() != null && binding.expectedStatus() != status) {
                return false;
            }
            if (binding.expectedVersion() != null && !Objects.equals(binding.expectedVersion(), version)) {
                return false;
            }
        }
        return true;
    }

    private static Map<Long, String> reasonsOf(List<SettleApplyEntity> rows, String batchCode,
            Input input) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (SettleApplyEntity row : rows) {
            ItemInput binding = bindingOf(row, batchCode, input);
            String reason = binding != null && hasText(binding.reason())
                    ? binding.reason() : input.reason();
            out.put(row.getId(), reason);
        }
        return out;
    }

    private static ItemInput bindingOf(SettleApplyEntity row, String batchCode, Input input) {
        ItemInput direct = input.itemOf(text(row.getCode()));
        if (direct != null) {
            return direct;
        }
        String batch = hasText(row.getBatchCode()) ? trim(row.getBatchCode()) : trim(batchCode);
        return hasText(batch) ? input.itemOf(batch) : null;
    }

    private boolean boundActiveBill(List<SettleApplyEntity> rows) {
        List<Long> ids = new ArrayList<>();
        for (SettleApplyEntity row : rows) {
            ids.add(row.getId());
        }
        return SettleBillBindingSupport.anyActiveBill(ids, billApplyMapper, billMapper);
    }
}
