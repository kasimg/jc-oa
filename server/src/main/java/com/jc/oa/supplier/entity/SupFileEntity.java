package com.jc.oa.supplier.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 供应商材料文件 (V31 sup_file + V34 path 列; 契约 §5)。
 * kind 六分组 → 前端 bases/licenseFiles/legalIdFiles/creditFiles/taxFiles/otherFiles。
 */
@Getter
@Setter
@TableName("sup_file")
public class SupFileEntity extends BaseEntity {

    private Long supplierId;

    /** 分组键: base/license/legalIdFront/legalIdBack/credit/tax/other (V61: legalId 拆正/反) */
    private String kind;

    /** 文件名 */
    private String name;

    /** 字节数 (前端 size 为 KB, 读侧 /1024 对齐 mock) */
    private Long size;

    private String mime;

    /** 落盘相对路径 (V34; NULL/空 = 历史行只有元数据、盘上无实体件) */
    private String path;

    /** 随件有效期 (如信用报告到期日) */
    private LocalDate expiry;

    /** 上传人显示名 */
    private String uploadedBy;
}
