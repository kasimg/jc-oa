package com.jc.oa.hros.personnel.util;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.dto.PersonnelRosterSearchRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.enums.WorkTypeEnum;
import java.time.LocalDate;
import java.util.List;

/**
 * 花名册查询条件装配 (tab 码 + 高级搜索条件, 条件之间 AND)。
 * 原站 query_format 恒 HTTP500 不可用 (人事台账第 8 节), 搜索契约为沙箱自定义:
 * {field, op, value}; op 仅 contains/eq/gte/lte; 系统字段限 PersonFieldConstants 三档键集,
 * 自定义字段 (field_NNNNNN) 只支持文本 contains/eq。
 */
public final class PersonnelQueryUtils {

    private PersonnelQueryUtils() {
    }

    /** tab 码 + 搜索条件 → 花名册查询 (id 倒序, 与普通分页同序) */
    public static LambdaQueryWrapper<PersonnelEmployeeEntity> rosterQuery(Integer type,
            List<PersonnelRosterSearchRequest.Condition> conditions) {
        LambdaQueryWrapper<PersonnelEmployeeEntity> query = Wrappers.lambdaQuery();
        applyType(query, type);
        if (conditions != null) {
            for (PersonnelRosterSearchRequest.Condition condition : conditions) {
                applyCondition(query, condition);
            }
        }
        return query.orderByDesc(PersonnelEmployeeEntity::getId);
    }

    /** tab 码筛选 (与 /roster 分页同口径) */
    public static void applyType(LambdaQueryWrapper<PersonnelEmployeeEntity> query, Integer type) {
        if (type == null) {
            query.apply(PersonnelFieldConstants.ROSTER_ALL_SQL);
            return;
        }
        switch (type) {
            case PersonnelFieldConstants.TYPE_WAIT_ENTRY ->
                    query.eq(PersonnelEmployeeEntity::getWorkStatus, WorkStatusEnum.NOT_FILLED.code());
            case PersonnelFieldConstants.TYPE_PROBATION ->
                    query.eq(PersonnelEmployeeEntity::getWorkStatus, WorkStatusEnum.PROBATION.code());
            case PersonnelFieldConstants.TYPE_ON_DUTY ->
                    query.in(PersonnelEmployeeEntity::getWorkStatus,
                            WorkStatusEnum.PROBATION.code(), WorkStatusEnum.FORMAL.code());
            case PersonnelFieldConstants.TYPE_PRE_LEAVE ->
                    query.eq(PersonnelEmployeeEntity::getWorkStatus, WorkStatusEnum.PRE_LEAVE.code());
            case PersonnelFieldConstants.TYPE_LEFT ->
                    query.eq(PersonnelEmployeeEntity::getWorkStatus, WorkStatusEnum.LEFT.code());
            case PersonnelFieldConstants.TYPE_FORMAL ->
                    query.eq(PersonnelEmployeeEntity::getWorkStatus, WorkStatusEnum.FORMAL.code());
            case PersonnelFieldConstants.TYPE_SOON_FORMAL ->
                    query.apply(PersonnelFieldConstants.ROSTER_SOON_FORMAL_SQL);
            case PersonnelFieldConstants.TYPE_ABNORMAL ->
                    query.eq(PersonnelEmployeeEntity::getIsIncorrect, true);
            case PersonnelFieldConstants.TYPE_FULL_TIME ->
                    query.eq(PersonnelEmployeeEntity::getWorkType, WorkTypeEnum.FULL_TIME.code());
            default -> query.apply(PersonnelFieldConstants.ROSTER_ALL_SQL);
        }
    }

    private static void applyCondition(LambdaQueryWrapper<PersonnelEmployeeEntity> query,
            PersonnelRosterSearchRequest.Condition condition) {
        String key = OaTexts.trim(condition.field());
        String op = OaTexts.trim(condition.op());
        if (!PersonnelFieldConstants.SEARCH_OPS.contains(op)) {
            throw PersonnelErrorCode.SEARCH_OPERATOR_INVALID.of(op);
        }
        if (key.matches(PersonnelFieldConstants.CUSTOM_KEY_REGEX)) {
            applyCustom(query, key, op, condition.value());
        } else if (PersonnelFieldConstants.SEARCH_TEXT_KEYS.contains(key)) {
            applyText(query, key, op, OaTexts.text(condition.value()));
        } else if (PersonnelFieldConstants.SEARCH_NUMBER_KEYS.contains(key)) {
            applyNumber(query, key, op, condition.value());
        } else if (PersonnelFieldConstants.SEARCH_DATE_KEYS.contains(key)) {
            applyDate(query, key, op, condition.value());
        } else {
            throw PersonnelErrorCode.SEARCH_FIELD_INVALID.of(key);
        }
    }

