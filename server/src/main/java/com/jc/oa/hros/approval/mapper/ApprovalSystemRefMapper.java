package com.jc.oa.hros.approval.mapper;

import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 字典/基地侧只读投影 (控件化刀1 段 B + 基地组件刀, 消费域 RefMapper 纪律 红线 D19b:
 * 单表投影 + 写死 deleted 过滤 + 禁写) —— dictPick 控件保存口绑类型闸与发起口选项值域闸:
 * sys_dict_type 启用类型存在 / sys_dict_data 启用项含指定选项文本; base 控件发起口
 * 存在性闸与候选窄端点投影 (base_info 单表, 禁 join 别域大表)。
 */
@Mapper
public interface ApprovalSystemRefMapper {

    /** 启用字典类型存在闸 (dictPick 保存口: props.dictType 须是启用类型编码) */
    @Select("""
        select exists(select 1 from sys_dict_type
         where deleted = false and status = 0 and dict_type = #{dictType})
        """)
    boolean dictTypeEnabled(@Param(ApprovalCtrlConstants.PARAM_DICT_TYPE) String dictType);

    /** 启用字典项存在闸 (dictPick 发起口: 值 = 选项文本, 存文本是既有口径 —— 删项后旧单不受影响) */
    @Select("""
        select exists(select 1 from sys_dict_data
         where deleted = false and status = 0 and dict_type = #{dictType} and dict_label = #{label})
        """)
    boolean dictValueExists(@Param(ApprovalCtrlConstants.PARAM_DICT_TYPE) String dictType, @Param(ApprovalCtrlConstants.PARAM_LABEL) String label);

    /** 候选行 (id+name 两键, 零业务字段) */
    record CandidateRow(String id, String name) {
    }

    /** 基地候选 (审批域窄端点: 未删全量, 不闸停用位 —— 停用基地在途单重提仍应过;
     *  id = base_info 主键串, 与控件值口径一致) */
    @Select("""
        select id::text as id, name from base_info
         where deleted = false
         order by id
        """)
    List<CandidateRow> baseCandidates();

    /** 基地当前名 (服务端权威重写快照 name 用; 查无 null) */
    @Select("""
        select name from base_info
         where deleted = false and id = #{id}
         limit 1
        """)
    String baseNameOf(@Param(ApprovalCtrlConstants.PARAM_ID) long id);
}
