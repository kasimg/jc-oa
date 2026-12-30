package com.jc.oa.demand.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.common.web.ErrorCode;
import com.jc.oa.demand.DemandConstants;
import com.jc.oa.demand.DemandErrorCode;
import com.jc.oa.demand.dto.DemandAttachRequest;
import com.jc.oa.demand.dto.DemandVerifyRequest;
import com.jc.oa.demand.enums.DemandPriorityEnum;
import com.jc.oa.demand.enums.DemandWorkloadEnum;
import com.jc.oa.demand.mapper.DemandDictRefMapper;
import com.jc.oa.demand.mapper.DemandUserRefMapper;
import com.jc.oa.demand.service.DemandValidator;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * 需求表单与值域规则 (自 DemandValidator 拆出: PMD CyclomaticComplexity 99 → 两类各 &lt; 80,
 * 语义零改动; 照 ApprovalCustomTypeMetaNormalizer 拆件先例)。仅纯规则 + 字典/人员只读投影,
 * 无状态; 状态机/当事人闸仍留 DemandValidator。
 */
public final class DemandFieldRules {

    private DemandFieldRules() {
    }

    /** 归一后的表单面 (创建/编辑/代录同形; 附件在 Factory 序列化为 JSONB) */
    public static DemandValidator.Form form(String title, String description, String category,
            Integer priority, String dueDate, List<DemandAttachRequest> attachments,
            DemandDictRefMapper dictRef) {
        return new DemandValidator.Form(required(title, DemandConstants.TITLE_MAX),
                required(description, DemandConstants.DESC_MAX), category(category, dictRef),
                priority(priority), dueDate(dueDate), attachments(attachments));
    }

    /** 标题/描述 (必填 + 限长; 失败 COMMON-0001) */
    private static String required(String raw, int max) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null || value.length() > max) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
        return value;
    }

    public static String handleNote(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            throw DemandErrorCode.HANDLE_NOTE_EMPTY.of();
        }
        return limited(value, DemandConstants.TEXT_MAX);
    }

    public static String reason(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            throw DemandErrorCode.REASON_EMPTY.of();
        }
        return limited(value, DemandConstants.TEXT_MAX);
    }

    public static String comment(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null || value.length() > DemandConstants.TEXT_MAX) {
            throw DemandErrorCode.COMMENT_BAD.of(DemandConstants.TEXT_MAX);
        }
        return value;
    }

    private static List<DemandAttachRequest> attachments(List<DemandAttachRequest> items) {
        List<DemandAttachRequest> source = items == null ? List.of() : items;
        if (source.size() > DemandConstants.ATTACH_MAX) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
        for (DemandAttachRequest item : source) {
            if (item != null && OaTexts.blankToNull(OaTexts.trim(item.path())) == null) {
                throw CommonErrorCode.VALIDATION_FAILED.of();
            }
        }
        return source;
    }

    public static String category(String raw, DemandDictRefMapper dictRef) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null || !dictRef.values(DemandConstants.DICT_CAT).contains(value)) {
            throw DemandErrorCode.CATEGORY_BAD.of();
        }
        return value;
    }

    public static DemandUserRefMapper.PersonRow handler(String raw, DemandUserRefMapper userRef) {
        return person(raw, DemandErrorCode.HANDLER_BAD, userRef);
    }

    public static DemandUserRefMapper.PersonRow submitter(String raw, DemandUserRefMapper userRef) {
        return person(raw, CommonErrorCode.VALIDATION_FAILED, userRef);
    }

    private static DemandUserRefMapper.PersonRow person(String raw, ErrorCode error,
            DemandUserRefMapper userRef) {
        Long id = OaTexts.longOr(OaTexts.blankToNull(OaTexts.trim(raw)), null);
        DemandUserRefMapper.PersonRow row = id == null ? null : userRef.person(id);
        if (row == null || !row.enabled()) {
            throw error.of();
        }
        return row;
    }

    public static int priority(Integer raw) {
        if (raw == null) {
            return DemandConstants.DEFAULT_PRIORITY;
        }
        DemandPriorityEnum value = DemandPriorityEnum.ofCode(raw);
        if (value == null) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
        return value.code();
    }

    public static LocalDate dueDate(String raw) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        if (value == null) {
            return null;
        }
        LocalDate date = OaTime.parseDate(value);
        if (date == null) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
        return date;
    }

    public static int workload(Integer raw) {
        DemandWorkloadEnum value = DemandWorkloadEnum.ofCode(raw);
        if (value == null) {
            throw DemandErrorCode.WORKLOAD_EMPTY.of();
        }
        return value.code();
    }

    public static DemandValidator.Rating ratings(DemandVerifyRequest req) {
        int speed = rating(req.ratingSpeed());
        int professional = rating(req.ratingProfessional());
        int communication = rating(req.ratingCommunication());
        int overall = rating(req.ratingOverall());
        BigDecimal avg = BigDecimal.valueOf(speed + professional + communication + overall)
                .divide(BigDecimal.valueOf(4), 1, RoundingMode.HALF_UP);
        return new DemandValidator.Rating(speed, professional, communication, overall, avg,
                optional(req.acceptNote(), DemandConstants.TEXT_MAX));
    }

    private static int rating(Integer raw) {
        if (raw == null) {
            throw DemandErrorCode.RATING_EMPTY.of();
        }
        if (raw < DemandConstants.RATING_MIN || raw > DemandConstants.RATING_MAX) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
        return raw;
    }

    private static String limited(String value, int max) {
        if (value.length() > max) {
            throw CommonErrorCode.VALIDATION_FAILED.of();
        }
        return value;
    }

    private static String optional(String raw, int max) {
        String value = OaTexts.blankToNull(OaTexts.trim(raw));
        return value == null ? null : limited(value, max);
    }
}