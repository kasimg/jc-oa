package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.system.SystemConstants;
import org.springframework.web.bind.annotation.RequestMethod;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.web.DupKeyGuard;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.UserLog;
import com.jc.oa.system.sysadmin.entity.SysFieldDataEntity;
import com.jc.oa.system.sysadmin.entity.SysOperLogEntity;
import com.jc.oa.system.sysadmin.mapper.SysFieldDataRowMapper;
import com.jc.oa.system.sysadmin.mapper.SysOperLogRowMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;

/**
 * 本域过渡载体仓 (契约 §2 末 + §5-C1/§5-C2)。
 *
 * <p>schema 缺口不改 Flyway, 一律借 {@code sys_field_data} (V7, BR-FIELD-1「新增字段零 DDL」) 的
 * JSON 载体承载, biz_object 前缀 {@code sysadmin.} 与字段配置域互不撞名:</p>
 * <ul>
 * <li>{@code sysadmin.role} → {@code {"base":基线 code,"points":[抓包原序自选点]}}：
 * sys_role 无 base 列; sys_role_menu 为 append-only 且 uk(role_id,menu_id) 表达不了「取消勾选」,
 * 故角色点集以本载体为权威 (sys_role_menu 退化为「只增不减」的粗粒度授权索引, 供 @PreAuthorize)。</li>
 * <li>{@code sysadmin.account} → {@code {"createdBy":创建人显示名,"logs":[留痕, 新→旧]}}：
 * sys_user 无字段级留痕表; 同一变更另在 sys_oper_log 追加一条不可篡改的兜底审计。</li>
 * <li>{@code sysadmin.field_acl_base.<基线 code>} → {@code {"fields":{"<readKey>.<field>":"HIDE|MASK|VISIBLE"}}}：
 * 字段 ACL 基线默认行 (FA3 刀 2, 设计稿 field-acl-registry §2.3; 写入者 = V45 seed, 判定 =
 * RoleView.baselineStates 旁挂快照进 resolve 层 2)。</li>
 * <li>{@code sysadmin.field_acl_override.<role_key>} → 同上形状：字段 ACL 角色覆盖行 (FA4, R2 定稿,
 * 每角色一行; 写入者 = role-field-acl 端点, 判定 = RoleView.overrideStates 旁挂快照进 resolve 层 1)。</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysadminStore {

    /** 角色载体 biz_object */
    public static final String ROLE_OBJ = SystemConstants.STORE_ROLE;

    /** 账号载体 biz_object */
    public static final String ACCOUNT_OBJ = SystemConstants.STORE_ACCOUNT;

    /** sys_oper_log.title 本域固定模块名 */
    public static final String OPER_TITLE = SystemConstants.OPER_TITLE;

    /** 字段 ACL 基线/覆盖行 biz_id 恒值 (列是 BIGINT 装不下 code/role_key, 分档走 biz_object 后缀) */
    private static final long FIELD_ACL_ROW_BIZ_ID = 0L;

    private final SysFieldDataRowMapper carrierMapper;
    private final SysOperLogRowMapper operLogMapper;
    private final SysUserMapper sysUserMapper;
    private final ObjectMapper objectMapper;

    /** 角色载体载荷 (reportDeptIds = 工作汇报部门范围自选节点 id 列表; 旧载体无该键 → null 归一空表) */
    public record RoleCarrier(String base, List<String> points, List<String> reportDeptIds) {
    }

    /** 账号载体载荷 */
    public record AccountCarrier(String createdBy, List<UserLog> logs) {
    }

    @Transactional(readOnly = true)
    public RoleCarrier roleCarrier(long roleId) {
        RoleCarrier carrier = read(ROLE_OBJ, roleId, RoleCarrier.class);
        return carrier == null ? new RoleCarrier(null, List.of(), List.of()) : withDefaults(carrier);
    }

    /** 存 base + 点集 + 汇报部门范围 (role-create/update/points 路径; 调用方负责保留未变更字段) */
    @Transactional
    public void saveRoleCarrier(long roleId, String base, List<String> points, List<String> reportDeptIds) {
        write(ROLE_OBJ, roleId, new RoleCarrier(base, points == null ? List.of() : points,
                reportDeptIds == null ? List.of() : reportDeptIds));
    }

    @Transactional(readOnly = true)
    public AccountCarrier accountCarrier(long userId) {
        AccountCarrier carrier = read(ACCOUNT_OBJ, userId, AccountCarrier.class);
        return carrier == null ? new AccountCarrier(EMPTY, List.of()) : withDefaults(carrier);
    }

    /**
     * 字段 ACL 基线默认行 data 原文 (FA3 刀 2, 判定层 2 的数据源)。行缺 = null (该基线全部吃
     * 登记默认态); 解析与三态值域校验归判定域 {@code RoleView.baselineStatesOf} —— 本域出参
     * 禁 Map (ArchUnit ①), 词表非法不许静默放行的闸在解析侧。无写侧: 行只由 seed/migration
     * 维护 (设计稿 §2.3), 编辑走版本发布, FA4 的实时编辑面是角色覆盖行不是基线行。
     */
    @Transactional(readOnly = true)
    public String fieldAclBase(String base) {
        SysFieldDataEntity row = carrierMapper.selectOne(Wrappers.<SysFieldDataEntity>lambdaQuery()
                .eq(SysFieldDataEntity::getBizObject, String.format(SystemConstants.STORE_FIELD_ACL_BASE, base))
                .eq(SysFieldDataEntity::getBizId, FIELD_ACL_ROW_BIZ_ID));
        return row == null ? null : row.getData();
    }

    /**
     * 字段 ACL 角色覆盖行 data 原文 (FA4, 判定层 1 的数据源)。行缺 = null (该角色无覆盖,
     * 全落基线/登记默认); 解析与三态值域校验归判定域 {@code RoleView.fieldStatesOf} —— 本域出参
     * 禁 Map (ArchUnit ①)。role_key 为空串不查 (无角色身份没有可命中的覆盖行)。
     */
    @Transactional(readOnly = true)
    public String fieldAclOverride(String roleKey) {
        if (!OaTexts.hasText(roleKey)) {
            return null;
        }
        SysFieldDataEntity row = carrierMapper.selectOne(Wrappers.<SysFieldDataEntity>lambdaQuery()
                .eq(SysFieldDataEntity::getBizObject, String.format(SystemConstants.STORE_FIELD_ACL_OVERRIDE, roleKey))
                .eq(SysFieldDataEntity::getBizId, FIELD_ACL_ROW_BIZ_ID));
        return row == null ? null : row.getData();
    }

    /** 整角色覆盖行保存 (FA4 端点写侧, 幂等整行覆盖; 并发首写撞 uk_sys_field_data 折 SYS-0114)。
     *  data 形状 = {@code {"fields":{...}}} 现拼 (键常量与 RoleView 解析侧同源单点), 不走载荷
     *  record —— 出参禁 Map (ArchUnit ①) 连坐 record 访问器, 服务包不落 Map 载体。 */
    @Transactional
    public void saveFieldAclOverride(String roleKey, Map<String, String> fields) {
        ObjectNode node = objectMapper.createObjectNode();
        ObjectNode entries = node.putObject(PermissionConstants.FIELD_ACL_FIELDS);
        fields.forEach(entries::put);
        String bizObject = String.format(SystemConstants.STORE_FIELD_ACL_OVERRIDE, roleKey);
        DupKeyGuard.guard(() -> write(bizObject, FIELD_ACL_ROW_BIZ_ID, node), SysadminErrorCode.DUP_UKS);
    }

    /** 整角色覆盖行删除 (保存空表 = 回落基线默认, FA5「清空即回落」语义的落库侧) */
    @Transactional
    public void deleteFieldAclOverride(String roleKey) {
        carrierMapper.delete(Wrappers.<SysFieldDataEntity>lambdaQuery()
                .eq(SysFieldDataEntity::getBizObject, String.format(SystemConstants.STORE_FIELD_ACL_OVERRIDE, roleKey))
                .eq(SysFieldDataEntity::getBizId, FIELD_ACL_ROW_BIZ_ID));
    }

    /** 追加一条字段级留痕 (头插, 读侧倒序即抓包「新→旧」) */
    @Transactional
    public void appendAccountLog(long userId, UserLog entry) {
        AccountCarrier current = accountCarrier(userId);
        List<UserLog> logs = new ArrayList<>();
        logs.add(entry);
        logs.addAll(current.logs());
        write(ACCOUNT_OBJ, userId, new AccountCarrier(current.createdBy(), logs));
    }

    /** 建号时落创建人显示名 (抓包 createdBy 是昵称, 不是 id) */
    @Transactional
    public void markAccountCreator(long userId, String creatorName) {
        AccountCarrier current = accountCarrier(userId);
        write(ACCOUNT_OBJ, userId, new AccountCarrier(creatorName, current.logs()));
    }

    /** sys_oper_log 兜底审计面 (business_type: 1 新增 2 修改 4 授权; 划界: 本表=sysadmin 手工业务操作面, 全站 HTTP 写面归 common.audit sys_op_log, 收编另立) */
    @Transactional
    public void appendOperLog(String requestUrl, int businessType, String operParam) {
        SysOperLogEntity row = new SysOperLogEntity();
        row.setTitle(OPER_TITLE);
        row.setBusinessType(businessType);
        row.setRequestMethod(RequestMethod.POST.name());
        row.setRequestUrl(requestUrl);
        row.setOperId(ActorUtils.idOrNull());
        row.setOperName(operatorName());
        row.setOperParam(operParam);
        row.setStatus(0);
        operLogMapper.insert(row);
    }

    /** 当前操作人显示名 (nickname 空回退 username; 无会话 → 空串) */
    @Transactional(readOnly = true)
    public String operatorName() {
        return displayName(ActorUtils.idOrNull());
    }

    /** userId → 显示名 (nickname ?: username ?: "") */
    @Transactional(readOnly = true)
    public String displayName(Long userId) {
        if (userId == null) {
            return EMPTY;
        }
        SysUserEntity user = sysUserMapper.selectById(userId);
        if (user == null) {
            return EMPTY;
        }
        return OaTexts.firstNonBlank(user.getNickname(), OaTexts.text(user.getUsername()));
    }

    private RoleCarrier withDefaults(RoleCarrier carrier) {
        return new RoleCarrier(carrier.base(), carrier.points() == null ? List.of() : carrier.points(),
                carrier.reportDeptIds() == null ? List.of() : carrier.reportDeptIds());
    }

    private AccountCarrier withDefaults(AccountCarrier carrier) {
        return new AccountCarrier(OaTexts.text(carrier.createdBy()),
                carrier.logs() == null ? List.of() : carrier.logs());
    }

    private <T> T read(String bizObject, long bizId, Class<T> type) {
        SysFieldDataEntity row = carrierMapper.selectOne(Wrappers.<SysFieldDataEntity>lambdaQuery()
                .eq(SysFieldDataEntity::getBizObject, bizObject)
                .eq(SysFieldDataEntity::getBizId, bizId));
        if (row == null || !OaTexts.hasText(row.getData())) {
            return null;
        }
        try {
            return objectMapper.readValue(row.getData(), type);
        } catch (JsonProcessingException e) {
            log.error(SystemConstants.LOG_STORE_DESER_FAIL, bizObject, bizId, e);
            throw new IllegalStateException(SystemConstants.ERR_STORE_CORRUPT, e);
        }
    }

    private void write(String bizObject, long bizId, Object payload) {
        String json;
        try {
            json = objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(SystemConstants.ERR_STORE_SERIALIZE, e);
        }
        upsertJson(bizObject, bizId, json);
    }

    /** 按 (biz_object, biz_id) upsert 载体行, json 原文直存: 查一行, 没有就插、有就 update。
     *  包内复用口 = {@link SysFieldCarrierWriteService} (消费域跨域写窄门面, 簇D 拍板) ——
     *  逻辑删占位清理等步骤只有这一份实现, 不复制第二份。 */
    void upsertJson(String bizObject, long bizId, String json) {
        SysFieldDataEntity existing = carrierMapper.selectOne(Wrappers.<SysFieldDataEntity>lambdaQuery()
                .eq(SysFieldDataEntity::getBizObject, bizObject)
                .eq(SysFieldDataEntity::getBizId, bizId));
        if (existing == null) {
            // 逻辑删行仍占物理唯一键 (F9): 先物理删占位再插, 否则删后重配恒 DUP_UKS
            carrierMapper.deletePhysically(bizObject, bizId);
            SysFieldDataEntity row = new SysFieldDataEntity();
            row.setBizObject(bizObject);
            row.setBizId(bizId);
            row.setData(json);
            carrierMapper.insert(row);
            return;
        }
        // 只带 id+data 的净行去 update (strictUpdateFill 只填 null 字段, 复用旧行会把
        // updated_at/updated_by 原样写回 → 「追加附件」审计时间恒停首传, 2026-11-07 修)
        SysFieldDataEntity patch = new SysFieldDataEntity();
        patch.setId(existing.getId());
        patch.setData(json);
        carrierMapper.updateById(patch);
    }

    /** 按 (biz_object, biz_id) 物理删载体行 (包内复用口 = SysFieldCarrierWriteService) */
    void deleteCarrier(String bizObject, long bizId) {
        carrierMapper.deletePhysically(bizObject, bizId);
    }
}