    private static void applyText(LambdaQueryWrapper<PersonnelEmployeeEntity> query, String key,
            String op, String text) {
        switch (key) {
            case PersonnelFieldConstants.KEY_EMP_NAME ->
                    textOp(query, PersonnelEmployeeEntity::getEmpName, op, text);
            case PersonnelFieldConstants.KEY_EMP_NO ->
                    textOp(query, PersonnelEmployeeEntity::getEmpNo, op, text);
            case PersonnelFieldConstants.KEY_MOBILE ->
                    textOp(query, PersonnelEmployeeEntity::getMobile, op, text);
            case PersonnelFieldConstants.KEY_EMAIL ->
                    textOp(query, PersonnelEmployeeEntity::getEmail, op, text);
            case PersonnelFieldConstants.KEY_NICKNAME ->
                    textOp(query, PersonnelEmployeeEntity::getNickname, op, text);
            case PersonnelFieldConstants.KEY_CREDENTIALS_NO ->
                    textOp(query, PersonnelEmployeeEntity::getCredentialsNo, op, text);
            case PersonnelFieldConstants.KEY_WORK_TEL ->
                    textOp(query, PersonnelEmployeeEntity::getWorkTel, op, text);
            case PersonnelFieldConstants.KEY_ATTENDANCE_NO ->
                    textOp(query, PersonnelEmployeeEntity::getAttendanceNo, op, text);
            case PersonnelFieldConstants.KEY_REMARK ->
                    textOp(query, PersonnelEmployeeEntity::getRemark, op, text);
            default -> throw PersonnelErrorCode.SEARCH_FIELD_INVALID.of(key);
        }
    }

    private static void applyNumber(LambdaQueryWrapper<PersonnelEmployeeEntity> query, String key,
            String op, String value) {
        switch (key) {
            case PersonnelFieldConstants.KEY_SEX ->
                    intField(query, PersonnelEmployeeEntity::getSex, key, op, value);
            case PersonnelFieldConstants.KEY_WORK_STATUS ->
                    intField(query, PersonnelEmployeeEntity::getWorkStatus, key, op, value);
            case PersonnelFieldConstants.KEY_WORK_TYPE ->
                    intField(query, PersonnelEmployeeEntity::getWorkType, key, op, value);
            case PersonnelFieldConstants.KEY_CREDENTIALS_TYPE ->
                    intField(query, PersonnelEmployeeEntity::getCredentialsType, key, op, value);
            case PersonnelFieldConstants.KEY_PROBATION_MONTHS ->
                    intField(query, PersonnelEmployeeEntity::getProbationMonths, key, op, value);
            case PersonnelFieldConstants.KEY_DEPARTMENT_ID ->
                    idField(query, PersonnelEmployeeEntity::getDepartmentId, key, op, value);
            case PersonnelFieldConstants.KEY_POSITION_ID ->
                    idField(query, PersonnelEmployeeEntity::getPositionId, key, op, value);
            case PersonnelFieldConstants.KEY_JOB_POSITION_ID ->
                    idField(query, PersonnelEmployeeEntity::getJobPositionId, key, op, value);
            case PersonnelFieldConstants.KEY_JOB_LEVEL_ID ->
                    idField(query, PersonnelEmployeeEntity::getJobLevelId, key, op, value);
            case PersonnelFieldConstants.KEY_WORK_PLACE_ID ->
                    idField(query, PersonnelEmployeeEntity::getWorkPlaceId, key, op, value);
            default -> throw PersonnelErrorCode.SEARCH_FIELD_INVALID.of(key);
        }
    }

