package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 员工工作汇报 (一人一周期一行; 重复提交 = 覆盖, 只能交当前开放周期)。
 * content/attachments/receivers 三列 JSONB, 形状与键名见 {@link com.jc.oa.report.ReportConstants}。
 */
@Getter
@Setter
@TableName(value = "work_report", autoResultMap = true)
public class WorkReportEntity extends BaseEntity {

    /** 提交人 sys_user.id (会话解析, 禁前端传) */
    private Long reporterUserId;

    /** 提交人显示名快照 (列表零 join) */
    private String reporterName;

    /** 周期归属开始日 (周期 = 当日 &lt;起点&gt; – 次日 &lt;起点&gt;) */
    private LocalDate periodDate;

    /** 内容 JSONB {"today":必填,"plan":"","others":""} 固定三键 */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String content;

    /** 附件元数据快照 [{id,name,size,type,at,by,path}] (本体 FileStore biz=report) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String attachments;

    /** 汇报对象快照 [{id,name}] (收到箱 @> 包含查询) */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String receivers;
}
