package com.jc.oa.hros.personnel.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 入职登记表 token (V140): 每位待入职候选人一条链接, 7 天有效;
 * 提交后 submitted_at 非空且 submitted_payload 存 JSON, 重复提交拒绝。
 */
@Getter
@Setter
@TableName("hros_entry_token")
public class PersonnelEntryTokenEntity extends BaseEntity {

    private Long employeeId;

    private String token;

    private LocalDateTime expiresAt;

    private LocalDateTime submittedAt;

    /** 提交内容 JSON 文本: {fields:{...}, blockRows:{"5":[{...}]}} */
    private String submittedPayload;
}
