package com.jc.oa.demand.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import com.jc.oa.demand.DemandConstants;
import lombok.Getter;
import lombok.Setter;

/**
 * 需求留言 (V273 demand_comment, append-only: 无编辑/删除)。
 *
 * <p>提交人与受理人互见; 终态后禁留言 (写侧 DEMAND-1010); 内容 ≤1000 服务端校验。</p>
 */
@Getter
@Setter
@TableName(DemandConstants.TABLE_COMMENT)
public class DemandCommentEntity extends AppendOnlyEntity {

    /** demand_main.id */
    private Long demandId;

    /** 留言人 sys_user.id */
    private Long userId;

    /** 留言人显示名快照 */
    private String userName;

    /** 留言正文 (≤1000) */
    private String content;
}