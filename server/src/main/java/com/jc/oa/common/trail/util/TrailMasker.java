package com.jc.oa.common.trail.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.common.trail.TrailFieldRules;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailSourceEnum;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 时间线读侧脱敏器 (ticket 02): 复用既有字段 ACL 判定 (原读键 + 原字段名) 与角色金额基线,
 * 对动态 payload (前后值/识别值/快照金额) 做服务端脱敏; 供应商会话默认最小可见 (白名单字段/无内部说明)。
 */
@Component
@RequiredArgsConstructor
public class TrailMasker {

    private static final String SUPPLIER_ACTOR_MASK = "我方";

    private final PermissionPolicy policy;

    /** 对外入参脱敏结果: payload + 顶层 reason/actorName (供应商走最小可见) */
    public record MaskedRow(Map<String, Object> payload, String reason, String actorName) {
    }

    public MaskedRow mask(BizTrailRecordEntity row, RoleView role) {
        Map<String, Object> payload = OaJsonb.readMap(row.getPayload());
        if (role == null) {
            return new MaskedRow(payload, OaTexts.text(row.getReason()), OaTexts.text(row.getActorName()));
        }
        if (role.supplierSession()) {
            supplierPayload(payload);
            aclPayload(row, payload, role);
            String actor = TrailSourceEnum.SYSTEM.code().equals(row.getSource())
                    ? OaTexts.text(row.getActorName()) : SUPPLIER_ACTOR_MASK;
            return new MaskedRow(payload, TrailConstants.NO_REASON, actor);
        }
        aclPayload(row, payload, role);
        return new MaskedRow(payload, OaTexts.text(row.getReason()), OaTexts.text(row.getActorName()));
    }

