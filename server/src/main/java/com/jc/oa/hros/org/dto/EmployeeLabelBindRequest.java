package com.jc.oa.hros.org.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 员工标签挂人请求 (V158): 一个标签一份全量名单, 整批覆盖写 (空名单 = 清空)。 */
public record EmployeeLabelBindRequest(
        @NotBlank(message = "标签 id 为必填") @Size(max = 20, message = "标签 id 过长") String labelId,
        @Size(max = 200, message = "名单至多 200 人") List<String> employeeIds) {
}
