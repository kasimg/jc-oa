package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.PersonnelAttachmentSaveRequest;
import com.jc.oa.hros.personnel.dto.PersonnelAttachmentView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpAttachmentEntity;
import com.jc.oa.hros.personnel.enums.AttachmentOwnerEnum;
import com.jc.oa.hros.personnel.factory.PersonnelDetailFactory;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpAttachmentMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelDetailMapping;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 员工附件写服务: 文件本体已由 POST /api/file/upload (biz=personnel) 落盘, 这里只登记
 * 元数据并校验员工归属; 删除为逻辑删, 物理文件由 FileStore 生命周期另管。
 */
@Service
@RequiredArgsConstructor
public class PersonnelAttachmentWriteService {

    private final PersonnelEmployeeQueryService employeeQueryService;
    private final PersonnelDetailFactory factory;
    private final PersonnelEmpAttachmentMapper attachmentMapper;

    @Transactional
    public PersonnelAttachmentView add(PersonnelAttachmentSaveRequest req) {
        Long employeeId = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(
                employeeQueryService.findOrNull(OrgIdUtils.parseOrNull(req.employeeId()))).getId();
        PersonnelEmpAttachmentEntity row = factory.attachment(req, employeeId, nextSort(employeeId));
        attachmentMapper.insert(row);
        return PersonnelDetailMapping.attachmentView(attachmentMapper.selectById(row.getId()));
    }

    @Transactional
    public void delete(String rawId) {
        Long id = OrgIdUtils.parseOrNull(rawId);
        PersonnelEmpAttachmentEntity row = id == null ? null : attachmentMapper.selectById(id);
        attachmentMapper.deleteById(PersonnelErrorCode.CHILD_ROW_NOT_FOUND.require(row).getId());
    }

    private long employeeAttachmentCount(Long employeeId) {
        return attachmentMapper.selectCount(Wrappers.<PersonnelEmpAttachmentEntity>lambdaQuery()
                .eq(PersonnelEmpAttachmentEntity::getOwnerType, AttachmentOwnerEnum.EMPLOYEE.code())
                .eq(PersonnelEmpAttachmentEntity::getOwnerId, employeeId));
    }

    private int nextSort(Long employeeId) {
        return (int) employeeAttachmentCount(employeeId);
    }
}
