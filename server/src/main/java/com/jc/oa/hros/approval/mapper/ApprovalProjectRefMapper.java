package com.jc.oa.hros.approval.mapper;

import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 项目侧只读投影 (控件化刀1 段 B, 消费域 RefMapper 纪律 红线 D19b: 单表投影 + 写死
 * deleted 过滤 + 禁写) —— project 控件发起口存在性闸。候选读面沿用现有 projects
 * 读键 (web PROJECTS 台账), 本 mapper 只做「选中值仍在册」的服务端权威复核。
 */
@Mapper
public interface ApprovalProjectRefMapper {

    /** 项目存在闸 (project 控件值 JSON {id,name} 的 id = 项目编号 code; 不闸状态位
     *  —— 终止项目在途单重提仍应过, 候选口径与 web PROJECTS 全量一致) */
    @Select("""
        select exists(select 1 from prj_project
         where deleted = false and code = #{code})
        """)
    boolean projectExists(@Param(ApprovalCtrlConstants.PARAM_CODE) String code);

    /** 候选行 (id+name 两键, 零业务字段) */
    record CandidateRow(String id, String name) {
    }

    /** 项目候选 (审批域窄端点: 未删且未终止〔status 6〕; id=项目编号 code, 与控件值口径一致;
     *  候选域暂定全部未终止项目 —— 收窄为仅本人参与改谓词即可) */
    @Select("""
        select code as id, name from prj_project
         where deleted = false and status <> 6
         order by id
        """)
    List<CandidateRow> projectCandidates();

    /** 项目当前名 (服务端权威重写快照 name 用; 查无 null) */
    @Select("""
        select name from prj_project
         where deleted = false and code = #{code}
         limit 1
        """)
    String projectNameOf(@Param(ApprovalCtrlConstants.PARAM_CODE) String code);
}