    /** 供应商默认最小可见: 只留白名单字段变更与附件, 去掉识别原值/差异/快照 */
    private void supplierPayload(Map<String, Object> payload) {
        if (payload.get(TrailConstants.KEY_CHANGES) instanceof List<?> list) {
            List<Object> kept = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> raw
                        && TrailFieldRules.supplierSafe(OaTexts.text(raw.get(TrailConstants.KEY_FIELD)))) {
                    kept.add(item);
                }
            }
            payload.put(TrailConstants.KEY_CHANGES, kept);
        }
        payload.remove(TrailConstants.KEY_OCR_RAW);
        payload.remove(TrailConstants.KEY_CONFIRMED);
        payload.remove(TrailConstants.KEY_DIFF);
        payload.remove(TrailConstants.KEY_SNAPSHOT);
    }

    private void aclPayload(BizTrailRecordEntity row, Map<String, Object> payload, RoleView role) {
        maskChanges(row, payload, role);
        maskSource(row, payload, role);
        maskSnapshot(row, payload, role);
    }

    private void maskChanges(BizTrailRecordEntity row, Map<String, Object> payload, RoleView role) {
        if (!(payload.get(TrailConstants.KEY_CHANGES) instanceof List<?> list)) {
            return;
        }
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> raw)) {
                continue;
            }
            Map<String, Object> change = cast(raw);
            Masked.Mode mode = maskMode(row, OaTexts.text(change.get(TrailConstants.KEY_FIELD)),
                    OaTexts.text(change.get(TrailConstants.KEY_LABEL)), role);
            redact(change, mode);
        }
    }

    private void maskSource(BizTrailRecordEntity row, Map<String, Object> payload, RoleView role) {
        maskAnyMap(row, asMap(payload.get(TrailConstants.KEY_OCR_RAW)), role);
        maskAnyMap(row, asMap(payload.get(TrailConstants.KEY_CONFIRMED)), role);
        maskAnyMap(row, asMap(payload.get(TrailConstants.KEY_DIFF)), role);
    }

    private void maskAnyMap(BizTrailRecordEntity row, Map<String, Object> map, RoleView role) {
        if (map == null) {
            return;
        }
        for (String key : new ArrayList<>(map.keySet())) {
            Object value = map.get(key);
            if (TrailFieldRules.isAmount(key, key)) {
                Masked.Mode mode = maskMode(row, key, key, role);
                if (mode == Masked.Mode.HIDE) {
                    map.remove(key);
                    continue;
                }
                if (mode == Masked.Mode.MASK) {
                    map.put(key, marker(value));
                    continue;
                }
            }
            maskNested(row, value, role);
        }
    }

    private void maskNested(BizTrailRecordEntity row, Object value, RoleView role) {
        if (value instanceof Map<?, ?> nested) {
            maskAnyMap(row, cast(nested), role);
        } else if (value instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    maskAnyMap(row, cast(m), role);
                }
            }
        }
    }

    private void maskSnapshot(BizTrailRecordEntity row, Map<String, Object> payload, RoleView role) {
        Map<String, Object> snap = asMap(payload.get(TrailConstants.KEY_SNAPSHOT));
        if (snap == null) {
            return;
        }
        boolean anyHidden = false;
        if (snap.get(TrailConstants.KEY_AMOUNTS) instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> raw) {
                    anyHidden |= maskSnapshotAmount(row, cast(raw), role);
                }
            }
        }
        if (anyHidden) {
            snap.put(TrailConstants.KEY_DIFF, null);
            snap.put(TrailConstants.KEY_BASIS, null);
        }
    }

    private boolean maskSnapshotAmount(BizTrailRecordEntity row, Map<String, Object> item, RoleView role) {
        Masked.Mode mode = maskMode(row, OaTexts.text(item.get(TrailConstants.KEY_FIELD)),
                OaTexts.text(item.get(TrailConstants.KEY_LABEL)), role);
        if (mode == Masked.Mode.HIDE) {
            item.put(TrailConstants.KEY_VALUE, null);
            item.put(TrailConstants.KEY_MASKED, true);
            return true;
        }
        if (mode == Masked.Mode.MASK) {
            item.put(TrailConstants.KEY_VALUE, marker(item.get(TrailConstants.KEY_VALUE)));
            item.put(TrailConstants.KEY_MASKED, true);
        }
        return false;
    }

    private void redact(Map<String, Object> item, Masked.Mode mode) {
        if (mode == Masked.Mode.HIDE) {
            item.put(TrailConstants.KEY_BEFORE, null);
            item.put(TrailConstants.KEY_AFTER, null);
            item.put(TrailConstants.KEY_MASKED, true);
        } else if (mode == Masked.Mode.MASK) {
            item.put(TrailConstants.KEY_BEFORE, marker(item.get(TrailConstants.KEY_BEFORE)));
            item.put(TrailConstants.KEY_AFTER, marker(item.get(TrailConstants.KEY_AFTER)));
            item.put(TrailConstants.KEY_MASKED, true);
        }
    }

    /** 既有字段 ACL 原键判定优先; 客户敏感侧且非金额角色时金额类兜底隐藏 */
    private Masked.Mode maskMode(BizTrailRecordEntity row, String field, String label, RoleView role) {
        if (role == null) {
            return Masked.Mode.HIDE;
        }
        TrailFieldRules.AclTarget target = TrailFieldRules.aclTarget(row.getDocType(), field);
        if (target != null) {
            return policy.resolve(target.readKey(), target.field(), role);
        }
        if (TrailDocTypeEnum.isCustomerSensitive(row.getDocType()) && !role.money()
                && TrailFieldRules.isAmount(field, label)) {
            return Masked.Mode.HIDE;
        }
        return Masked.Mode.VISIBLE;
    }

    private static Object marker(Object value) {
        return value == null ? null : TrailConstants.MASK_MARKER;
    }

    private static Map<String, Object> asMap(Object value) {
        return value instanceof Map<?, ?> m ? cast(m) : null;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> raw) {
        return (Map<String, Object>) raw;
    }
}
