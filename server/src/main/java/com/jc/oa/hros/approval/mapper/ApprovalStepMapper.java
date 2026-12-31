package com.jc.oa.hros.approval.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.jc.oa.hros.approval.ApprovalConstants;
import com.jc.oa.hros.approval.entity.ApprovalStepEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_approval_step mapper —— 单表条件查/CRUD 走 wrapper 链式 (红线 D19);
 * 刀4 列表筛选例外一条: 「已处理」分页的筛选谓词落在单据列 (formType/status/kw),
 * join hros_approval_form 下沉 SQL (照 ApprovalFormMapper.selectTodoPage 先例)。
 */
@Mapper
public interface ApprovalStepMapper extends BaseMapper<ApprovalStepEntity> {

    /**
     * 已处理分页 (刀4 列表筛选): 我动作过的节点一节点一行 (action 非空), join 未删单据
     * (软删单据行不出且不占分页 total —— 原分页后 Java filter 的职责收编进 SQL 谓词);
     * formType/status/kw 谓词与 selectTodoPage 逐字同构 (kw 三路: 单号词面/事由/发起人
     * 显示名, nameHitIds 恒非空由调用方哨兵保证); 排序照旧 actedAt desc, id desc。
     */
    @Select("""
        <script>
        select s.* from hros_approval_step s
         join hros_approval_form f on f.id = s.form_id and f.deleted = false
         where s.deleted = false
           and s.approver_user_id = #{approverUserId}
           and s.action is not null
           and (cast(#{formType} as int) is null or f.form_type = #{formType})
           and (cast(#{status} as int) is null or f.status = #{status})
           and (cast(#{kw} as text) is null
                or cast(f.id as text) ilike '%' || #{kw} || '%'
                or f.reason ilike '%' || #{kw} || '%'
                or f.applicant_user_id in
                <foreach collection='nameHitIds' item='uid' open='(' separator=',' close=')'>#{uid}</foreach>)
         order by s.acted_at desc, s.id desc
        </script>
        """)
    IPage<ApprovalStepEntity> selectHandledPage(IPage<ApprovalStepEntity> page,
            @Param(ApprovalConstants.APPROVER_USER_ID) Long approverUserId,
            @Param(ApprovalConstants.FORM_TYPE) Integer formType,
            @Param(ApprovalConstants.STATUS) Integer status,
            @Param(ApprovalConstants.KW) String kw,
            @Param("nameHitIds") List<Long> nameHitIds);

    /** 判断某账号是否出现在指定审批单集合的未删节点链中 (审批人或抄送节点) */
    @Select("""
            <script>
            select count(*) from hros_approval_step
             where deleted = false
               and approver_user_id = #{userId}
               and form_id in
               <foreach collection='formIds' item='id' open='(' separator=',' close=')'>#{id}</foreach>
            </script>
            """)
    long countParticipantInForms(@Param("formIds") List<Long> formIds,
            @Param("userId") Long userId);
}
