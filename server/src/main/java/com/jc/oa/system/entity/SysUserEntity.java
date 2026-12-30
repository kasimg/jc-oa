package com.jc.oa.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户 (V1 sys_user, BR-SYS-1 账号字段语义)。
 * password 仅存 BCrypt (§11.5); pwd_wrong_count/locked_until 承载防爆破 (DB 计数, 不引 Redis)。
 */
@Getter
@Setter
@TableName("sys_user")
public class SysUserEntity extends BaseEntity {

    private Long deptId;

    private String username;

    private String nickname;

    /** 0 内部 1 供应商 (SUP 自助, P2 细化) */
    private Integer userType;

    private String email;

    private String phone;

    /** 0 未知 1 男 2 女 */
    private Integer gender;

    private String avatar;

    private String password;

    /** 0 启用 1 停用 (BR-SYS-1 状态字段) */
    private Integer status;

    /** 首登强制改密 (工程细化 §11.4) */
    private Boolean mustChangePassword;

    /** 连续登录失败计数, 成功清零 (§11.5) */
    private Integer pwdWrongCount;

    /** 失败 5 次锁 15min 的解锁时点 */
    private LocalDateTime lockedUntil;

    /** 账号有效期 (历史设计预留; 当前无登录闸读取) */
    private LocalDateTime validUntil;

    private String loginIp;

    private LocalDateTime loginAt;

    private String remark;

    /** 组织数据域档位 (V166; 1全部 2手动清单 3本部门 4本部门及以下 5仅个人 6所在分公司子树,
     *  语义单源 OrgScopeConstants / permission-governance §12 —— 与角色侧 sys_role.data_scope 无关) */
    private Integer dataScope;
}
