package com.jc.oa.hros.personnel.mapping;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.PersonnelProfileTexts;
import com.jc.oa.hros.personnel.dto.PersonnelProbationBlockView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.enums.LeaveTypeEnum;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.service.PersonnelProfileQueryService.ProfileRefs;
import java.time.LocalDate;
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 员工详情六块的按序装配 (纯函数): 键序由 {@link PersonnelProfileTexts} 的样本键数组钉死,
 * 值数组逐步对齐; 派生值 (年龄/司龄/生肖/星座/试用期三元组) 与原站同名 key 同形。
 */
public final class PersonnelProfileMapping {

    private PersonnelProfileMapping() {
    }

    /** base_info: 65 键 (主档 + 组织名 + 操作可用位) */
    public static Map<String, Object> base(PersonnelEmployeeEntity e, ProfileRefs r,
            PersonnelLeaveEntity leave) {
        int status = status(e);
        boolean inService = status == WorkStatusEnum.PROBATION.code()
                || status == WorkStatusEnum.FORMAL.code();
        boolean probation = status == WorkStatusEnum.PROBATION.code();
        boolean preLeave = status == WorkStatusEnum.PRE_LEAVE.code();
        boolean contractSigned = OaTexts.hasText(e.getContractCompanyName());
        Object[] values = {
            age(e.getBirthday()), null, null, e.getAttendanceNo(), null,
            false, preLeave, probation, inService, preLeave,
            inService, probation, status == WorkStatusEnum.NOT_FILLED.code(), inService,
            constellation(e),
            contractSigned ? r.companyId() : null, e.getContractCompanyName(), false, 0,
            date(e.getCredentialsEffectiveDate()), OaTexts.text(e.getCredentialsNo()),
            e.getCredentialsType(), e.getDepartmentId(), r.depName(),
            OaTexts.text(e.getEmpEngName()), OaTexts.text(e.getEmpName()),
            OaTexts.text(e.getEmpNo()), null, date(e.getFormalDt()), e.getHeadImgUrl(),
            date(e.getHealthPicEndDt()), date(e.getHireDate()), e.getHousingFundNo(),
            String.valueOf(e.getId()), false,
            Boolean.TRUE.equals(e.getIsBoundWechat()), Boolean.TRUE.equals(e.getIsSecrecy()),
            e.getJobLevelId(), r.jobLevelName(), r.jobPositionName(), e.getPositionId(),
            r.positionName(), null, null,
            leave == null ? null : date(leave.getLeaveDate()), false,
            e.getMajorReportLeaderId(), r.leaderName(), e.getMobile(), Map.of(),
            e.getNickname(), probation(e.getProbationMonths()), e.getRemark(),
            intOr(e.getSex()), e.getSocialSecurityNo(), List.of(), e.getWeworkUserId(),
            workAge(e.getHireDate()), e.getWorkEmail(), e.getWorkPlaceId(), r.workPlaceName(),
            e.getWorkStatus(), e.getWorkTel(), e.getWorkType(), zodiac(e.getBirthday()),
        };
        return zip(PersonnelProfileTexts.BASE_KEYS, values);
    }

    /** work_info: 63 键 (任职 + 离职单 + 退休位) */
    public static Map<String, Object> work(PersonnelEmployeeEntity e, ProfileRefs r,
            PersonnelLeaveEntity leave) {
        boolean contractSigned = OaTexts.hasText(e.getContractCompanyName());
        Object[] values = {
            null, null, e.getAttendanceNo(), null, e.getCapacity(),
            contractSigned ? r.companyId() : null, e.getContractCompanyName(),
            e.getDepartmentId(), r.depName(), e.getEmpFileRemark(), e.getEmpFn(),
            r.jobCategoryName(), OaTexts.text(e.getEmpNo()), null, date(e.getFormalDt()),
            e.getFullWorkPlace(), false, date(e.getHireDate()), String.valueOf(e.getId()), false,
            null, e.getJobLevelId(), r.jobLevelName(), r.jobPositionName(), e.getPositionId(),
            r.positionName(), null, null,
            leave == null ? null : date(leave.getApplyDate()),
            leave == null ? null : date(leave.getLeaveDate()),
            e.getLeaveDirection(),
            leave == null ? null : leave.getLeaveReason(),
            leave == null ? null : leave.getLeaveReasonDesc(),
            leaveText(leave, false), leave == null ? null : leave.getRemark(),
            leaveText(leave, true),
            e.getMajorReportLeaderId(), r.leaderName(), e.getMajorReportLeaderType(),
            PersonnelProfileTexts.EMPTY, e.getOpenid(), probation(e.getProbationMonths()),
            e.getRecruit(), null, null, null, PersonnelProfileTexts.EMPTY, List.of(),
            e.getWeworkUserId(), workAge(e.getHireDate()), null, e.getWorkCityName(),
            e.getWorkHour(), PersonnelProfileTexts.EMPTY, e.getWorkPlaceId(),
            r.workPlaceName(), null, null, date(e.getHireDate()), e.getWorkStatus(),
            null, null, e.getWorkType(),
        };
        return zip(PersonnelProfileTexts.WORK_KEYS, values);
    }

