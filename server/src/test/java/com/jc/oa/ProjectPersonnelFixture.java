package com.jc.oa;

import org.junit.jupiter.api.AfterEach;

/**
 * 项目域「三组多人」判据夹具 (U04 写往返 / U06 必填强校验两类共用，单文件从
 * {@link ProjectTestSupport} 拆出来是 checkstyle 300 行上限倒逼的，不是为拆而拆：
 * 这两处投影正是 {@code ProjectPersonnelGuard} 读的那两张跨模块表)。
 *
 * <p>装的都是<b>判定依据</b>而不是被测对象：客户商务池 = {@code cus_customer.biz_owners}
 * (商务负责人子集那半条读它)，项目助理候选 = {@code role_key='pa'} 角色下的启用有名账号
 * (助理候选那半条读它)。桩账号每次整组重建并在每个用例后清场 —— 它们真会进候选名单，
 * 留给后面的测试类就是埋一个看不见的人。</p>
 */
abstract class ProjectPersonnelFixture extends ProjectTestSupport {

    /**
     * U06 必填强校验的判定依据夹具 · 客户商务池 (0924-01#11「项目的商务负责人只能从对应客户的
     * 商务负责人里选」读的就是 cus_customer.biz_owners 逗号串)。幂等 upsert, 返回客户 id 供载荷用
     * —— 测试库只跑 Flyway、客户表本就是空的, 不建这一档就没人能带商务负责人保存项目。
     */
    protected long personnelCustomerPool(String... owners) {
        String csv = String.join(",", owners);
        jdbc.update("insert into cus_customer (name, code, biz_owners, biz_owner)"
                + " select '项目域夹具客户', 'PFC-U06', ?, btrim(split_part(?, ',', 1)) where not exists"
                + " (select 1 from cus_customer where code = 'PFC-U06')", csv, csv);
        jdbc.update("update cus_customer set biz_owners = ?, biz_owner = btrim(split_part(?, ',', 1)) where code = 'PFC-U06'", csv, csv);
        return jdbc.queryForObject("select id from cus_customer where code = 'PFC-U06'", Long.class);
    }

    /**
     * U06 夹具 · 项目助理候选池 (0925-01 第 2 条「只筛选项目助理角色」= role_key 'pa')。
     * 桩账号每次整组重建 (先删后插, 见 {@link #dropAssistantStubs})，<b>角色行只在库里没有 pa
     * 时才建、且让序列给 id</b>：后面的测试类会重放 db/seed/auth.sql，那句插 pa 用的是
     * {@code ON CONFLICT (id)}，而 uk_sys_role_key 是部分唯一索引 —— pa 只要存在就必须是它那一枚
     * (id=11)。夹具另造一枚别 id 的同码角色，重放当场撞索引判红 (U06 首跑栽在删了重插 → id 变 12，
     * 二跑栽在硬指定 id 11 撞了别类占着的行)。所以<b>能复用就复用</b>，自己建的那枚用完即删，
     * 不给重放链留第二真相。
     * 停用账号与无名账号一律不算候选，那两条各留一个桩账号给 U06 的用例自己判，不在夹具里给。
     */
    protected void personnelAssistantPool(String... nicknames) {
        deleteAssistantStubs();
        if (paRoleId() == null) {
            jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)"
                    + " values ('项目助理', 'pa', 110, 5, 0, false)");
            ownPaRole = true;
        }
        Long roleId = paRoleId();
        int seq = 0;
        for (String nickname : nicknames) {
            seq++;
            jdbc.update("insert into sys_user (username, nickname, password, user_type, status)"
                    + " values (?, ?, 'u06-pa-placeholder', 0, 0)", "u06_pa_" + seq, nickname);
            jdbc.update("insert into sys_user_role (user_id, role_id) select id, ? from sys_user"
                    + " where username = ?", roleId, "u06_pa_" + seq);
        }
    }

    /** 角色行是否是本夹具建的 (只有自建的那枚才轮到清场删掉) */
    private boolean ownPaRole;

    /**
     * 夹具清场 (每个用例后跑): 桩账号真会进「项目助理」候选名单, 不许留给后面的测试类;
     * 角色行只有<b>本夹具自己建的那枚</b>才删 —— 库里原本就有的 pa (auth.sql 那一枚) 是别人的事实源。
     */
    @AfterEach
    void dropAssistantStubs() {
        deleteAssistantStubs();
        if (ownPaRole) {
            jdbc.update("delete from sys_role where role_key = 'pa'");
            ownPaRole = false;
        }
    }

    private Long paRoleId() {
        return jdbc.query("select id from sys_role where role_key = 'pa'",
                (rs, n) -> rs.getLong(1)).stream().findFirst().orElse(null);
    }

    private void deleteAssistantStubs() {
        jdbc.update("delete from sys_user_role where user_id in"
                + " (select id from sys_user where username like 'u06_pa_%')");
        jdbc.update("delete from sys_user where username like 'u06_pa_%'");
    }
}
