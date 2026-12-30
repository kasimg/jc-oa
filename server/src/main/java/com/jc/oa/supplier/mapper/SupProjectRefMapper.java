package com.jc.oa.supplier.mapper;

import com.jc.oa.supplier.SupplierConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目域跨域只读反查 (prj_pricing × prj_project, 禁写主档 —— 19b 轨: 关系查询一条 SQL
 * 放消费域 mapper, 破 supplier→project 直连 mapper 的域环, 消费方向单向 project→supplier)。
 */
@Mapper
public interface SupProjectRefMapper {

    /** 该供应商参与的项目投影行 (通知文案「参与的项目名」用) */
    record PrjRef(Long projectId, String code, String name) {
    }

    /** 供应商参与的项目 (计价条目 supplier_id 反查, 同一项目多条计价 distinct 去重, code 序) */
    @Select("""
        select distinct p.id as projectId, p.code, p.name
        from prj_pricing g join prj_project p on p.id = g.project_id
        where g.supplier_id = #{sid} and g.deleted = false and p.deleted = false
        order by p.code
        """)
    List<PrjRef> projectsOfSupplier(@Param(SupplierConstants.SID) Long sid);
}
