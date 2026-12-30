package com.jc.oa.hros.approval.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.tablefilter.TableColumnKindEnum;
import com.jc.oa.common.web.tablefilter.TableFilterLabelSupport;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry.ColumnDef;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import com.jc.oa.hros.approval.enums.ApprovalActionEnum;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
import com.jc.oa.hros.approval.enums.ApprovalTypeEnum;
import com.jc.oa.hros.approval.mapper.ApprovalCustomTypeMapper;
import com.jc.oa.hros.approval.mapper.ApprovalUserRefMapper;
import com.jc.oa.hros.approval.mapper.ApprovalUserRefMapper.UserRow;
import com.jc.oa.hros.approval.mapping.ApprovalMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 审批中心三分页列表表头列白名单注册表 (列键与前端 approval/MyTodo/MyRequests 1:1 对齐)。
 */
@Component
@RequiredArgsConstructor
public class ApprovalFilterRegistry {

    private static final String COL_ID = "id";
    private static final String COL_FORM_TYPE = "formTypeText";
    private static final String COL_REASON = "reason";
    private static final String COL_APPLICANT = "applicantName";
    private static final String COL_DATE_RANGE = "dateRange";
    private static final String COL_CREATED_AT = "createdAt";
    private static final String COL_STATUS = "status";
    private static final String COL_ACTION = "actionText";
    private static final String COL_COMMENT = "comment";
    private static final String COL_ACTED_AT = "actedAt";

    private static final String FORM_TYPE_SORT_EXPR = buildFormTypeSortExpr();

    private final ApprovalUserRefMapper userRefMapper;
    private final ApprovalCustomTypeMapper customTypeMapper;

    /** 「待我审批」列白名单 (类型 / 事由 / 发起人 / 日期 / 提交时间)。 */
    public TableFilterRegistry todoRegistry() {
        Map<String, String> userLabels = buildUserLabels();
        Map<Integer, String> customNames = buildCustomNames();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder();
        addFormCommonColumns(builder, userLabels, customNames);
        builder.dateCol(COL_DATE_RANGE, "f.start_date", Set.of(COL_DATE_RANGE, "startDate", "endDate"));
        return builder.build();
    }

    /** 「我发起的 / 我的申请」列白名单 (单号 / 类型 / 事由 / 发起人 / 日期 / 状态 / 提交时间)。 */
    public TableFilterRegistry mineRegistry() {
        Map<String, String> userLabels = buildUserLabels();
        Map<Integer, String> customNames = buildCustomNames();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder();
        builder.column(new ColumnDef(COL_ID, TableColumnKindEnum.TEXT, "CAST(f.id AS TEXT)",
                "f.id", null, Set.of(COL_ID), null, null));
        addFormCommonColumns(builder, userLabels, customNames);
        builder.dateCol(COL_DATE_RANGE, "f.start_date", Set.of(COL_DATE_RANGE, "startDate", "endDate"));
        addStatusColumn(builder);
        return builder.build();
    }

    /** 「已处理」列白名单 (类型 / 事由 / 发起人 / 单据状态 / 我的动作 / 当时意见 / 处理时间)。 */
    public TableFilterRegistry handledRegistry() {
        Map<String, String> userLabels = buildUserLabels();
        Map<Integer, String> customNames = buildCustomNames();
        TableFilterRegistry.Builder builder = TableFilterRegistry.builder();
        addFormCommonColumns(builder, userLabels, customNames);
        addStatusColumn(builder);
        builder.intDictCol(COL_ACTION, "s.action",
                raw -> TableFilterLabelSupport.intLabel(raw, ApprovalActionEnum::textOf),
                kw -> TableFilterLabelSupport.matchIntEnum(
                        ApprovalActionEnum.values(), ApprovalActionEnum::code, ApprovalActionEnum::text, kw),
                Set.of("action", COL_ACTION));
        builder.textCol(COL_COMMENT, "s.comment", Set.of(COL_COMMENT));
        builder.dateCol(COL_ACTED_AT, "s.acted_at", Set.of(COL_ACTED_AT));
        return builder.build();
    }

