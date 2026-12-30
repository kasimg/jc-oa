package com.jc.oa.hros.personnel.service;

import com.jc.oa.hros.personnel.dto.EmployeeSaveRequest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事导入单行写入口 (独立 bean 才能让每行拿到独立事务):
 * 导入主流程逐行调用, 一行校验/写库失败只回滚该行, 其余行照常提交 (部分成功语义)。
 */
@Service
@RequiredArgsConstructor
public class PersonnelExcelImportRowWriter {

    private final PersonnelEmployeeWriteService employeeWriteService;
    private final PersonnelEmployeeUpdateWriteService employeeUpdateWriteService;

    @Transactional
    public void save(EmployeeSaveRequest req) {
        employeeWriteService.save(req);
    }

    /** 更新模式: 只改 map 里出现的键 (空白单元格不进 map) */
    @Transactional
    public void update(Map<String, Object> body) {
        employeeUpdateWriteService.update(body);
    }
}
