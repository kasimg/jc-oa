package com.jc.oa.hros.org.service;

import com.jc.oa.hros.org.dto.DepartmentSaveRequest;
import com.jc.oa.hros.org.dto.PositionSaveRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 导入单行写入口 (独立 bean 才能让每行拿到独立事务):
 * 导入主流程逐行调用, 一行校验/写库失败只回滚该行, 其余行照常提交 (原站部分成功语义)。
 */
@Service
@RequiredArgsConstructor
public class OrgExcelImportRowWriter {

    private final OrgDepartmentWriteService departmentWriteService;
    private final OrgPositionWriteService positionWriteService;

    @Transactional
    public void writeDepartment(DepartmentSaveRequest req) {
        departmentWriteService.save(req);
    }

    @Transactional
    public void writePosition(PositionSaveRequest req) {
        positionWriteService.save(req);
    }
}
