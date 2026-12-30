package com.jc.oa.task.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.task.TaskConstants;
import com.jc.oa.task.entity.TaskMainEntity;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 任务单 mapper。三条读: 行集 (三视图 × 状态 × 关键字)、统计卡三项、批内进度。
 *
 * <p>三视图不靠动态 SQL 拼串, 用「参数为空即不筛」的自愈形
 * ({@code cast(#{x} as bigint) is null or col = #{x}}): recv 传 assignee / init 传 initiator /
 * all 两个都传 null; 免 {@code <script>} 免字符串拼接 (红线 21e)。自定义 SQL 不带
 * @TableLogic, {@code deleted = false} 写死; 列显式列出 (禁 SELECT *)。</p>
 */
@Mapper
public interface TaskMainMapper extends BaseMapper<TaskMainEntity> {

    /** 统计卡三项行 (进行中 / 临期 / 逾期; 临期与逾期互斥, 判据与 TaskMapping 同源) */
    record CountsRow(long pending, long dueSoon, long overdue) {
    }

    /** 批内进度行 (归批展示「这批 N/M 已完成」) */
    record BatchCountRow(String batchNo, long total, long done) {
    }

    /**
     * 行集: 视图 (assigneeId/initiatorId 二选一或全空) × 状态 × 关键字 (标题/说明/双方姓名,
     * 大小写不敏感) ; 排序 = 进行中在前 → 紧急在前 → 快到期的在前 (未设期望日期的垫底) → 新的在前。
     */
    @Select("""
            select id, batch_no, title, description, priority, initiator_id, initiator_name,
                   assignee_id, assignee_name, assignee_dept, due_at, status, completed_at,
                   complete_note, retracted_at, retract_reason, created_by, created_at, updated_at
              from task_main
             where deleted = false
               and (cast(#{assigneeId} as bigint) is null or assignee_id = #{assigneeId})
               and (cast(#{initiatorId} as bigint) is null or initiator_id = #{initiatorId})
               and (cast(#{status} as smallint) is null or status = #{status})
               and (cast(#{kw} as text) is null
                    or title ilike '%' || #{kw} || '%'
                    or description ilike '%' || #{kw} || '%'
                    or initiator_name ilike '%' || #{kw} || '%'
                    or assignee_name ilike '%' || #{kw} || '%')
             order by status asc, priority desc, due_at asc nulls last, id desc
            """)
    List<TaskMainEntity> search(@Param(TaskConstants.PARAM_ASSIGNEE) Long assigneeId,
            @Param(TaskConstants.PARAM_INITIATOR) Long initiatorId,
            @Param(TaskConstants.PARAM_STATUS) Integer status,
            @Param(TaskConstants.PARAM_KW) String kw);

    /**
     * 统计卡 (随当前视图与关键字, 不随状态筛选 —— 卡片说的是「这个视图里还有多少活」):
     * pending = 进行中, dueSoon = 进行中且 24 小时内到期, overdue = 进行中且已过期。
     */
    @Select("""
            select count(*) filter (where status = 1) as pending,
                   count(*) filter (where status = 1 and due_at is not null
                                      and due_at <= #{soon} and due_at > #{now}) as due_soon,
                   count(*) filter (where status = 1 and due_at is not null
                                      and due_at <= #{now}) as overdue
              from task_main
             where deleted = false
               and (cast(#{assigneeId} as bigint) is null or assignee_id = #{assigneeId})
               and (cast(#{initiatorId} as bigint) is null or initiator_id = #{initiatorId})
               and (cast(#{kw} as text) is null
                    or title ilike '%' || #{kw} || '%'
                    or description ilike '%' || #{kw} || '%'
                    or initiator_name ilike '%' || #{kw} || '%'
                    or assignee_name ilike '%' || #{kw} || '%')
            """)
    CountsRow counts(@Param(TaskConstants.PARAM_ASSIGNEE) Long assigneeId,
            @Param(TaskConstants.PARAM_INITIATOR) Long initiatorId,
            @Param(TaskConstants.PARAM_KW) String kw,
            @Param(TaskConstants.PARAM_NOW) LocalDateTime now,
            @Param(TaskConstants.PARAM_SOON) LocalDateTime soon);

    /**
     * 批内进度 (本页行涉及的批号一次查回; total = 全批条数, done = 其中已完成)。
     * 批号用 CSV 走 {@code = any(...)} (同 deptIdCsv 先例; 批号不含逗号)。
     */
    @Select("""
            select batch_no as batchNo,
                   count(*) as total,
                   count(*) filter (where status = 2) as done
              from task_main
             where deleted = false
               and batch_no = any(string_to_array(#{batchNoCsv}, ',')::text[])
             group by batch_no
            """)
    List<BatchCountRow> batchStats(@Param(TaskConstants.PARAM_BATCH_CSV) String batchNoCsv);
}
