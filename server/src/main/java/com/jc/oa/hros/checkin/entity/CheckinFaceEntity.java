package com.jc.oa.hros.checkin.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工人脸底片 (V173 hros_checkin_face) —— 一名员工一张在用底片
 * (partial unique uk_hros_checkin_face_emp WHERE deleted = FALSE)。
 * 换底片 = 软删旧行 + 插新行, 历史底片不物理删 (留证)。
 */
@Getter
@Setter
@TableName("hros_checkin_face")
public class CheckinFaceEntity extends BaseEntity {

    private Long employeeId;

    /** 底片相对路径 (FileStore 形状, 本仓无文件主键表) */
    private String filePath;
}
