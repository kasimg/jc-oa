package com.jc.oa.demand.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.demand.DemandAiTexts;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.dto.DemandAiIssueView;
import com.jc.oa.demand.dto.DemandAiPreviewResult;
import com.jc.oa.demand.dto.DemandAttachRequest;
import com.jc.oa.demand.dto.DemandCreateRequest;
import com.jc.oa.demand.enums.DemandPriorityEnum;
import com.jc.oa.demand.mapper.DemandDictRefMapper;
import com.jc.oa.demand.mapper.DemandSysConfigRefMapper;
import com.jc.oa.demand.mapper.DemandUserRefMapper;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * AI 需求预检规则闸: 逐项收集标题/描述/分类/优先级/期望日期/附件/受理人问题 (不抛异常),
 * 未指定受理人时回退系统设置里的默认受理人; 受理人仍走启用账号校验。
 */
@Component
@RequiredArgsConstructor
public class DemandAiValidator {

    private final DemandDictRefMapper dictRef;
    private final DemandUserRefMapper userRef;
    private final DemandSysConfigRefMapper configRef;

    /** 校验并归一化请求; issues 为空即可提交 */
    public DemandAiPreviewResult validate(DemandCreateRequest req) {
        List<DemandAiIssueView> issues = new ArrayList<>();
        String title = title(req.title(), issues);
        String description = description(req.description(), issues);
        String category = category(req.category(), issues);
        int priority = priority(req.priority(), issues);
        String dueDate = dueDate(req.dueDate(), issues);
        attachments(req.attachments(), issues);
        Handler handler = handler(req.handlerId(), issues);
        return new DemandAiPreviewResult(issues.isEmpty(), title, description, category, priority,
                DemandPriorityEnum.textOf(priority), dueDate,
                handler == null ? null : handler.userId(),
                handler == null ? null : handler.displayName(), issues);
    }

    private static String title(String raw, List<DemandAiIssueView> issues) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            issues.add(issue(DemandAiTexts.FIELD_TITLE, DemandAiTexts.CODE_TITLE_REQUIRED,
                    DemandAiTexts.MSG_TITLE_REQUIRED));
        } else if (value.length() > DemandConstants.TITLE_MAX) {
            issues.add(issue(DemandAiTexts.FIELD_TITLE, DemandAiTexts.CODE_TITLE_TOO_LONG,
                    String.format(DemandAiTexts.FMT_TITLE_TOO_LONG, DemandConstants.TITLE_MAX)));
        }
        return value;
    }

    private static String description(String raw, List<DemandAiIssueView> issues) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            issues.add(issue(DemandAiTexts.FIELD_DESCRIPTION,
                    DemandAiTexts.CODE_DESCRIPTION_REQUIRED,
                    DemandAiTexts.MSG_DESCRIPTION_REQUIRED));
        } else if (value.length() > DemandConstants.DESC_MAX) {
            issues.add(issue(DemandAiTexts.FIELD_DESCRIPTION,
                    DemandAiTexts.CODE_DESCRIPTION_TOO_LONG,
                    String.format(DemandAiTexts.FMT_DESCRIPTION_TOO_LONG, DemandConstants.DESC_MAX)));
        }
        return value;
    }

    private String category(String raw, List<DemandAiIssueView> issues) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty() || !dictRef.values(DemandConstants.DICT_CAT).contains(value)) {
            issues.add(issue(DemandAiTexts.FIELD_CATEGORY, DemandAiTexts.CODE_CATEGORY_BAD,
                    DemandAiTexts.MSG_CATEGORY_BAD));
        }
        return value;
    }

    private static int priority(Integer raw, List<DemandAiIssueView> issues) {
        if (raw == null) {
            return DemandConstants.DEFAULT_PRIORITY;
        }
        if (DemandPriorityEnum.ofCode(raw) == null) {
            issues.add(issue(DemandAiTexts.FIELD_PRIORITY, DemandAiTexts.CODE_INVALID_INPUT,
                    DemandAiTexts.MSG_PRIORITY_BAD));
        }
        return raw;
    }

    private static String dueDate(String raw, List<DemandAiIssueView> issues) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            return null;
        }
        LocalDate date = OaTime.parseDate(value);
        if (date == null) {
            issues.add(issue(DemandAiTexts.FIELD_DUE_DATE, DemandAiTexts.CODE_INVALID_INPUT,
                    DemandAiTexts.MSG_DUE_DATE_BAD));
            return null;
        }
        return OaTime.DATE.format(date);
    }

    private static void attachments(List<DemandAttachRequest> items, List<DemandAiIssueView> issues) {
        List<DemandAttachRequest> source = items == null ? List.of() : items;
        if (source.size() > DemandConstants.ATTACH_MAX) {
            issues.add(issue(DemandAiTexts.FIELD_ATTACHMENTS, DemandAiTexts.CODE_INVALID_INPUT,
                    DemandAiTexts.MSG_ATTACH_MAX));
            return;
        }
        for (DemandAttachRequest item : source) {
            if (item == null || OaTexts.blankToNull(OaTexts.trim(item.path())) == null) {
                issues.add(issue(DemandAiTexts.FIELD_ATTACHMENTS,
                        DemandAiTexts.CODE_INVALID_INPUT, DemandAiTexts.MSG_ATTACH_PATH_REQUIRED));
                return;
            }
        }
    }

    private Handler handler(String rawExplicit, List<DemandAiIssueView> issues) {
        String explicit = OaTexts.blankToNull(OaTexts.trim(rawExplicit));
        if (explicit != null) {
            DemandUserRefMapper.PersonRow row = person(explicit);
            if (row == null) {
                issues.add(issue(DemandAiTexts.FIELD_HANDLER, DemandAiTexts.CODE_HANDLER_BAD,
                        DemandAiTexts.MSG_HANDLER_BAD));
                return null;
            }
            return new Handler(row.userId(), row.displayName());
        }
        String defaultId = OaTexts.blankToNull(OaTexts.trim(
                configRef.valueByKey(DemandConstants.DEMAND_DEFAULT_HANDLER_KEY)));
        if (defaultId == null) {
            issues.add(issue(DemandAiTexts.FIELD_HANDLER, DemandAiTexts.CODE_HANDLER_REQUIRED,
                    DemandAiTexts.MSG_HANDLER_REQUIRED));
            return null;
        }
        DemandUserRefMapper.PersonRow row = person(defaultId);
        if (row == null) {
            issues.add(issue(DemandAiTexts.FIELD_HANDLER, DemandAiTexts.CODE_HANDLER_BAD,
                    DemandAiTexts.MSG_DEFAULT_HANDLER_BAD));
            return null;
        }
        return new Handler(row.userId(), row.displayName());
    }

    private DemandUserRefMapper.PersonRow person(String raw) {
        Long id = OaTexts.longOr(raw, null);
        DemandUserRefMapper.PersonRow row = id == null ? null : userRef.person(id);
        return row != null && row.enabled() ? row : null;
    }

    private static DemandAiIssueView issue(String field, String code, String message) {
        return new DemandAiIssueView(field, code, message);
    }

    /** 已解析的受理人 (id + 显示名快照原料) */
    private record Handler(long userId, String displayName) {
    }
}
