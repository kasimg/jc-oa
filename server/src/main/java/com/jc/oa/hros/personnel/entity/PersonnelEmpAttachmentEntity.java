package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工材料附件元数据 (V142 hros_emp_attachment): 文件实体在 FileStore biz=personnel,
 * 本表只存相对路径与展示元数据; owner_type 1 员工 / 2 合同 / 3 入职登记表。
 */
@Getter
@Setter
@TableName("hros_emp_attachment")
public class PersonnelEmpAttachmentEntity extends BaseEntity {

    private Integer ownerType;

    private Long ownerId;

    private Integer bizType;

    private String fileName;

    private String storedPath;

    private String contentType;

    private Long fileSize;

    private Integer sortNo;
}
