package com.jc.oa.hros.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 流程定义树 Mapper (V163; V172 拆多变体, 刀2 变体体系退役只留默认行。消费域 Mapper
 * 纪律: 只读投影在此, 写走 BaseMapper)。
 */
@Mapper
public interface ApprovalFlowDefMapper extends BaseMapper<ApprovalFlowDefEntity> {

    /** 该型默认流程 (def_kind=1 未删; 无 = 该型未建定义, 运行时回退 route/自选链) */
    @Select("""
        select * from hros_approval_flow_def
         where deleted = false and form_type = #{formType} and def_kind = 1
         limit 1
        """)
    ApprovalFlowDefEntity defaultByType(@Param(ApprovalConstants.FORM_TYPE) Integer formType);
}
