package com.jc.oa.hros.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalCustomTypeEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.util.List;

/**
 * 审批自定义类型 Mapper (本刀; 消费域 Mapper 纪律: 只读投影在此, 写走 BaseMapper)。
 */
@Mapper
public interface ApprovalCustomTypeMapper extends BaseMapper<ApprovalCustomTypeEntity> {

    /** 全量行 (启用+停用, 未删; 刀3 读序 = sort 升 NULL 尾随, 同段 form_type 升序) */
    @Select("""
        select * from hros_approval_custom_type
         where deleted = false
         order by sort asc nulls last, form_type asc
        """)
    List<ApprovalCustomTypeEntity> listAll();

    /** 按 form_type 取未删行 (发起闸/保存 def 放行/改名定位; 无行 null) */
    @Select("""
        select * from hros_approval_custom_type
         where deleted = false and form_type = #{formType}
         limit 1
        """)
    ApprovalCustomTypeEntity byType(@Param(ApprovalConstants.FORM_TYPE) Integer formType);

    /** 下一个可用码 (自建段现存最大码 + 1, 含软删行 —— 删过的码不复用, 防新旧单据同码;
     *  无自建行 = 2000。只看 2000+ 段: V174 预设组件行 (form_type = 内置码 1~103) 落同表,
     *  若混入会把发号拉低撞类型闸 APR-1002) */
    @Select("""
        select coalesce(max(form_type), 1999) + 1 from hros_approval_custom_type
         where form_type >= 2000
        """)
    int nextFormType();

    /** 该型审批单存量 (含历史/已删单据; 删除守卫判据 —— 有单即不可删) */
    @Select("""
        select count(*) from hros_approval_form where form_type = #{formType}
        """)
    long formCountOfType(@Param(ApprovalConstants.FORM_TYPE) Integer formType);

    /** 排序单列更新 (刀3; 不走 updateById —— 实体 component 列 ALWAYS 策略, patch 会抹绑定键);
     *  返回 0 = 该 form_type 无未删行, 调用方折 APR-1133 */
    @Update("""
        update hros_approval_custom_type
           set sort = #{sort}, updated_at = now()
         where form_type = #{formType} and deleted = false
        """)
    int updateSortByType(@Param(ApprovalConstants.FORM_TYPE) Integer formType,
            @Param("sort") Integer sort);
}
