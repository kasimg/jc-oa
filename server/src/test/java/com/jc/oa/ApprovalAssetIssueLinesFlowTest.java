package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.asset.AssetConstants;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.ApprovalCtrlConstants;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 刀5 表单改版·领用明细行集成测试 (2026-11-15 拍板, 例子表 3.1 领用全行): 领用型 (40)
 * ext = 模板 lines 控件 ({lines:[{k,rows}]}, 与自定义型同链权威化), 发起口行闸
 * (asset 已选 / qty ≥1 / 至少一行) + 通过后 asset_log 逐行落流转 (BEFORE_COMMIT 同事务
 * 全成全败, 数量不拆流转) + 存量旧 ext.asset 单键回写兼容 (在途单不断链) + V267 预设行
 * ext 形状钉。会话面照 AssetApprovalWriteBackFlowTest (发起 = 冒烟账号, 审批 = 自建
 * admin 账号, def 种子树改指审批人)。
 */
class ApprovalAssetIssueLinesFlowTest extends PersonnelFlowTestSupport {

    private static final String APPROVER_USER = "asset_issue_lines_appr";
    private static final String APPROVER_PASSWORD = "AssetIssueLines123";

    @Autowired
    private SysUserMapper sysUserMapper;

    private String approverCookie;

    @BeforeEach
    void establishApprover() {
        SysUserEntity existing = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, APPROVER_USER).last(OaConstants.SQL_LIMIT_ONE));
        if (existing == null) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(APPROVER_USER);
            user.setNickname("领用明细审批人");
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(APPROVER_PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
        grantAdminRole(APPROVER_USER);
        approverCookie = loginSession(APPROVER_USER, APPROVER_PASSWORD);
        String tree = "[{\"kind\":\"approver\",\"mode\":\"sequence\","
                + "\"source\":\"members\",\"userIds\":[" + approverId() + "]}]";
        jdbc.update("update hros_approval_flow_def set tree = ?::jsonb "
                + "where form_type = 40 and deleted = false", tree);
    }

    /** 台账一行 (闲置; 集成库每次重建, 各用例唯一 code 隔离日志状态) */
    private void seedAsset(String code) {
        jdbc.update("insert into asset_item (code, name, cat) values (?, ?, ?)",
                code, "领用明细测试设备", "电脑");
    }

    /** 发起领用单 (V267 起模板 ext = 单 lines 控件; ext 形状与自定义型同构) */
    private String applyIssue(String extJson) {
        return post("/api/approval/form/apply", Map.of(
                "formType", 40,
                "reason", "领用明细行冒烟",
                "startDate", OaTime.DATE.format(OaTime.today()),
                "ext", extJson));
    }

    /** 明细行 ext 载荷 (k=lines 单实例; rows 行对象子键 = 子控件类型 asset/number) */
    private static String linesExt(String... assetQtyPairs) {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < assetQtyPairs.length; i += 2) {
            if (i > 0) {
                rows.append(',');
            }
            rows.append("{\"asset\":\"").append(assetQtyPairs[i])
                    .append("\",\"number\":\"").append(assetQtyPairs[i + 1]).append("\"}");
        }
        return "{\"lines\":[{\"k\":\"lines\",\"rows\":[" + rows + "]}]}";
    }

    private String approverId() {
        return String.valueOf(idOf("select id from sys_user where username = '" + APPROVER_USER + "'"));
    }

    private String approveAs(long formId) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, approverCookie);
        ResponseEntity<String> resp = rest.exchange("/api/approval/form/approve",
                HttpMethod.POST, new HttpEntity<>(Map.of("id", String.valueOf(formId)), headers),
                String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private int formStatus(long formId) {
        return jdbc.queryForObject(
                "select status from hros_approval_form where id = ?", Integer.class, formId);
    }

    private int issueLogCount(String code) {
        return jdbc.queryForObject(
                "select count(*) from asset_log where asset_code = ? and kind = 1",
                Integer.class, code);
    }

    @Test
    @DisplayName("V267 迁移后模板 40 预设行 ext = 单 lines 控件 (asset+number 两列必填)")
    void presetTemplateShapeAfterMigration() {
        String ext = jdbc.queryForObject(
                "select ext::text from hros_approval_custom_type where form_type = 40 "
                        + "and deleted = false", String.class).replace(" ", "");
        assertThat(ext).contains("\"controls\":[\"lines\"]")
                .contains("\"t\":\"asset\"").contains("\"t\":\"number\"")
                .contains("\"required\":true");
    }

    @Test
    @DisplayName("回写读键双源钉: asset 域同字面常量与 approval 域单源逐值一致 (红线 19b)")
    void writebackKeysMirrorApprovalConstants() {
        assertThat(AssetConstants.ISSUE_EXT_KEY_LINES)
                .isEqualTo(ApprovalCtrlConstants.FORM_EXT_KEY_LINES);
        assertThat(AssetConstants.ISSUE_LINES_KEY_ROWS)
                .isEqualTo(ApprovalCtrlConstants.LINES_SNAPSHOT_KEY_ROWS);
        assertThat(AssetConstants.FIELD_ASSET)
                .isEqualTo(ApprovalCtrlConstants.LINES_CHILD_ASSET);
    }

    @Test
    @DisplayName("两行明细: 发起落权威快照两行, 通过后 asset_log 逐行 2 条 (同事务, who/srcInst 对单)")
    void twoLinesWriteTwoLogs() {
        String a = "AS-LINE-A";
        String b = "AS-LINE-B";
        seedAsset(a);
        seedAsset(b);
        String applied = applyIssue(linesExt(a, "1", b, "3"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        // 落库 ext = 服务端权威快照 (k/n/cols/rows; 行键 asset/number)
        String ext = jdbc.queryForObject(
                "select ext::text from hros_approval_form where id = ?", String.class, formId)
                .replace(" ", "");
        assertThat(ext).contains("\"k\":\"lines\"").contains("\"cols\"")
                .contains("\"asset\":\"" + a + "\"").contains("\"asset\":\"" + b + "\"")
                .contains("\"number\":\"1\"").contains("\"number\":\"3\"");

        assertThat(code(approveAs(formId))).isEqualTo("OK");
        for (String code : List.of(a, b)) {
            Map<String, Object> log = jdbc.queryForMap(
                    "select kind, who, note, src_inst, due_on from asset_log where asset_code = ?",
                    code);
            assertThat(log.get("kind")).isEqualTo(1);
            assertThat(log.get("who")).isEqualTo(SMOKE_NAME);
            assertThat(log.get("note")).isEqualTo("");
            assertThat(String.valueOf(log.get("src_inst"))).isEqualTo(String.valueOf(formId));
            assertThat(log.get("due_on")).isNull();
        }
    }

    @Test
    @DisplayName("qty=3 不拆流转: 单资产数量 3, 通过后该资产 1 条流转 (数量仅单据记录)")
    void qtyOverOneKeepsSingleLog() {
        String code = "AS-LINE-QTY3";
        seedAsset(code);
        String applied = applyIssue(linesExt(code, "3"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        assertThat(code(approveAs(formId))).isEqualTo("OK");
        assertThat(issueLogCount(code)).isEqualTo(1);
    }

    @Test
    @DisplayName("行闸负例: 行资产未选 / qty 0 / qty 缺键 / 空明细 —— 发起即拒 APR-1099")
    void rowGatesRejectAtApply() {
        seedAsset("AS-LINE-GATE");
        // 行资产未选 (asset 空被 writeRow 折键 → 必填闸)
        assertThat(code(applyIssue(linesExt("", "1"))))
                .isEqualTo("APR-1099");
        // qty < 1
        assertThat(code(applyIssue(linesExt("AS-LINE-GATE", "0"))))
                .isEqualTo("APR-1099");
        // qty 缺键 (行只有 asset, 领用行闸硬拦数量必填)
        assertThat(code(applyIssue("{\"lines\":[{\"k\":\"lines\",\"rows\":"
                + "[{\"asset\":\"AS-LINE-GATE\"}]}]}")))
                .isEqualTo("APR-1099");
        // 无有效明细 (空 ext → 至少一行闸)
        assertThat(code(applyIssue("{}"))).isEqualTo("APR-1099");
        // 旧 ext.asset 单键混进新发起 → 顶层未知键拒 (新单必须走 lines)
        assertThat(code(applyIssue("{\"asset\":\"AS-LINE-GATE\"}")))
                .isEqualTo("APR-1099");
    }

    @Test
    @DisplayName("qty 闸文案带行号与控件名 (须不小于 1)")
    void qtyGateMessage() {
        seedAsset("AS-LINE-MSG");
        String resp = applyIssue(linesExt("AS-LINE-MSG", "1", "AS-LINE-MSG2", "0.5"));
        assertThat(code(resp)).isEqualTo("APR-1099");
        assertThat(resp).contains("第 2 行").contains("不小于 1");
    }

    @Test
    @DisplayName("同资产两行: 第二行被首行新流转推离闲置, AST-0021 整单回滚仍审批中")
    void duplicateAssetRowsRollBack() {
        String code = "AS-LINE-DUP";
        seedAsset(code);
        String applied = applyIssue(linesExt(code, "1", code, "1"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        assertThat(code(approveAs(formId))).isEqualTo("AST-0021");
        assertThat(formStatus(formId)).isEqualTo(1);
        assertThat(issueLogCount(code)).isZero();
    }

    @Test
    @DisplayName("存量在途单兼容: 旧 ext.asset 单键 (带 use) 通过后照旧行为落 1 条流转, note 带用途与单号")
    void legacySingleAssetExtStillWritesBack() {
        String code = "AS-LINE-LEGACY";
        seedAsset(code);
        // 新链发起 (拿在途单 + def 建链), 再把落库 ext 改回旧单键形状 —— 模拟刀5 前存量在途单
        String applied = applyIssue(linesExt(code, "1"));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        jdbc.update("update hros_approval_form set ext = ?::jsonb where id = ?",
                "{\"asset\":\"" + code + "\",\"use\":\"旧单用途\"}", formId);

        assertThat(code(approveAs(formId))).isEqualTo("OK");
        Map<String, Object> log = jdbc.queryForMap(
                "select kind, note from asset_log where asset_code = ?", code);
        assertThat(log.get("kind")).isEqualTo(1);
        assertThat(log.get("note")).isEqualTo("旧单用途（审批单 #" + formId + "）");
    }

    @Test
    @DisplayName("数据范围覆盖闸 (切片3 #20): 审批人范围外资产回写拒 AST-0036, 审批终态整体回滚")
    void approvalHookRejectsOutOfScopeApprover() {
        String appr = "asset_sw_appr";
        long apprId = idOf("select id from sys_user where username = '" + APPROVER_USER + "'");
        jdbc.update("insert into sys_user (username, nickname, user_type, status, password, "
                + "must_change_password, created_at, updated_at, deleted) values (?, '范围外审批人', 0, 0, ?, "
                + "false, now(), now(), false)", appr, passwordEncoder.encode(APPROVER_PASSWORD));
        long uid = idOf("select id from sys_user where username = '" + appr + "'");
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'assetadmin' and deleted = false", uid);
        long zjk = idOf("select id from hros_department where serial_no = 'SEED-ZJK'");
        long cz = idOf("select id from hros_department where serial_no = 'SEED-CZ'");
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, department_id, sys_user_id, "
                + "work_status, created_at, updated_at, deleted) values ('ASDS-SW-AP', '范围外审批人', 1, ?, "
                + "?, 1, now(), now(), false)", zjk, uid);
        jdbc.update("update sys_user set data_scope = 3 where id = ?", uid);
        jdbc.update("update hros_approval_flow_def set tree = ?::jsonb where form_type = 40 and deleted = false",
                "[{\"kind\":\"approver\",\"mode\":\"sequence\",\"source\":\"members\",\"userIds\":[" + uid + "]}]");
        String code = "AS-LINE-SCOPE";
        jdbc.update("insert into asset_item (code, name, cat, org) values (?, '范围外设备', '电脑', ?)", code, cz);
        String applied = applyIssue(linesExt(code, "1"));
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, loginSession(appr, APPROVER_PASSWORD));
        ResponseEntity<String> resp = rest.exchange("/api/approval/form/approve", HttpMethod.POST,
                new HttpEntity<>(Map.of("id", String.valueOf(formId)), headers), String.class);
        assertThat(resp.getBody()).contains("AST-0036");
        assertThat(issueLogCount(code)).isZero();
        jdbc.update("delete from hros_employee where emp_no = 'ASDS-SW-AP'");
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_user where id = ?", uid);
        jdbc.update("update hros_approval_flow_def set tree = ?::jsonb where form_type = 40 and deleted = false",
                "[{\"kind\":\"approver\",\"mode\":\"sequence\",\"source\":\"members\",\"userIds\":[" + apprId + "]}]");
    }
}
