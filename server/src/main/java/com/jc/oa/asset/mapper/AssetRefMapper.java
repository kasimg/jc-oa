package com.jc.oa.asset.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * asset 域跨表只读反查 (prj_project / hros_department, 禁写)。资产行 project 存项目 code
 * (AssetItemEntity.project 注释同口径, 前端 PROJECTS[].id = prj_project.code 同值), 台账 CSV/详情的
 * 「使用项目」列显示名由服务端解析进行 (B8a, Q-C 跨域显示铁律: 前端禁拉项目主档拼显示); 导入
 * 「使用项目」列按项目名归一 code 也吃同一投影 (2026-11-07 数据域清欠期②, 原 AssetImportParser
 * 直注 PrjProjectMapper 全表实体)。org 引 hros_department.id 文本 (V325 字典 assetOrg 退役),
 * 归一/显示名/校验句可选段吃 departments 投影。
 */
@Mapper
public interface AssetRefMapper {

    /** prj_project code→name 投影行 */
    record PrjNameRef(String pcode, String pname) {
    }

    /** prj_project code↔name 全量投影 (资产行 project 反查 / 导入项目名归一 code; 软删行不进, 悬空 code →
     *  行字段空串, B7a FinRefMapper.prjNames 同律) */
    @Select("select code as pcode, name as pname from prj_project where deleted = false")
    List<PrjNameRef> prjNames();

    /** 部门引用行 (org 引用键 = hros_department.id 文本; name 精确同名认 + 显示名解析) */
    record DeptRef(long id, String name) {
    }

    /** 全量未删部门投影 (org 归一 id/中文名双认 + 台账/预览显示名 + 校验句可选段;
     *  sort,id 稳定序 = 组织树展示序, OrgScopeRefMapper.allDepartments 同族) */
    @Select("select id, name from hros_department where deleted = false order by sort, id")
    List<DeptRef> departments();
}
