package com.jc.oa.base.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.base.BaseConstants;
import com.jc.oa.base.entity.BaseInfoEntity;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地档案 mapper。行集一条 SQL 带基地名 (V221 起自有列 b.name, 关系查询放消费域,
 * 红线 19b); 数据域过滤 = deptIdsCsv (null = 不受限; 空串 = 全拒; 未挂接行随行放行)。
 * 包C 跨域 SQL 收窄 (2026-11-07): 原 left join hros_department 只为取 d.category 一列
 * (deptCategory, 全仓无消费出口 —— 视图 BaseInfoView/报表行均不读), 去 join 后行集纯本域
 * (hros_department 跨域特批行同刀删行); join 0..1 展开 (主键等值) 对行数与任务计数无影响,
 * 删行为严格等价。
 */
@Mapper
public interface BaseInfoMapper extends BaseMapper<BaseInfoEntity> {

    /** 基地行 (列表页): 档案 (名称自有列) + 进行中任务数 + 启用基地经营核算开关 */
    record BaseListRow(long id, Long deptId, String code, int status, String remark,
            String baseName, boolean operatingEnabled, long runningTasks) {
    }

    /**
     * 基地行集: 基地名随行; deptIdsCsv = 数据域可见组织节点集 (null 不受限,
     * 空串 = any(空数组) 全拒, 未挂接行不受域限); code/名称关键字模糊。
     * group by b.id (主键, PG 函数依赖展开其余 b 列); count(t.id) 主体 = 本域 base_task。
     */
    @Select("""
            select b.id, b.dept_id, b.code, b.status, b.remark,
                   b.name as base_name,
                   b.operating_enabled,
                   count(t.id) filter (where t.status = 1 and t.task_type = 'LEGACY') as running_tasks
              from base_info b
              left join base_task t on t.base_id = b.id and t.deleted = false
             where b.deleted = false
               and (cast(#{deptIdsCsv} as text) is null
                    or b.dept_id is null
                    or b.dept_id = any(string_to_array(#{deptIdsCsv}, ',')::bigint[]))
               and (cast(#{kw} as text) is null
                    or b.code ilike '%' || #{kw} || '%'
                    or b.name ilike '%' || #{kw} || '%')
             group by b.id
             order by b.id desc
            """)
    List<BaseListRow> search(@Param(BaseConstants.PARAM_DEPT_IDS_CSV) String deptIdsCsv,
            @Param("kw") String kw);
}
