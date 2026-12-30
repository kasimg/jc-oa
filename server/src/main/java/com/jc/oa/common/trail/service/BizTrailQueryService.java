package com.jc.oa.common.trail.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.common.trail.dto.TimelineQuery;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.entity.BizTrailRecordEntity;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.enums.TrailKindEnum;
import com.jc.oa.common.trail.enums.TrailVisibilityEnum;
import com.jc.oa.common.trail.mapper.BizTrailRecordMapper;
import com.jc.oa.common.trail.mapping.TrailMapping;
import com.jc.oa.common.trail.util.TrailMasker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 统一业务时间线读服务 (ticket 02): 多维筛选后按角色裁客户敏感侧/供应商可见范围, 再逐行脱敏映射。
 * 项目数据范围 (mine 项目并集) 与供应商 self 白名单的二次兜底由 ReadGate/ScopeRules 统一执行。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class BizTrailQueryService {

    private static final String DATE_EXPR = "coalesce(occurred_on, (created_at at time zone 'Asia/Shanghai')::date)";

    private final BizTrailRecordMapper mapper;
    private final BizTrailValidator validator;
    private final TrailMasker masker;

    public List<TimelineRowView> timeline(TimelineQuery query, RoleView role) {
        TimelineQuery q = query == null ? TimelineQuery.of(null, null, null, null, null, null, null) : query;
        validator.validateQuery(q);
        if (role == null || (role.supplierSession() && !OaTexts.hasText(role.sid()))) {
            return List.of();
        }
        LambdaQueryWrapper<BizTrailRecordEntity> wrapper = buildQuery(q);
        applyRole(wrapper, role);
        List<BizTrailRecordEntity> rows = mapper.selectList(wrapper);
        Long actorId = ActorUtils.idOrNull();
        Set<Long> userIds = draftCreateNeedsUserIds(rows, role)
                ? new HashSet<>(mapper.existingUserIds()) : Set.of();
        List<TimelineRowView> out = new ArrayList<>(rows.size());
        for (BizTrailRecordEntity row : rows) {
            if (!visibleDraftTrail(row, role, actorId, userIds)) {
                continue;
            }
            TrailMasker.MaskedRow masked = masker.mask(row, role);
            out.add(TrailMapping.row(row, masked.payload(), masked.reason(), masked.actorName()));
        }
        return out;
    }

    /** 单据最新原始凭证及识别结果行 (docId + 来源视图; 供发票读侧对照) */
    public record LatestSource(Long docId, TimelineRowView.SourceView source) {
    }

    /** 单据最新的原始凭证及识别结果 (发票读侧重读原件/OCR 原值/确认值/差异) */
    public TimelineRowView.SourceView latestSource(String docType, Long docId) {
        if (docId == null) {
            return null;
        }
        List<LatestSource> rows = latestSources(docType, List.of(docId));
        return rows.isEmpty() ? null : rows.get(0).source();
    }

    /** 批量取各单据最新一条原始凭证及识别结果 (一次查禁 N+1; 同单多条取 id 最大) */
    public List<LatestSource> latestSources(String docType, Collection<Long> docIds) {
        List<LatestSource> out = new ArrayList<>();
        if (docIds == null || docIds.isEmpty()) {
            return out;
        }
        TrailDocTypeEnum type = TrailDocTypeEnum.of(docType);
        String canonical = type == null ? OaTexts.trim(docType) : type.code();
        List<BizTrailRecordEntity> rows = mapper.selectList(Wrappers.<BizTrailRecordEntity>lambdaQuery()
                .eq(BizTrailRecordEntity::getDocType, canonical)
                .eq(BizTrailRecordEntity::getKind, TrailKindEnum.SOURCE_DOC.code())
                .in(BizTrailRecordEntity::getDocId, docIds)
                .orderByDesc(BizTrailRecordEntity::getId));
        Map<Long, Boolean> seen = new LinkedHashMap<>();
        for (BizTrailRecordEntity row : rows) {
            if (row.getDocId() != null && seen.putIfAbsent(row.getDocId(), Boolean.TRUE) == null) {
                out.add(new LatestSource(row.getDocId(), TrailMapping.sourcePayload(row.getPayload())));
            }
        }
        return out;
    }

    private LambdaQueryWrapper<BizTrailRecordEntity> buildQuery(TimelineQuery q) {
        LambdaQueryWrapper<BizTrailRecordEntity> w = Wrappers.lambdaQuery();
        applyTextFilters(w, q);
        applyDateFilters(w, q);
        w.orderByDesc(BizTrailRecordEntity::getCreatedAt).orderByDesc(BizTrailRecordEntity::getId);
        return w;
    }

    private void applyTextFilters(LambdaQueryWrapper<BizTrailRecordEntity> w, TimelineQuery q) {
        String project = OaTexts.trim(q.project());
        if (OaTexts.hasText(project)) {
            w.and(x -> x.eq(BizTrailRecordEntity::getProjectCode, project)
                    .or().apply("project_codes @> {0}::jsonb", OaJsonb.write(List.of(project))));
        }
        String doc = OaTexts.trim(q.doc());
        if (OaTexts.hasText(doc)) {
            TrailDocTypeEnum docTypeEnum = TrailDocTypeEnum.of(doc);
            String typeTerm = docTypeEnum == null ? doc : docTypeEnum.code();
            w.and(x -> x.like(BizTrailRecordEntity::getDocCode, doc)
                    .or().eq(BizTrailRecordEntity::getDocType, typeTerm));
        }
        String docType = OaTexts.trim(q.docType());
        if (OaTexts.hasText(docType)) {
            TrailDocTypeEnum type = TrailDocTypeEnum.of(docType);
            w.eq(BizTrailRecordEntity::getDocType, type == null ? docType : type.code());
        }
        String operator = OaTexts.trim(q.operator());
        if (OaTexts.hasText(operator)) {
            w.like(BizTrailRecordEntity::getActorName, operator);
        }
        String event = OaTexts.trim(q.event());
        if (OaTexts.hasText(event)) {
            TrailKindEnum kind = TrailKindEnum.of(event);
            w.eq(BizTrailRecordEntity::getKind, kind == null ? event : kind.code());
        }
    }

    private void applyDateFilters(LambdaQueryWrapper<BizTrailRecordEntity> w, TimelineQuery q) {
        LocalDate from = OaTime.parseDate(OaTexts.trim(q.from()));
        LocalDate to = OaTime.parseDate(OaTexts.trim(q.to()));
        if (from != null) {
            w.apply(DATE_EXPR + " >= {0}", from);
        }
        if (to != null) {
            w.apply(DATE_EXPR + " <= {0}", to);
        }
    }

    private void applyRole(LambdaQueryWrapper<BizTrailRecordEntity> w, RoleView role) {
        if (role.supplierSession()) {
            w.eq(BizTrailRecordEntity::getVisibility, TrailVisibilityEnum.SUPPLIER.code())
                    .eq(BizTrailRecordEntity::getSupplierCode, OaTexts.trim(role.sid()))
                    .in(BizTrailRecordEntity::getDocType, TrailDocTypeEnum.executionCodes());
            return;
        }
        if (!role.money()) {
            w.notIn(BizTrailRecordEntity::getDocType, TrailDocTypeEnum.customerSensitiveCodes());
        }
    }

    private static boolean draftCreateNeedsUserIds(List<BizTrailRecordEntity> rows, RoleView role) {
        if (role.supplierSession()) {
            return false;
        }
        return rows.stream().anyMatch(r -> TrailDocTypeEnum.SETTLE_APPLY.code().equals(r.getDocType())
                && isDraftCreation(r, OaJsonb.readMap(r.getPayload())));
    }

    private static boolean isDraftCreation(BizTrailRecordEntity row, Map<String, Object> payload) {
        String action = OaTexts.trim(row.getAction());
        boolean create = TrailConstants.ACTION_SETTLE_CREATE.equalsIgnoreCase(action);
        boolean toDraft = TrailConstants.STATUS_SETTLE_DRAFT.equals(OaTexts.trim(
                String.valueOf(payload.getOrDefault(TrailConstants.KEY_TO_STATUS, ""))));
        boolean fromEmpty = OaTexts.trim(
                String.valueOf(payload.getOrDefault(TrailConstants.KEY_FROM_STATUS, ""))).isEmpty();
        return create || (fromEmpty && toDraft);
    }

    /** 存量草稿/撤回留痕过滤 (ADR-0022): 供应商永不可见; 内部仅过滤他人直接新建草稿 (在册 ID 优先, 悬空回落姓名) */
    private static boolean visibleDraftTrail(BizTrailRecordEntity row, RoleView role,
            Long actorId, Set<Long> existingUserIds) {
        if (!TrailDocTypeEnum.SETTLE_APPLY.code().equals(row.getDocType())) {
            return true;
        }
        String action = OaTexts.trim(row.getAction());
        boolean withdraw = TrailConstants.ACTION_SETTLE_WITHDRAW.equalsIgnoreCase(action);
        Map<String, Object> payload = OaJsonb.readMap(row.getPayload());
        boolean toDraft = TrailConstants.STATUS_SETTLE_DRAFT.equals(OaTexts.trim(
                String.valueOf(payload.getOrDefault(TrailConstants.KEY_TO_STATUS, ""))));
        if (role.supplierSession()) {
            return !TrailConstants.ACTION_SETTLE_CREATE.equalsIgnoreCase(action) && !withdraw && !toDraft;
        }
        if (!isDraftCreation(row, payload)) {
            return true;
        }
        if (row.getActorId() != null && existingUserIds.contains(row.getActorId())) {
            return row.getActorId().equals(actorId);
        }
        return OaTexts.hasText(role.nickname()) && role.nickname().equals(row.getActorName());
    }
}
