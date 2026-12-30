package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.PersonnelFieldTexts;
import com.jc.oa.hros.personnel.PersonnelHeaderTexts;
import com.jc.oa.hros.personnel.dto.PersonnelClosedGroupView;
import com.jc.oa.hros.personnel.dto.PersonnelFieldGroupView;
import com.jc.oa.hros.personnel.dto.PersonnelFieldSectionView;
import com.jc.oa.hros.personnel.dto.PersonnelFieldView;
import com.jc.oa.hros.personnel.dto.PersonnelFieldsEditView;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderFieldView;
import com.jc.oa.hros.personnel.dto.PersonnelListHeaderView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFieldEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpListHeaderEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFieldMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpListHeaderMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelFieldMapping;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.FieldDef;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.GroupDef;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.HeaderDef;
import com.jc.oa.hros.personnel.util.PersonnelFieldCatalog.SectionDef;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 字段字典读服务: info/new 五 section 全量字典、edit_info 三编辑组 + 已关闭组、
 * 花名册列头 (system/custom/selected)。自定义字段按所属组追加在系统字段之后。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelFieldQueryService {

    private final PersonnelEmpFieldMapper fieldMapper;
    private final PersonnelEmpListHeaderMapper headerMapper;
    private final RoleViewSource roles;

    /** info/new: 5 section / 22 组 / 178 系统字段 + 自定义字段; 工资社保节按角色保密 (刀10) */
    public List<PersonnelFieldSectionView> info() {
        Map<Integer, List<PersonnelFieldView>> customs = customViewsByGroup();
        boolean salaryVisible = salarySectionVisible();
        List<PersonnelFieldSectionView> out = new ArrayList<>();
        for (SectionDef section : PersonnelFieldCatalog.sections()) {
            if (PersonnelFieldTexts.SALARY_SECTION.equals(section.section()) && !salaryVisible) {
                continue;
            }
            List<PersonnelFieldGroupView> groups = new ArrayList<>();
            for (GroupDef group : PersonnelFieldCatalog.groupsOf(section.section())) {
                groups.add(groupView(group.groupId(), group.title(), customs));
            }
            out.add(new PersonnelFieldSectionView(section.section(), section.name(), groups));
        }
        return out;
    }

    /**
     * 工资社保节角色闸 (刀10 字段保密): 会话角色点集含薪酬档案写点才可见 —— 管理端
     * (全点) 可见, 门户自助/审批种子等受限角色隐藏该节 (info/new 字典即详情页渲染
     * 单源, 不下发 = 不渲染 = 不泄露; 列头族不含薪酬列, 无二次泄露面)。
     * 设置签随薪酬设置页退役 (V272), 原第二判定点 payroll.settings.edit 同删。
     */
    private boolean salarySectionVisible() {
        List<String> points = roles.current().points();
        return points != null && points.contains(PersonnelFieldTexts.SALARY_POINT_ARCHIVE);
    }

    /** edit_info: 在职/基本/联系三组 (含自定义) + 已关闭的「与本公司员工关系」组 */
    public PersonnelFieldsEditView edit() {
        Map<Integer, List<PersonnelFieldView>> customs = customViewsByGroup();
        List<PersonnelFieldGroupView> groups = List.of(
                editGroup(PersonnelFieldTexts.EDIT_GROUP_WORK,
                        PersonnelFieldTexts.EDIT_GROUP_WORK_TITLE, customs),
                editGroup(PersonnelFieldTexts.EDIT_GROUP_BASIC,
                        PersonnelFieldTexts.EDIT_GROUP_BASIC_TITLE, customs),
                editGroup(PersonnelFieldTexts.EDIT_GROUP_CONTACT,
                        PersonnelFieldTexts.EDIT_GROUP_CONTACT_TITLE, customs));
        List<PersonnelClosedGroupView> closed = List.of(new PersonnelClosedGroupView(
                PersonnelFieldTexts.CLOSED_GROUP_ID, PersonnelFieldTexts.CLOSED_GROUP_TITLE,
                PersonnelFieldTexts.CLOSED_GROUP_DESC, false));
        return new PersonnelFieldsEditView(groups, closed);
    }

    /** 列头: 62 系统字段 + 自定义字段 + 14/已保存选中列 (完整对象数组) */
    public PersonnelListHeaderView header(String action) {
        requireAction(action);
        List<PersonnelEmpFieldEntity> customs = customFields();
        Map<String, PersonnelListHeaderFieldView> customByKey = new LinkedHashMap<>();
        for (PersonnelEmpFieldEntity custom : customs) {
            customByKey.put(custom.getFieldKey(), PersonnelFieldMapping.customHeaderView(custom));
        }
        List<PersonnelListHeaderFieldView> selected = new ArrayList<>();
        for (String key : selectedKeys(action)) {
            HeaderDef def = PersonnelFieldCatalog.header(key);
            if (def != null) {
                selected.add(PersonnelFieldMapping.headerView(def));
            } else if (customByKey.containsKey(key)) {
                selected.add(customByKey.get(key));
            }
        }
        return new PersonnelListHeaderView(systemHeaderFields(),
                List.copyOf(customByKey.values()), selected);
    }

    /** 全部系统列头对象 (固定 6 列在前) */
    public List<PersonnelListHeaderFieldView> systemHeaderFields() {
        return PersonnelFieldCatalog.headerFields().stream()
                .map(PersonnelFieldMapping::headerView).toList();
    }

    /** 全部启用自定义字段 (按 field_order/id 升序) */
    public List<PersonnelEmpFieldEntity> customFields() {
        return fieldMapper.selectList(Wrappers.<PersonnelEmpFieldEntity>lambdaQuery()
                .eq(PersonnelEmpFieldEntity::getIsUsed, true)
                .orderByAsc(PersonnelEmpFieldEntity::getFieldOrder)
                .orderByAsc(PersonnelEmpFieldEntity::getId));
    }

    /** 选中的字段键 (无保存记录 = 原站 14 列默认) */
    public List<String> selectedKeys(String action) {
        PersonnelEmpListHeaderEntity saved = headerMapper.selectById(action);
        if (saved == null || !OaTexts.hasText(saved.getSelectedKeys())) {
            return Arrays.asList(PersonnelHeaderTexts.DEFAULT_SELECTED_KEYS);
        }
        return Arrays.asList(saved.getSelectedKeys().split(
                Pattern.quote(PersonnelHeaderTexts.SELECTED_SEP), -1));
    }

    /** 按 field_key 查自定义字段 (未删; 查无 = null) */
    public PersonnelEmpFieldEntity findCustomOrNull(String fieldKey) {
        if (!OaTexts.hasText(fieldKey)) {
            return null;
        }
        return fieldMapper.selectOne(Wrappers.<PersonnelEmpFieldEntity>lambdaQuery()
                .eq(PersonnelEmpFieldEntity::getFieldKey, fieldKey));
    }

    /** 列头 action 闸 (当前只支持 employee) */
    public void requireAction(String action) {
        if (!PersonnelFieldConstants.HEADER_ACTION_EMPLOYEE.equals(action)) {
            throw PersonnelErrorCode.HEADER_ACTION_INVALID.of(OaTexts.text(action));
        }
    }

    private PersonnelFieldGroupView editGroup(int groupId, String title,
            Map<Integer, List<PersonnelFieldView>> customs) {
        List<PersonnelFieldView> fields = new ArrayList<>();
        for (FieldDef def : PersonnelFieldCatalog.editFields(groupId)) {
            fields.add(PersonnelFieldMapping.fieldView(def));
        }
        fields.addAll(customs.getOrDefault(groupId, List.of()));
        return new PersonnelFieldGroupView(groupId, title, PersonnelFieldTexts.EMPTY_TEXT, true, fields);
    }

    private PersonnelFieldGroupView groupView(int groupId, String title,
            Map<Integer, List<PersonnelFieldView>> customs) {
        List<PersonnelFieldView> fields = new ArrayList<>();
        for (FieldDef def : PersonnelFieldCatalog.fieldsOfGroup(groupId)) {
            fields.add(PersonnelFieldMapping.fieldView(def));
        }
        fields.addAll(customs.getOrDefault(groupId, List.of()));
        return new PersonnelFieldGroupView(groupId, title, PersonnelFieldTexts.EMPTY_TEXT, true, fields);
    }

    private Map<Integer, List<PersonnelFieldView>> customViewsByGroup() {
        Map<Integer, List<PersonnelFieldView>> out = new LinkedHashMap<>();
        for (PersonnelEmpFieldEntity custom : customFields()) {
            out.computeIfAbsent(custom.getFieldGroup(), k -> new ArrayList<>())
                    .add(PersonnelFieldMapping.customView(custom));
        }
        return out;
    }
}
