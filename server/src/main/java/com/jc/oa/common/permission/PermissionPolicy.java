package com.jc.oa.common.permission;

import com.fasterxml.jackson.databind.JsonNode;
import com.jc.oa.common.base.handler.OaJsonb;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import com.jc.oa.common.web.WebConstants;
import com.jc.oa.common.permission.annotation.Masked;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.permission.annotation.PolicyKey;

/**
 * 权限矩阵 (permission-policy.json) 的装载器 —— 结构层唯一载体 (设计稿 §3)。
 * 这份 JSON 是**编译产物**: 由 tools/GenPermissionPolicy.java 从本仓现存代码
 * (@{@link PolicyKey} 读键 + 写端点上的 @{@link RequiresPoint}/@PreAuthorize) 导出后入库提交,
 * 新鲜度由 PermissionPolicyFreshTest 逐字节钉住。手写常量清单是 SRC 断头链的老路:
 * 抄错一个字符不报错, 只会变成某个角色多看见/少看见一张表。
 * 装载三戒律照 SRC: 读不出来/词表非法直接 {@code IllegalStateException} 拒绝启动 (空表看着
 * "安全"实际全站白页, 默认放行则是全站敞开); allPoints 从 writeAcl 派生不手列。
 */
@Component
public class PermissionPolicy {

    private static final Logger log = LoggerFactory.getLogger(PermissionPolicy.class);

    /** scope 值域 (字面量单源 {@link PermissionConstants}; 同名转发保包内既有引用零改) */
    static final String SCOPE_ALL = PermissionConstants.SCOPE_ALL;
    static final String SCOPE_MINE = PermissionConstants.SCOPE_MINE;
    static final String SCOPE_SERVER_FILTERED = PermissionConstants.SCOPE_SERVER_FILTERED;
    static final Set<String> SCOPES = Set.of(SCOPE_ALL, SCOPE_MINE, SCOPE_SERVER_FILTERED, PermissionConstants.SCOPE_SELF);

    /**
     * 单个读键的收窄规则。
     *
     * @param readRoles 可读的 role_key 名单, {@code ["*"]} = 人人可读
     * @param denyBases 名单之上再整键拦掉的基线
     * @param scope 行范围 all / mine / self / serverFiltered
     */
    public record ReadRule(List<String> readRoles, List<String> denyBases, String scope) {}

    /**
     * 单个写端点的授权要求。
     *
     * @param points 命中任一功能点即可写; 空 = 无功能点闸 
     * @param bases 可写的预置基线名单
     */
    public record WriteRule(List<String> points, List<String> bases) {
    }

    /**
     * 单个读键的字段级登记簿 (PR4-4.2, 改进文档⑧-2; FA3 刀 1 起三态)。判定维度不在此:
     * 字段对**哪些基线**生效由基线默认 seed 行决定 (RoleView.baselineStates 旁挂快照,
     * 消费在 {@link #resolve} 层 2; moneyKeepByBase/customerVisibleBases 两词表节已随
     * FA3 刀 2 与 seed 同批退, §2.4/R7), 本清单只登记「该键有哪些登记字段、各属哪态」
     * —— 登记完整性由各域 golden-face 存真逐字节钉。
     *
     * @param hide HIDE 态字段 (整条不发; 金额类)
     * @param mask MASK 态字段 (值降级字段在; 客户名/简称)
     * @param visible VISIBLE 态字段 (显式登记可见; 与「未登记」两回事, §2.1)
     * @param categories 字段 → 二级分类 (FieldAclCategoryConstants 值域, B1b §七 Q-3;
     *        纯归堆/筛选不参与判定, SYSTEM 类除外 —— 折算 VISIBLE 且写侧锁定)
     */
    public record FieldAcl(List<String> hide, List<String> mask, List<String> visible,
            Map<String, String> categories) {

        public boolean empty() {
            return hide.isEmpty() && mask.isEmpty() && visible.isEmpty();
        }
    }

    private final Map<String, ReadRule> readAcl;
    private final Map<String, WriteRule> writeAcl;
    private final Map<String, FieldAcl> fieldAcl;
    private final Set<String> moneyExempt;
    private final Set<String> projectScopeKeys;
    private final List<String> warnings;
    private final Set<String> allPoints;
    private final FieldAclRules fieldAclRules;
    private final WriteAclRules writeAclRules;

    public PermissionPolicy() {
        this(readResource());
    }