    /** personal_info: 56 键 (个人/学历快照/证件) */
    public static Map<String, Object> personal(PersonnelEmployeeEntity e) {
        Object[] values = {
            OaTexts.text(e.getAccountAddress()), null, e.getAccountCityName(), null, null,
            null, null, e.getAccountType(), age(e.getBirthday()), date(e.getBirthday()),
            Boolean.TRUE.equals(e.getBirthdayInLunar()), null, e.getBlood(),
            date(e.getBornDate()), null, e.getClothingSize(), e.getCountry(),
            date(e.getCredentialsEffectiveDate()), OaTexts.text(e.getCredentialsNo()),
            e.getCredentialsType(), e.getOvDegree(), null, null, null,
            intOr(e.getOvEducation()), OaTexts.text(e.getEmpEngName()),
            OaTexts.text(e.getEmpName()), date(e.getOvEnrollmentDt()), null,
            PersonnelProfileTexts.EMPTY, date(e.getFirstWorkDate()), date(e.getOvGraduationDt()),
            e.getHasChildren(), date(e.getHealthPicEndDt()), e.getHealthStatus(),
            String.valueOf(e.getId()), e.getIsMarried(), null, e.getOvLearningStyle(),
            e.getNameused(), OaTexts.text(e.getNation()), null,
            OaTexts.text(e.getNativeCityName()), null, PersonnelProfileTexts.EMPTY, null, null,
            e.getNickname(), PersonnelProfileTexts.EMPTY, e.getOpenid(), e.getPoliticsStatus(),
            e.getOvProfession(), e.getOvSchool(), serviceAge(e.getFirstWorkDate()),
            intOr(e.getSex()), e.getWeworkUserId(),
        };
        return zip(PersonnelProfileTexts.PERSONAL_KEYS, values);
    }

    /** contact_info: 21 键 (联系方式 + 紧急联系人占位) */
    public static Map<String, Object> contact(PersonnelEmployeeEntity e) {
        Object[] values = {
            null, null, null, null, null, e.getEmail(), date(e.getHireDate()), null,
            e.getExtension(), String.valueOf(e.getId()),
            Boolean.TRUE.equals(e.getIsBoundArchive()), Boolean.TRUE.equals(e.getIsBoundWechat()),
            e.getMobile(), PersonnelProfileTexts.EMPTY, e.getOpenid(), e.getQq(),
            e.getResidentialAddress(), e.getWechat(), e.getWeworkUserId(),
            e.getWorkEmail(), e.getWorkTel(),
        };
        return zip(PersonnelProfileTexts.CONTACT_KEYS, values);
    }

    /** other_info: 18 键 (工资卡 + 社保公积金) */
    public static Map<String, Object> other(PersonnelEmployeeEntity e) {
        Object[] values = {
            e.getBank(), null, e.getBankCityName(), e.getBankName(), null, null, null, null,
            null, e.getHousingFundNo(), String.valueOf(e.getId()), e.getIsFirstHousingfund(),
            e.getIsFirstSocialsecurity(), PersonnelProfileTexts.EMPTY, e.getOpenid(),
            e.getSocialSecurityNo(), e.getWageCardNo(), e.getWeworkUserId(),
        };
        return zip(PersonnelProfileTexts.OTHER_KEYS, values);
    }

