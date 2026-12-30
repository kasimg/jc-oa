package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.entity.PrjChangeLogEntity;
import com.jc.oa.project.entity.PrjStatusLogEntity;
import com.jc.oa.project.mapper.PrjStatusLogMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目状态逆流转 (2026-12-18): 仅「已收款 → 执行中」一条逆向边; 商务手动触发、原因必填、
 * 同月重复放行; 双写状态留痕 (prj_status_log) + 变更留痕 (prj_change_log, 动作词「状态逆流转」);
 * 权限点 status.recycle 门禁; 只改当前状态, 历史留痕与业务数据原样保留。
 */
public class ProjectRecycleTest extends ProjectTestSupport {

    private static final String[] STATION_NAMES = {
            "试标中", "执行中", "已验收", "已对账", "已开票", "已收款", "已终止"};

    @Autowired
    PrjStatusLogMapper statusLogMapper;

    private String savedBusinessCarrier;
    private boolean carrierSeeded;

    @AfterEach
    void restoreBusinessCarrier() {
        if (!carrierSeeded) {
            return;
        }
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
        if (savedBusinessCarrier != null) {
            jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                    + "select 'sysadmin.role', r.id, ?::jsonb from sys_role r where r.role_key = 'business'",
                    savedBusinessCarrier);
        }
        carrierSeeded = false;
    }

    @Test
    void recyclePaidProjectToRunningAndDualWritesTrail() {
        String code = insertProject("WR-RCL-1", "逆流转冒烟项目", 5, null);
        long pid = pidOf(code);
        jdbc.update("insert into prj_change_log (project_id, action, detail) values (?, '创建项目', '创建')", pid);
        String json = post("/api/project/recycle", Map.of("id", code, "reason", "  10 月结算完成，下月继续  "));
        assertThat(read(json, "$.code", String.class)).isEqualTo("OK");
        assertThat(read(json, "$.data.state", String.class)).isEqualTo("执行中");
        PrjStatusLogEntity status = statusLogMapper.selectOne(Wrappers.<PrjStatusLogEntity>lambdaQuery()
                .eq(PrjStatusLogEntity::getProjectId, pid));
        assertThat(status.getOldStatus()).isEqualTo(5);
        assertThat(status.getNewStatus()).isEqualTo(1);
        assertThat(status.getReason()).isEqualTo("10 月结算完成，下月继续");
        PrjChangeLogEntity log = changeLogMapper.selectOne(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, pid)
                .eq(PrjChangeLogEntity::getAction, "状态逆流转"));
        assertThat(log.getDetail()).isEqualTo("已收款 → 执行中（10 月结算完成，下月继续）");
        assertThat(log.getCreatedBy()).isEqualTo(smokeUserId);
        assertThat(changeLogMapper.selectCount(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, pid)
                .eq(PrjChangeLogEntity::getAction, "创建项目"))).isEqualTo(1L);
    }

    @Test
    void nonPaidStatesAndTerminatedRejectedAsPrj0002() {
        for (int state = 0; state <= 6; state++) {
            if (state == 5) {
                continue;
            }
            String code = insertProject("WR-RCL-2-" + state, "逆流转拒态项目" + state, state, null);
            assertThat(read(post("/api/project/recycle", Map.of("id", code, "reason", "x")),
                    "$.code", String.class)).as("state=" + state).isEqualTo("PRJ-0002");
            assertThat(projectRow(code)).containsEntry("state", STATION_NAMES[state]);
            assertThat(statusLogMapper.selectCount(Wrappers.<PrjStatusLogEntity>lambdaQuery()
                    .eq(PrjStatusLogEntity::getProjectId, pidOf(code)))).isZero();
        }
        assertThat(read(post("/api/project/recycle", Map.of("id", "WR-RCL-NOPE", "reason", "x")),
                "$.code", String.class)).isEqualTo("PRJ-0001");
    }

    @Test
    void blankReasonRejectedAsPrj0069WithoutWrites() {
        String code = insertProject("WR-RCL-3", "逆流转空原因项目", 5, null);
        for (String reason : new String[] {"", "   "}) {
            assertThat(read(post("/api/project/recycle", Map.of("id", code, "reason", reason)),
                    "$.code", String.class)).isEqualTo("PRJ-0069");
        }
        assertThat(projectRow(code)).containsEntry("state", "已收款");
        assertThat(statusLogMapper.selectCount(Wrappers.<PrjStatusLogEntity>lambdaQuery()
                .eq(PrjStatusLogEntity::getProjectId, pidOf(code)))).isZero();
        assertThat(changeLogMapper.selectCount(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, pidOf(code))
                .eq(PrjChangeLogEntity::getAction, "状态逆流转"))).isZero();
    }

    @Test
    void sameMonthRepeatAllowedAndEachWritesTrail() {
        String code = insertProject("WR-RCL-4", "逆流转同月重复项目", 5, null);
        long pid = pidOf(code);
        assertThat(read(post("/api/project/recycle", Map.of("id", code, "reason", "第一轮")),
                "$.code", String.class)).isEqualTo("OK");
        jdbc.update("update prj_project set status = 5 where id = ?", pid);
        assertThat(read(post("/api/project/recycle", Map.of("id", code, "reason", "第二轮")),
                "$.code", String.class)).isEqualTo("OK");
        List<PrjStatusLogEntity> rows = statusLogMapper.selectList(Wrappers.<PrjStatusLogEntity>lambdaQuery()
                .eq(PrjStatusLogEntity::getProjectId, pid).orderByAsc(PrjStatusLogEntity::getId));
        assertThat(rows).hasSize(2);
        for (PrjStatusLogEntity row : rows) {
            assertThat(row.getOldStatus()).isEqualTo(5);
            assertThat(row.getNewStatus()).isEqualTo(1);
        }
        assertThat(changeLogMapper.selectCount(Wrappers.<PrjChangeLogEntity>lambdaQuery()
                .eq(PrjChangeLogEntity::getProjectId, pid)
                .eq(PrjChangeLogEntity::getAction, "状态逆流转"))).isEqualTo(2L);
    }

    @Test
    void withoutRecyclePointDeniedAuth403() {
        savedBusinessCarrier = jdbc.query(
                "select data::text from sys_field_data where biz_object = 'sysadmin.role' "
                        + "and biz_id = (select id from sys_role where role_key = 'business')",
                rs -> rs.next() ? rs.getString(1) : null);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = 'business')");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, '{"base":"business","points":["act:status.paid","act:status.exec"]}'::jsonb
                from sys_role r where r.role_key = 'business'
                """);
        carrierSeeded = true;
        String user = asUserWithRole("rcl_biz", "逆流转商务");
        String code = insertProject("WR-RCL-5", "逆流转无点项目", 5, null);
        jdbc.update("update prj_project set pm = ?, pms = ?::jsonb where code = ?",
                "逆流转商务", "[\"逆流转商务\"]", code);
        ResponseEntity<String> resp = rawPostAs(user, "/api/project/recycle",
                Map.of("id", code, "reason", "无点"));
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(resp.getBody()).contains("AUTH-403");
        assertThat(projectRow(code)).containsEntry("state", "已收款");
    }

    @Test
    void recyclePointCatalogRowSeededByMigration() {
        assertThat(jdbc.queryForObject("""
                select count(*) from sys_menu c join sys_menu p on p.id = c.parent_id
                where c.perms = 'act:status.recycle' and p.perms = 'page:project' and c.menu_type = 2
                """, Integer.class)).isEqualTo(1);
    }

    private long pidOf(String code) {
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    /** 现建账号挂 business 角色, 回用户名 (ProjectEdgeGateD1Test 同款) */
    private String asUserWithRole(String username, String nickname) {
        List<Long> ids = jdbc.queryForList("select id from sys_user where username = ?", Long.class, username);
        if (ids.isEmpty()) {
            jdbc.update("""
                    insert into sys_user (username, nickname, user_type, status, password,
                        must_change_password, created_at, updated_at, deleted)
                    values (?, ?, 0, 0, ?, false, now(), now(), false)
                    """, username, nickname, passwordEncoder.encode(SMOKE_PASSWORD));
        }
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = 'business'", Long.class);
        Long userId = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", userId, roleId);
        return username;
    }

    private ResponseEntity<String> rawPostAs(String username, String path, Object body) {
        HttpHeaders headers = cookieHeader(loginSession(username, SMOKE_PASSWORD));
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, headers), String.class);
    }
}