    /** 测试与非 classpath 场景的入口 (入参 = JSON 文本) */
    public PermissionPolicy(String json) {
        this(parse(json));
    }

    private PermissionPolicy(JsonNode root) {
        this.readAcl = readAclOf(root.path(PermissionConstants.POLICY_READ_ACL));
        this.writeAcl = writeAclOf(root.path(PermissionConstants.POLICY_WRITE_ACL));
        this.writeAclRules = new WriteAclRules(writeAcl);
        this.fieldAcl = fieldAclOf(root.path(PermissionConstants.POLICY_FIELD_ACL));
        this.moneyExempt = Set.copyOf(texts(root.path(PermissionConstants.POLICY_MONEY_EXEMPT)));
        this.projectScopeKeys = Set.copyOf(texts(root.path(PermissionConstants.POLICY_PROJECT_SCOPES)));
        this.warnings = List.copyOf(texts(root.path(PermissionConstants.POLICY_WARNINGS)));
        // allPoints = writeAcl 里出现过的功能点全集, 从数据派生 (手列两份必然分叉)
        Set<String> points = new LinkedHashSet<>();
        writeAcl.values().forEach(w -> points.addAll(w.points()));
        this.allPoints = Collections.unmodifiableSet(points);
        this.fieldAclRules = new FieldAclRules(fieldAcl, moneyExempt);
        audit();
        log.info(PermissionTexts.LOG_LOADED,
                readAcl.size(), writeAcl.size(), allPoints.size(), warnings.size());
    }

    public Map<String, ReadRule> readAcl() {
        return readAcl;
    }

    public ReadRule readRule(String key) {
        return readAcl.get(key);
    }

    /** 当前身份能否读取某读键 (与 {@link BootstrapNarrower} 整键拦同判: 未登记/denyBases/readRoles) */
    public boolean readable(String key, RoleView role) {
        ReadRule rule = readAcl.get(key);
        if (rule == null || role == null || rule.denyBases().contains(role.base())) return false;
        List<String> readRoles = rule.readRoles();
        return readRoles.contains(PermissionConstants.ANY_ROLE)
                || readRoles.contains(role.roleKey()) || readRoles.contains(role.base());
    }

    /** 全站唯一字段判定 (§2.2), 判定本体在 {@link FieldAclRules} */
    public Masked.Mode resolve(String readKey, String field, RoleView role) {
        return fieldAclRules.resolve(readKey, field, role);
    }

    /** 判定溯源 (FA4 读端点「生效态+来源层」): 与 {@link #resolve} 同源单判, 判定本体在判定域 */
    public Decision resolveTraced(String readKey, String field, RoleView role) {
        return fieldAclRules.resolveTraced(readKey, field, role);
    }

    /** 生效判定 + 来源层 ({@code PermissionConstants.FIELD_SRC_*}; FA5 界面「来源层显示」直吃) */
    public record Decision(Masked.Mode state, String source) {
    }

    /** 4.4 整列可见性: resolve()==HIDE 的反向枚举 (判定本体在 {@link FieldAclRules}) */
    public List<String> hiddenColumns(String key, RoleView role) {
        return fieldAclRules.hiddenColumns(key, role);
    }

    public FieldAcl fieldAcl(String key) {
        return fieldAcl.get(key);
    }

    /** 登记簿全图 (FA4 读端点枚举登记字段; 装载产物不可变, 键序 = policy JSON 序) */
    public Map<String, FieldAcl> fieldAclMap() {
        return fieldAcl;
    }

    public Map<String, WriteRule> writeAcl() {
        return writeAcl;
    }

    /** 按运行时 URI 查写格 (精确键优先, 再 {var} 模板键); 查无返回 null —— 写闸与审计切面唯一查找口 */
    public WriteAclRules.Match findWrite(String uri) {
        return writeAclRules.findMatch(uri);
    }

    public Set<String> moneyExempt() {
        return moneyExempt;
    }

    public Set<String> projectScopeKeys() {
        return projectScopeKeys;
    }

    public List<String> warnings() {
        return warnings;
    }

    public Set<String> allPoints() {
        return allPoints;
    }

    // ---------- 装载与自检 ----------

    private static JsonNode readResource() {
        try (InputStream in = new ClassPathResource(PermissionConstants.RESOURCE).getInputStream()) {
            return OaJsonb.mapper().readTree(in);
        } catch (Exception e) {
            throw new IllegalStateException(PermissionTexts.policyLoadFail(PermissionConstants.RESOURCE), e);
        }
    }

