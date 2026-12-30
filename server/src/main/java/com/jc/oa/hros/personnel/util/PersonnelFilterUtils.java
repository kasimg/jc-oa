package com.jc.oa.hros.personnel.util;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.PersonnelRosterFilterRequest;
import com.jc.oa.hros.personnel.dto.PersonnelRosterQueryParams;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * 人事读侧筛选参数解析 (归所按红线 C16b: import 含业务模块即本模块 util/)。
 * 口径同 org 域: 筛选值非法 (非数字/超范围) 同「未筛选」折 null, 不报错。
 */
public final class PersonnelFilterUtils {

    private PersonnelFilterUtils() {
    }

    /** work_status 筛选值解析 (未传/空/非数字 → null = 不筛选) */
    public static Integer parseStatusOrNull(String raw) {
        String trimmed = OaTexts.trim(OaTexts.text(raw));
        if (!OaTexts.hasText(trimmed)) {
            return null;
        }
        return OaTexts.intOr(trimmed, null);
    }

    /** work_status 多值筛选解析 (逗号分隔, 非法段忽略; 全空/全非法 → null = 不筛选) */
    public static List<Integer> parseStatusesOrNull(String raw) {
        String trimmed = OaTexts.trim(OaTexts.text(raw));
        if (!OaTexts.hasText(trimmed)) {
            return null;
        }
        List<Integer> out = new ArrayList<>();
        for (String part : trimmed.split(PersonnelConstants.STATUS_LIST_SEPARATOR)) {
            Integer value = parseStatusOrNull(part);
            if (value != null) {
                out.add(value);
            }
        }
        return out.isEmpty() ? null : out;
    }

    /** 日期筛选解析 (yyyy-MM-dd; 非法/空 → null = 不筛选, 同域筛选「非法即忽略」口径) */
    public static LocalDate parseDateOrNull(String raw) {
        String trimmed = OaTexts.trim(OaTexts.text(raw));
        return OaTexts.hasText(trimmed) ? OaTime.parseDate(trimmed) : null;
    }

    /** 将读端点共享查询参数转换为花名册筛选请求。 */
    public static PersonnelRosterFilterRequest toFilter(PersonnelRosterQueryParams q) {
        return new PersonnelRosterFilterRequest(q.type(), q.keyword(),
                OrgIdUtils.parseOrNull(q.departmentId()), OrgIdUtils.parseOrNull(q.positionId()),
                parseStatusesOrNull(q.workType()),
                parseStatusesOrNull(q.workStatus()),
                parseStatusOrNull(q.sex()),
                parseStatusOrNull(q.education()),
                OrgIdUtils.parseOrNull(q.jobLevelId()),
                parseDateOrNull(q.hireDateFrom()),
                parseDateOrNull(q.hireDateTo()),
                parseDateOrNull(q.contractFrom()),
                parseDateOrNull(q.contractTo()),
                q.colFilters(), q.sortKey(), q.sortDir());
    }
}
