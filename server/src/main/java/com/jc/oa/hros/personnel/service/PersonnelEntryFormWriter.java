package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.personnel.PersonnelFlowTexts;
import com.jc.oa.hros.personnel.dto.EntrySubmitRequest;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.factory.PersonnelFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_CITY_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ACCOUNT_TYPE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BANK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BANK_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BIRTHDAY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.BLOCK_WORK;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CREDENTIALS_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.CREDENTIALS_TYPE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EDUCATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EMAIL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.EMP_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.ENROLLMENT_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.FIRST_WORK_DATE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.GRADUATION_DT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.HAS_CHILDREN;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.HOUSING_FUND_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_FIRST_HOUSING_FUND;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_FIRST_SOCIAL_SECURITY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.IS_MARRIED;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.MOBILE;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.NATION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.NATIVE_CITY_NAME;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.POLITICS_STATUS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.PROFESSION;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.QQ;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.RESIDENTIAL_ADDRESS;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SCHOOL;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SEX;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.SOCIAL_SECURITY_PC_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WAGE_CARD_NO;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WECHAT;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_DUTY;
import static com.jc.oa.hros.personnel.PersonnelEntryFormKeys.WORK_NAME;

/**
 * 入职登记表回写: 主档既有列 (空值不覆盖 HR 已填内容, 不改 work_status) + 多行子表
 * (教育/工作经历/紧急联系人/家庭成员; 空子表才写, 不覆盖 HR 已录档案);
 * 提交动作落一条人事动态。签名等纯登记表内容只留 token payload, 不进主档。
 */
@Component
@Transactional
@RequiredArgsConstructor
public class PersonnelEntryFormWriter {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelFlowRecordWriter recordWriter;
    private final PersonnelFactory factory;
    private final PersonnelEntryFormChildWriter childWriter;

    /** 回写主档 + 子表 + 人事动态留痕 (调用方事务内) */
    public void writeBack(PersonnelEmployeeEntity employee, EntrySubmitRequest req) {
        Map<String, String> fields = req.fields();
        String empName = fields.get(EMP_NAME);
        factory.checkedName(empName == null ? employee.getEmpName() : empName);
        PersonnelEmployeeEntity patch = new PersonnelEmployeeEntity();
        patch.setId(employee.getId());
        applyPersonal(patch, fields);
        applyContact(patch, fields);
        applyBankAndSocial(patch, fields);
        applyOverview(patch, req.blockRows());
        employeeMapper.updateById(patch);
        childWriter.writeBack(employee.getId(), req.blockRows());
        recordWriter.history(employee.getId(),
                String.format(PersonnelFlowTexts.HISTORY_ENTRY_FORM,
                        OaTexts.firstNonBlank(empName, employee.getEmpName())), null);
    }

    private static void applyPersonal(PersonnelEmployeeEntity e, Map<String, String> f) {
        setText(f.get(EMP_NAME), e::setEmpName);
        setInt(f.get(SEX), e::setSex);
        setDate(f.get(BIRTHDAY), e::setBirthday);
        setInt(f.get(CREDENTIALS_TYPE), e::setCredentialsType);
        setText(f.get(CREDENTIALS_NO), e::setCredentialsNo);
        setText(f.get(NATION), e::setNation);
        setInt(f.get(POLITICS_STATUS), e::setPoliticsStatus);
        setInt(f.get(IS_MARRIED), e::setIsMarried);
        setBool(f.get(HAS_CHILDREN), e::setHasChildren);
        setDate(f.get(FIRST_WORK_DATE), e::setFirstWorkDate);
        setText(f.get(NATIVE_CITY_NAME), e::setNativeCityName);
        setInt(f.get(ACCOUNT_TYPE), e::setAccountType);
        setText(f.get(ACCOUNT_CITY_NAME), e::setAccountCityName);
        setText(f.get(ACCOUNT_ADDRESS), e::setAccountAddress);
    }

    private static void applyContact(PersonnelEmployeeEntity e, Map<String, String> f) {
        setText(f.get(MOBILE), e::setMobile);
        setText(f.get(EMAIL), e::setEmail);
        setText(f.get(QQ), e::setQq);
        setText(f.get(WECHAT), e::setWechat);
        setText(f.get(RESIDENTIAL_ADDRESS), e::setResidentialAddress);
    }

    private static void applyBankAndSocial(PersonnelEmployeeEntity e, Map<String, String> f) {
        setText(f.get(BANK_NAME), e::setBankName);
        setText(f.get(BANK), e::setBank);
        setText(f.get(WAGE_CARD_NO), e::setWageCardNo);
        setBool(f.get(IS_FIRST_SOCIAL_SECURITY), e::setIsFirstSocialsecurity);
        setText(f.get(SOCIAL_SECURITY_PC_NO), e::setSocialSecurityNo);
        setBool(f.get(IS_FIRST_HOUSING_FUND), e::setIsFirstHousingfund);
        setText(f.get(HOUSING_FUND_NO), e::setHousingFundNo);
    }

    /** 教育/工作段取第一行回填 ov_ 概览列 (原站详情「其他信息」块同源) */
    private static void applyOverview(PersonnelEmployeeEntity e,
            Map<String, List<Map<String, String>>> rows) {
        Map<String, String> education = firstRow(rows, BLOCK_EDUCATION);
        setInt(education.get(EDUCATION), e::setOvEducation);
        setText(education.get(SCHOOL), e::setOvSchool);
        setText(education.get(PROFESSION), e::setOvProfession);
        setDate(education.get(ENROLLMENT_DT), e::setOvEnrollmentDt);
        setDate(education.get(GRADUATION_DT), e::setOvGraduationDt);
        Map<String, String> work = firstRow(rows, BLOCK_WORK);
        setText(work.get(WORK_NAME), e::setOvWorkName);
        setText(work.get(WORK_DUTY), e::setOvWorkDuty);
    }

    private static Map<String, String> firstRow(Map<String, List<Map<String, String>>> rows,
            String sort) {
        List<Map<String, String>> list = rows.getOrDefault(sort, List.of());
        return list.isEmpty() ? Map.of() : list.get(0);
    }

    private static void setText(String value, Consumer<String> setter) {
        if (OaTexts.hasText(value)) {
            setter.accept(value);
        }
    }

    private static void setInt(String value, Consumer<Integer> setter) {
        if (OaTexts.hasText(value)) {
            setter.accept(Integer.valueOf(value));
        }
    }

    private static void setDate(String value, Consumer<LocalDate> setter) {
        LocalDate date = OaTime.parseDate(value);
        if (date != null) {
            setter.accept(date);
        }
    }

    private static void setBool(String value, Consumer<Boolean> setter) {
        if (OaTexts.hasText(value)) {
            setter.accept(Boolean.valueOf(value));
        }
    }
}