    private static JsonNode parse(String json) {
        try {
            return OaJsonb.mapper().readTree(json);
        } catch (Exception e) {
            throw new IllegalStateException(PermissionTexts.policyParseFail(), e);
        }
    }

    private static Map<String, ReadRule> readAclOf(JsonNode node) {
        Map<String, ReadRule> out = new LinkedHashMap<>();
        node.fields().forEachRemaining(e -> out.put(e.getKey(), new ReadRule(
                texts(e.getValue().path(PermissionConstants.FIELD_READ_ROLES)),
                texts(e.getValue().path(PermissionConstants.FIELD_DENY_BASES)),
                e.getValue().path(PermissionConstants.FIELD_SCOPE).asText())));
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, WriteRule> writeAclOf(JsonNode node) {
        Map<String, WriteRule> out = new LinkedHashMap<>();
        node.fields().forEachRemaining(e -> out.put(e.getKey(), new WriteRule(
                texts(e.getValue().path(PermissionConstants.FIELD_POINTS)),
                texts(e.getValue().path(PermissionConstants.FIELD_BASES)))));
        return Collections.unmodifiableMap(out);
    }

    private static Map<String, FieldAcl> fieldAclOf(JsonNode node) {
        Map<String, FieldAcl> out = new LinkedHashMap<>();
        node.fields().forEachRemaining(e -> {
            Map<String, String> categories = new LinkedHashMap<>();
            e.getValue().path(PermissionConstants.FIELD_CATEGORIES).fields()
                    .forEachRemaining(c -> categories.put(c.getKey(), c.getValue().asText()));
            out.put(e.getKey(), new FieldAcl(
                    texts(e.getValue().path(PermissionConstants.FIELD_HIDE)),
                    texts(e.getValue().path(PermissionConstants.FIELD_MASK)),
                    texts(e.getValue().path(PermissionConstants.FIELD_VISIBLE)),
                    Map.copyOf(categories)));
        });
        return Collections.unmodifiableMap(out);
    }

    private static List<String> texts(JsonNode node) {
        List<String> out = new ArrayList<>();
        node.forEach(item -> out.add(item.asText()));
        return out;
    }

    /** 自检: 词表与键形状非法即拒绝启动, WARN 清单只输出不拦 (未挂点端点批 1 仍按现状放行,
     */
    public List<String> audit() {
        List<String> problems = new ArrayList<>();
        readAcl.forEach((key, rule) -> auditKey(key, rule, problems));
        writeAcl.forEach((path, rule) -> auditWrite(path, rule, problems));
        projectScopeKeys.forEach(key -> {
            if (!readAcl.containsKey(key)) {
                problems.add(PermissionTexts.auditProjectScopeKey(key));
            }
        });
        moneyExempt.forEach(key -> {
            if (!readAcl.containsKey(key)) {
                problems.add(PermissionTexts.auditMoneyExemptKey(key));
            }
        });
        fieldAcl.forEach((key, acl) -> {
            if (!readAcl.containsKey(key)) {
                problems.add(PermissionTexts.auditFieldAclKey(key));
                return;
            }
            if (acl.empty()) {
                problems.add(PermissionTexts.auditFieldAclEmpty(key));
            }
        });
        return finish(problems);
    }

    private void auditKey(String key, ReadRule rule, List<String> problems) {
        if (!SCOPES.contains(rule.scope())) {
            problems.add(PermissionTexts.auditScopeBad(key, rule.scope()));
        }
        if (rule.readRoles().isEmpty()) {
            problems.add(PermissionTexts.auditRolesEmpty(key));
        }
    }

    private static void auditWrite(String path, WriteRule rule, List<String> problems) {
        if (!path.startsWith(WebConstants.API_PREFIX)) {
            problems.add(PermissionTexts.auditWritePath(path));
        }
        if (rule.bases().isEmpty() && rule.points().isEmpty()) {
            problems.add(PermissionTexts.auditWriteDead(path));
        }
    }

    private List<String> finish(List<String> problems) {
        if (!problems.isEmpty()) {
            throw new IllegalStateException(PermissionTexts.auditFail(problems));
        }
        if (!warnings.isEmpty()) {
            log.warn(PermissionTexts.LOG_PENDING_POINTS, warnings.size(), warnings);
        }
        return problems;
    }
}