    private static void addFormCommonColumns(TableFilterRegistry.Builder builder,
            Map<String, String> userLabels, Map<Integer, String> customNames) {
        builder.column(new ColumnDef(
                COL_FORM_TYPE,
                TableColumnKindEnum.INT_DICT,
                "f.form_type",
                FORM_TYPE_SORT_EXPR,
                null,
                Set.of(COL_FORM_TYPE, ApprovalConstants.FORM_TYPE),
                raw -> typeLabel(raw, customNames),
                kw -> matchTypes(kw, customNames)));
        builder.textCol(COL_REASON, "f.reason", Set.of(COL_REASON));
        builder.longDictCol(COL_APPLICANT, "f.applicant_user_id",
                ApprovalSqlSupport.APPLICANT_NAME_EXPR,
                userLabels::get, kw -> TableFilterLabelSupport.matchMapKeys(userLabels, kw),
                Set.of(COL_APPLICANT, "applicantUserId"));
        builder.dateCol(COL_CREATED_AT, "f.created_at", Set.of(COL_CREATED_AT));
    }

    private static void addStatusColumn(TableFilterRegistry.Builder builder) {
        builder.intDictCol(COL_STATUS, "f.status",
                raw -> TableFilterLabelSupport.intLabel(raw, ApprovalStatusEnum::textOf),
                kw -> TableFilterLabelSupport.matchIntEnum(
                        ApprovalStatusEnum.values(), ApprovalStatusEnum::code, ApprovalStatusEnum::text, kw),
                Set.of(COL_STATUS, "statusText"));
    }

    private Map<String, String> buildUserLabels() {
        Map<String, String> labels = new LinkedHashMap<>();
        for (UserRow row : userRefMapper.activeUsers()) {
            labels.put(String.valueOf(row.userId()), OaTexts.text(row.nickname()));
        }
        return labels;
    }

    private Map<Integer, String> buildCustomNames() {
        Map<Integer, String> names = new LinkedHashMap<>();
        for (ApprovalCustomTypeEntity entity : customTypeMapper.listAll()) {
            names.put(entity.getFormType(), OaTexts.text(entity.getName()));
        }
        return names;
    }

    private static String typeLabel(String raw, Map<Integer, String> customNames) {
        Integer code = OaTexts.intOr(raw, null);
        return code == null ? raw : ApprovalMapping.typeTextOf(code, customNames);
    }

    private static List<String> matchTypes(String kw, Map<Integer, String> customNames) {
        String lower = OaTexts.trim(kw).toLowerCase(Locale.ROOT);
        List<String> matched = new ArrayList<>();
        for (ApprovalTypeEnum item : ApprovalTypeEnum.values()) {
            if (item.text().toLowerCase(Locale.ROOT).contains(lower)) {
                matched.add(String.valueOf(item.code()));
            }
        }
        for (Map.Entry<Integer, String> entry : customNames.entrySet()) {
            if (entry.getKey() >= ApprovalConstants.CUSTOM_TYPE_BASE
                    && entry.getValue().toLowerCase(Locale.ROOT).contains(lower)) {
                matched.add(String.valueOf(entry.getKey()));
            }
        }
        return matched;
    }

    private static String buildFormTypeSortExpr() {
        StringBuilder sb = new StringBuilder("CASE WHEN f.form_type >= ")
                .append(ApprovalConstants.CUSTOM_TYPE_BASE)
                .append(" THEN (SELECT NULLIF(BTRIM(ct.name), '') FROM hros_approval_custom_type ct"
                        + " WHERE ct.form_type = f.form_type AND ct.deleted = false LIMIT 1)"
                        + " ELSE CASE f.form_type");
        for (ApprovalTypeEnum item : ApprovalTypeEnum.values()) {
            sb.append(" WHEN ").append(item.code())
                    .append(" THEN '").append(item.text().replace("'", "''")).append("'");
        }
        sb.append(" ELSE NULL END END");
        return sb.toString();
    }
}
