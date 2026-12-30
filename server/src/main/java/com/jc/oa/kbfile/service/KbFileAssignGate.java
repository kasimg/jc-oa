package com.jc.oa.kbfile.service;

import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.file.FileBizReadGate;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.dto.KbFileAssignView;
import com.jc.oa.kbfile.entity.KbFileEntity;
import com.jc.oa.kbfile.mapper.KbFileMapper;
import com.jc.oa.kbfile.mapper.KbFileOrgRefMapper;
import com.jc.oa.kbfile.mapper.KbFileSysRefMapper;
import com.jc.oa.kbfile.mapping.KbFileMapping;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 公司资料下载分配闸 (任务计划 2026-12-15; 2026-12-22 规章制度权限改造): 实现 common SPI
 * {@link FileBizReadGate}, FileController download/preview 的 kbfile 分支委托本闸 (两端口同闸)。
 *
 * <p>判定序: 先查树文件锁闸 (盲审 P1: kb_dir_file.path→dir→所属根密码锁); 非树文件走 kb_file 闸:
 * 行查不到 (孤儿 path/上传未保存) → 维持登录即可读旧语义;
 * admin 基线 → 放行; 上传人本人 → 放行; 三维全空 (未分配) → 拒 (仅上传人/admin);
 * 已配置维度之间 AND: 部门 (含子树)、角色 (会话人直接启用角色)、员工任一维度配置即须命中,
 * 未配置维度跳过。部门含子树走祖先链反走; 无员工档/无部门 → 空集 fail-closed。</p>
 *
 * <p>读行 canDownload 展示提示由 KbFileQueryService 复用 canRead (会话上下文一次取);
 * 权威闸在本类, 前端禁自算。写侧 assign 落库在 KbFileWriteService。</p>
 */
@Component
@RequiredArgsConstructor
public class KbFileAssignGate implements FileBizReadGate {

    private final KbFileMapper mapper;
    private final KbFileOrgRefMapper orgRef;
    private final KbFileSysRefMapper sysRef;
    private final PointGate pointGate;
    private final KbDirLockService dirLock;

    @Override
    public String biz() {
        return FileConstants.BIZ_KBFILE;
    }

    @Override
    public boolean allows(String path) {
        Boolean tree = dirLock.allowTreePath(path);
        if (tree != null) {
            return tree; // 盲审 P1: 树文件锁闸权威 (不因 kb_file 影子行绕过)
        }
        String probe = OaJsonb.write(List.of(Map.of(KbFileConstants.KEY_PATH, path)));
        KbFileEntity row = mapper.selectByFilePath(probe);
        return row == null || canRead(row, context());
    }

    /** 树文件锁闸出口 (打包 zip 复用, 与 allows 同源): null = 非树文件; true/false = 树文件判定 */
    public Boolean treeGate(String path) {
        return dirLock.allowTreePath(path);
    }

    /** 会话判定上下文 (admin 短路不查组织树/角色; 祖先链含自身部门与全部祖先) */
    public ActorCtx context() {
        if (PermissionConstants.ADMIN.equals(pointGate.base())) {
            return new ActorCtx(true, null, Set.of(), Set.of());
        }
        Long userId = ActorUtils.idOrNull();
        return new ActorCtx(false, userId, ancestorsOf(userId), rolesOf(userId));
    }

    /** 单行判定 (文件闸/读列表/写回显共用; 判定序见类注释) */
    public boolean canRead(KbFileEntity row, ActorCtx ctx) {
        if (ctx.admin()) {
            return true;
        }
        if (ctx.userId() != null && ctx.userId().equals(row.getCreatedBy())) {
            return true;
        }
        KbFileAssignView assign = KbFileMapping.assign(row.getAssign());
        if (assign.deptIds().isEmpty() && assign.userIds().isEmpty()
                && assign.roleIds().isEmpty()) {
            return false;
        }
        boolean deptOk = assign.deptIds().isEmpty()
                || assign.deptIds().stream().anyMatch(ctx.ancestorDeptIds()::contains);
        boolean roleOk = assign.roleIds().isEmpty()
                || assign.roleIds().stream().anyMatch(ctx.roleIds()::contains);
        boolean userOk = assign.userIds().isEmpty()
                || (ctx.userId() != null && assign.userIds().contains(ctx.userId()));
        return deptOk && roleOk && userOk;
    }

    /** 会话人部门祖先链 (含自身); 无会话/无员工档/未挂部门 → 空集 fail-closed; visited 防脏环 */
    private Set<Long> ancestorsOf(Long userId) {
        if (userId == null) {
            return Set.of();
        }
        KbFileOrgRefMapper.EmpDeptRef emp = orgRef.empByUser(userId);
        if (emp == null || emp.departmentId() == null) {
            return Set.of();
        }
        Map<Long, Long> parents = new LinkedHashMap<>();
        for (KbFileOrgRefMapper.DeptRow row : orgRef.allDepartments()) {
            parents.put(row.id(), row.parentId() == null ? 0L : row.parentId());
        }
        Set<Long> chain = new HashSet<>();
        Long current = emp.departmentId();
        while (current != null && current != 0L && chain.add(current)) {
            current = parents.get(current);
        }
        return chain;
    }

    /** 会话人直接挂载的启用角色 id 集 (不扩父角色); 无会话 → 空集 */
    private Set<Long> rolesOf(Long userId) {
        if (userId == null) {
            return Set.of();
        }
        return new HashSet<>(sysRef.enabledRoleIdsOfUser(userId));
    }

    /** 会话判定上下文 (ancestorDeptIds = 部门祖先链; roleIds = 直接启用角色集) */
    public record ActorCtx(boolean admin, Long userId, Set<Long> ancestorDeptIds, Set<Long> roleIds) {
    }
}