package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/** 花名册列头选择 (V136 hros_emp_list_header; action 主键, selected_keys 逗号分隔)。 */
@Getter
@Setter
@TableName("hros_emp_list_header")
public class PersonnelEmpListHeaderEntity {

    /** 列表动作 (employee/intention/formal/on_leave/emp_transfer/emp_career) */
    @TableId(value = "action", type = IdType.INPUT)
    private String action;

    /** 选中字段键 (逗号分隔, 顺序即列顺序) */
    private String selectedKeys;

    /** 最后更新时间 */
    private LocalDateTime updatedAt;
}