    private static void applyDate(LambdaQueryWrapper<PersonnelEmployeeEntity> query, String key,
            String op, String value) {
        switch (key) {
            case PersonnelFieldConstants.KEY_HIRE_DATE ->
                    dateOp(query, PersonnelEmployeeEntity::getHireDate, op, value);
            case PersonnelFieldConstants.KEY_FORMAL_DT ->
                    dateOp(query, PersonnelEmployeeEntity::getFormalDt, op, value);
            case PersonnelFieldConstants.KEY_BIRTHDAY ->
                    dateOp(query, PersonnelEmployeeEntity::getBirthday, op, value);
            case PersonnelFieldConstants.KEY_FIRST_WORK_DATE ->
                    dateOp(query, PersonnelEmployeeEntity::getFirstWorkDate, op, value);
            default -> throw PersonnelErrorCode.SEARCH_FIELD_INVALID.of(key);
        }
    }

    /** 自定义字段值: contains → 值表 like; eq → 值表等值 (gte/lte 不支持) */
    private static void applyCustom(LambdaQueryWrapper<PersonnelEmployeeEntity> query, String key,
            String op, String value) {
        String text = OaTexts.text(value);
        if (PersonnelFieldConstants.OP_CONTAINS.equals(op)) {
            query.apply(PersonnelFieldConstants.SEARCH_CUSTOM_LIKE_SQL, key,
                    String.format(PersonnelFieldConstants.SEARCH_LIKE_FORMAT, text));
        } else if (PersonnelFieldConstants.OP_EQ.equals(op)) {
            query.apply(PersonnelFieldConstants.SEARCH_CUSTOM_EQ_SQL, key, text);
        } else {
            throw PersonnelErrorCode.SEARCH_OPERATOR_INVALID.of(op);
        }
    }

    private static void textOp(LambdaQueryWrapper<PersonnelEmployeeEntity> query,
            SFunction<PersonnelEmployeeEntity, ?> column, String op, String text) {
        if (PersonnelFieldConstants.OP_CONTAINS.equals(op)) {
            query.like(column, text);
        } else if (PersonnelFieldConstants.OP_EQ.equals(op)) {
            query.eq(column, text);
        } else {
            throw PersonnelErrorCode.SEARCH_OPERATOR_INVALID.of(op);
        }
    }

    private static void intField(LambdaQueryWrapper<PersonnelEmployeeEntity> query,
            SFunction<PersonnelEmployeeEntity, ?> column, String key, String op, String value) {
        numberOp(query, column, op, PersonnelUpdateUtils.integer(value, key), key);
    }

    private static void idField(LambdaQueryWrapper<PersonnelEmployeeEntity> query,
            SFunction<PersonnelEmployeeEntity, ?> column, String key, String op, String value) {
        numberOp(query, column, op, PersonnelUpdateUtils.id(value, key), key);
    }

    private static void numberOp(LambdaQueryWrapper<PersonnelEmployeeEntity> query,
            SFunction<PersonnelEmployeeEntity, ?> column, String op, Object value, String key) {
        if (value == null) {
            throw PersonnelErrorCode.FIELD_VALUE_INVALID.of(PersonnelUpdateUtils.fieldName(key));
        }
        if (PersonnelFieldConstants.OP_EQ.equals(op)) {
            query.eq(column, value);
        } else if (PersonnelFieldConstants.OP_GTE.equals(op)) {
            query.ge(column, value);
        } else if (PersonnelFieldConstants.OP_LTE.equals(op)) {
            query.le(column, value);
        } else {
            throw PersonnelErrorCode.SEARCH_OPERATOR_INVALID.of(op);
        }
    }

    private static void dateOp(LambdaQueryWrapper<PersonnelEmployeeEntity> query,
            SFunction<PersonnelEmployeeEntity, ?> column, String op, String value) {
        LocalDate date = OaTime.parseDate(OaTexts.text(value));
        if (date == null) {
            throw PersonnelErrorCode.DATE_INVALID.of(OaTexts.text(value));
        }
        if (PersonnelFieldConstants.OP_EQ.equals(op)) {
            query.eq(column, date);
        } else if (PersonnelFieldConstants.OP_GTE.equals(op)) {
            query.ge(column, date);
        } else if (PersonnelFieldConstants.OP_LTE.equals(op)) {
            query.le(column, date);
        } else {
            throw PersonnelErrorCode.SEARCH_OPERATOR_INVALID.of(op);
        }
    }
}