    /** tax_info: 5 键 (个税申报基线; 定税字段二期接工资模块) */
    public static Map<String, Object> tax(PersonnelEmployeeEntity e) {
        Object[] values = {
            null, String.valueOf(e.getId()), PersonnelProfileTexts.EMPTY, e.getOpenid(),
            e.getWeworkUserId(),
        };
        return zip(PersonnelProfileTexts.TAX_KEYS, values);
    }

    private static Map<String, Object> zip(String[] keys, Object[] values) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int i = 0; i < keys.length; i++) {
            out.put(keys[i], i < values.length ? values[i] : null);
        }
        return out;
    }

    private static int status(PersonnelEmployeeEntity e) {
        return e.getWorkStatus() == null ? WorkStatusEnum.NOT_FILLED.code() : e.getWorkStatus();
    }

    private static int intOr(Integer value) {
        return value == null ? 0 : value;
    }

    private static String date(LocalDate value) {
        return value == null ? null : OaTime.DATE.format(value);
    }

    private static String leaveText(PersonnelLeaveEntity leave, boolean type) {
        if (leave == null) {
            return null;
        }
        if (type) {
            return LeaveTypeEnum.textOf(leave.getLeaveType());
        }
        return PersonnelMapping.leaveReasonText(leave);
    }

    private static PersonnelProbationBlockView probation(Integer months) {
        if (months == null || months <= 0) {
            return new PersonnelProbationBlockView(PersonnelProfileTexts.EMPTY, 2, months);
        }
        return new PersonnelProbationBlockView(
                String.format(PersonnelFieldTexts.PROBATION_MONTHS, months), 2, months);
    }

    private static int age(LocalDate birthday) {
        return birthday == null ? 0 : Period.between(birthday, OaTime.today()).getYears();
    }

    /** 司龄文案 (天/月/年三档; 原站样本 "N天") */
    private static String workAge(LocalDate start) {
        if (start == null) {
            return PersonnelProfileTexts.EMPTY;
        }
        long days = ChronoUnit.DAYS.between(start, OaTime.today());
        if (days < PersonnelFieldTexts.SERVICE_DAYS_LIMIT) {
            return String.format(PersonnelFieldTexts.SERVICE_DAYS, days);
        }
        if (days < PersonnelFieldTexts.SERVICE_MONTHS_LIMIT
                * PersonnelFieldTexts.SERVICE_DAYS_LIMIT) {
            return String.format(PersonnelFieldTexts.SERVICE_MONTHS,
                    days / PersonnelFieldTexts.SERVICE_DAYS_LIMIT);
        }
        return String.format(PersonnelFieldTexts.SERVICE_YEARS,
                days / (PersonnelFieldTexts.SERVICE_MONTHS_LIMIT
                        * PersonnelFieldTexts.SERVICE_DAYS_LIMIT));
    }

    private static String serviceAge(LocalDate firstWorkDate) {
        return firstWorkDate == null ? PersonnelProfileTexts.EMPTY : workAge(firstWorkDate);
    }

    private static String zodiac(LocalDate birthday) {
        if (birthday == null) {
            return PersonnelProfileTexts.UNKNOWN;
        }
        int index = Math.floorMod(birthday.getYear() - PersonnelProfileTexts.YEAR_OFFSET,
                PersonnelProfileTexts.ZODIAC_SIZE);
        return PersonnelProfileTexts.ZODIACS[index];
    }

    private static String constellation(PersonnelEmployeeEntity e) {
        if (OaTexts.hasText(e.getConstellation())) {
            return OaTexts.text(e.getConstellation());
        }
        LocalDate birthday = e.getBirthday();
        if (birthday == null) {
            return PersonnelProfileTexts.UNKNOWN;
        }
        int month = birthday.getMonthValue();
        int cutoff = PersonnelProfileTexts.CONSTELLATION_CUTOFF_DAYS[month - 1];
        int index = birthday.getDayOfMonth() >= cutoff ? month : month - 1;
        return PersonnelProfileTexts.CONSTELLATIONS[Math.floorMod(index,
                PersonnelProfileTexts.ZODIAC_SIZE)];
    }
}
