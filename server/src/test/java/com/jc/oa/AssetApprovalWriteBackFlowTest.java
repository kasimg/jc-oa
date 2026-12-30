package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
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
 * 刀B 资产五单迁 approval 集成测试 (V168): 审批中心直发 → 审批通过 → 资产落账回写
 * (AssetApprovalWriteBackNotifier 平移 flow 钩子三步语义)。覆盖: 领用全链
 * (流转行 who/note/srcInst) / 维修两写 (asset_log + asset_repair) / 状态守卫负例
 * (AST-0021 审批整体回滚) / 租借坏日期负例 (AST-0022) 与正常落 due_on / 非资产型静默。
 * 会话面照 ApprovalFormFlowTest: 发起 = 冒烟账号, 审批 = 自建账号挂 admin 基线
 * (点闸恒通, 落账走监听器不过权限点); 链走自选 approverUserIds (def 种子建链与
 * 考勤型同一条 resolve 通路, 不在此重复搭桥)。
 */
@Tag("data-safety")
class AssetApprovalWriteBackFlowTest extends PersonnelFlowTestSupport {

    private static final String APPROVER_USER = "asset_flow_appr";
    private static final String APPROVER_PASSWORD = "AssetFlow123";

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
            user.setNickname("资产回写审批人");
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(APPROVER_PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
        grantAdminRole(APPROVER_USER);
        approverCookie = loginSession(APPROVER_USER, APPROVER_PASSWORD);
        pointSeedDefsAtApprover();
    }

    /** V168 种子 def (dept_leader) 在测试库无员工桥解析不出人 —— 按画布保存语义把五型
     *  def 树改指 members=审批人 (定义建链通路原样走到, 只换审批人来源) */
    private void pointSeedDefsAtApprover() {
        String tree = "[{\"kind\":\"approver\",\"mode\":\"sequence\","
                + "\"source\":\"members\",\"userIds\":[" + approverId() + "]}]";
        jdbc.update("update hros_approval_flow_def set tree = ?::jsonb "
                + "where form_type in (40, 41, 42, 43, 44) and deleted = false", tree);
    }

    /** 台账一行 (闲置; 集成库每次重建, 同类内各用例用唯一 code 隔离日志状态, 不删行) */
    private void seedAsset(String code) {
        jdbc.update("insert into asset_item (code, name, cat) values (?, ?, ?)",
                code, "回写测试笔记本", "电脑");
    }

