package com.jc.oa.kbfile.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 公司资料树目录 (V322 kb_dir, 任务计划 2026-12-16 S1): 独立新资料区, 与 kb_file 扁平表零耦合。
 * 注意: kb_dir 无 deleted 列 (exp_node 形状, 用户拍板「空子树连带物理删」) → 不继承 BaseEntity,
 * 免逻辑删条件错拼; audit 四列照映射 (ExpNodeEntity 先例), 否则改完名 updated_at 永远停在灌入时刻。
 * 实体基类欠账登记 config/entity-base-baseline.txt (红线 18b 第三值, 残缺形状带理由)。
 */
@Getter
@Setter
@TableName("kb_dir")
public class KbDirEntity {

    /** 主键 (identity) */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 父目录 id (NULL = 根) */
    private Long parentId;

    /** 目录名 (同层唯一 uk_kb_dir_sibling) */
    private String name;

    /** 根目录密码 BCrypt 哈希 (V324, NULL = 未设; 仅根目录行可非空, 子目录继承所属根) */
    private String passwordHash;

    @TableField(fill = FieldFill.INSERT)
    private Long createdBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private Long updatedBy;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}