    /** 发起资产单 (V168 种子 def 建链, 树已指审批人; ext 载荷键名与 flow 表单快照共用) */
    private long applyAsset(int formType, String extJson) {
        String applied = post("/api/approval/form/apply", Map.of(
                "formType", formType,
                "reason", "资产单回写冒烟",
                "startDate", OaTime.DATE.format(OaTime.today()),
                "ext", extJson));
        assertThat(code(applied)).isEqualTo("OK");
        return Long.parseLong(dataValue(applied, "form.id"));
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

    @Test
    @DisplayName("领用全链 (刀5 随动: 发起换新 lines 形状, 用途字段移除 → note 空; 旧单键回写兼容由 ApprovalAssetIssueLinesFlowTest 钉)")
    void issueApprovalWritesAssetLog() {
        String code = "AS-FLOW-40";
        seedAsset(code);
        long formId = applyAsset(40,
                "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"asset\":\"" + code
                        + "\",\"number\":\"1\"}]}]}");
        assertThat(code(approveAs(formId))).isEqualTo("OK");

        Map<String, Object> log = jdbc.queryForMap(
                "select kind, who, note, operator_name, src_inst, due_on from asset_log "
                        + "where asset_code = ?", code);
        assertThat(log.get("kind")).isEqualTo(1);
        assertThat(log.get("who")).isEqualTo(SMOKE_NAME);
        assertThat(log.get("note")).isEqualTo("");
        assertThat(log.get("operator_name")).isEqualTo("系统（审批单落账）");
        assertThat(String.valueOf(log.get("src_inst"))).isEqualTo(String.valueOf(formId));
        assertThat(log.get("due_on")).isNull();
    }

    @Test
    @DisplayName("维修两写: 送修流转 + asset_repair 一行 (state=维修中, sent_at=表单送修日)")
    void repairApprovalWritesLogAndRepairRow() {
        String code = "AS-FLOW-43";
        seedAsset(code);
        String sentOn = OaTime.DATE.format(OaTime.today().minusDays(1));
        long formId = applyAsset(43, "{\"asset\":\"" + code
                + "\",\"fault\":\"键盘失灵\",\"sentOn\":\"" + sentOn
                + "\",\"vendor\":\"某某维修部\",\"fee\":\"180.5\"}");
        assertThat(code(approveAs(formId))).isEqualTo("OK");

        Integer logs = jdbc.queryForObject(
                "select count(*) from asset_log where asset_code = ? and kind = 4",
                Integer.class, code);
        assertThat(logs).isEqualTo(1);
        Map<String, Object> repair = jdbc.queryForMap(
                "select state, sent_at, vendor, fee, note, src_inst from asset_repair "
                        + "where asset_code = ?", code);
        assertThat(repair.get("state")).isEqualTo("维修中");
        assertThat(String.valueOf(repair.get("sent_at"))).startsWith(sentOn);
        assertThat(repair.get("vendor")).isEqualTo("某某维修部");
        assertThat(new BigDecimal(String.valueOf(repair.get("fee"))))
                .isEqualByComparingTo("180.5");
        assertThat(repair.get("note")).isEqualTo("键盘失灵");
        assertThat(String.valueOf(repair.get("src_inst"))).isEqualTo(String.valueOf(formId));
    }

    @Test
    @DisplayName("状态守卫负例: 已报废资产再发领用单, 审批拒 AST-0021 且整单回滚仍审批中")
    void stateGuardRejectsAndRollsBack() {
        String code = "AS-FLOW-GUARD";
        seedAsset(code);
        // 直接落一条报废流转把资产推到终态 (等价历史遗留态)
        jdbc.update("insert into asset_log (asset_code, kind, note, operator_name) "
                + "values (?, 6, '历史报废', '守卫测试')", code);
        long formId = applyAsset(40,
                "{\"lines\":[{\"k\":\"lines\",\"rows\":[{\"asset\":\"" + code
                        + "\",\"number\":\"1\"}]}]}");
        assertThat(code(approveAs(formId))).isEqualTo("AST-0021");
        assertThat(formStatus(formId)).isEqualTo(1);
        Integer newLogs = jdbc.queryForObject(
                "select count(*) from asset_log where asset_code = ? and kind = 1",
                Integer.class, code);
        assertThat(newLogs).isZero();
    }

    @Test
    @DisplayName("租借: dueOn 脏值拒 AST-0022 回滚; 正常值落 kind=1 流转带 due_on")
    void loanDateGuardAndHappyPath() {
        String code = "AS-FLOW-41";
        seedAsset(code);
        long bad = applyAsset(41, "{\"asset\":\"" + code + "\",\"dueOn\":\"不是日期\"}");
        assertThat(code(approveAs(bad))).isEqualTo("AST-0022");
        assertThat(formStatus(bad)).isEqualTo(1);

        seedAsset(code + "B");
        String dueOn = OaTime.DATE.format(OaTime.today().plusDays(14));
        long good = applyAsset(41, "{\"asset\":\"" + code + "B" + "\",\"dueOn\":\"" + dueOn + "\"}");
        assertThat(code(approveAs(good))).isEqualTo("OK");
        Map<String, Object> log = jdbc.queryForMap(
                "select kind, due_on from asset_log where asset_code = ?", code + "B");
        assertThat(log.get("kind")).isEqualTo(1);
        assertThat(String.valueOf(log.get("due_on"))).isEqualTo(dueOn);
    }

    @Test
    @DisplayName("非资产型不消费: 公出单通过不落资产流转 (监听器分型静默返回)")
    void nonAssetTypeIgnored() {
        String code = "AS-FLOW-NA";
        seedAsset(code);
        // 公出单无 def 种子, 走自选链 (ApprovalFormFlowTest.applyOuting 同款)
        String applied = post("/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(approverId()),
                "reason", "非资产型对照冒烟",
                "startDate", OaTime.DATE.format(OaTime.today())));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        assertThat(code(approveAs(formId))).isEqualTo("OK");
        Integer logs = jdbc.queryForObject(
                "select count(*) from asset_log where asset_code = ?",
                Integer.class, code);
        assertThat(logs).isZero();
    }
}
