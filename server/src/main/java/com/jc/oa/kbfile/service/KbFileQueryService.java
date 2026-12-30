package com.jc.oa.kbfile.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.blankToNull;
import static com.jc.oa.common.base.OaTexts.text;
import static com.jc.oa.common.base.OaTexts.trim;

import com.jc.oa.kbfile.dto.KbFileAssignOptionsView;
import com.jc.oa.kbfile.dto.KbFileRowView;
import com.jc.oa.kbfile.entity.KbFileEntity;
import com.jc.oa.kbfile.mapper.KbFileMapper;
import com.jc.oa.kbfile.mapper.KbFileOrgRefMapper;
import com.jc.oa.kbfile.mapper.KbFileSysRefMapper;
import com.jc.oa.kbfile.mapper.KbFileUserRefMapper;
import com.jc.oa.kbfile.mapping.KbFileMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 公司资料读服务 (GET /api/kbfiles 单源): 关键字 (title/note 大小写不敏感模糊) + 类目精确
 * 筛选 + 上传时间新在前 (order by id desc); 分页不设 —— 域读端点全量行出壳、前端翻页是本仓
 * 惯例。2026-12-22 规章制度权限改造: 列表默认只出可见行 (KbFileAssignGate.canRead 后端裁行),
 * 行装配带上上传人显示名与当前部门; 另出分配选项 (启用角色 + 用户直接角色映射)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class KbFileQueryService {

    private final KbFileMapper mapper;
    private final KbFileAssignGate assignGate;
    private final KbFileOrgRefMapper orgRef;
    private final KbFileUserRefMapper userRef;
    private final KbFileSysRefMapper sysRef;

    /** 可见行集: 关键字/类目可空 (空白 = 不筛); 排序恒 id desc (identity 主键单调 = 上传时间新在前) */
    public List<KbFileRowView> rows(String keyword, String cat) {
        List<KbFileEntity> all = mapper.search(blankToNull(trim(keyword)), blankToNull(trim(cat)));
        KbFileAssignGate.ActorCtx ctx = assignGate.context();
        List<KbFileEntity> visible = all.stream().filter(e -> assignGate.canRead(e, ctx)).toList();
        return views(visible, ctx);
    }

    /** 写回显装配 (save/assign/assignBatch 共用): 会话上下文一次取, 映射一次查 */
    public List<KbFileRowView> views(List<KbFileEntity> rows) {
        return views(rows, assignGate.context());
    }

    /** 分配选项: 全部启用角色 + 用户直接启用角色映射 (供前端部门收窄角色/员工候选) */
    public KbFileAssignOptionsView assignOptions() {
        List<KbFileAssignOptionsView.RoleOption> roles = sysRef.enabledRoles().stream()
                .map(r -> new KbFileAssignOptionsView.RoleOption(r.id(), text(r.name())))
                .toList();
        Map<Long, List<Long>> byUser = new LinkedHashMap<>();
        for (KbFileSysRefMapper.UserRoleRow row : sysRef.enabledUserRoles()) {
            if (row.userId() != null && row.roleId() != null) {
                byUser.computeIfAbsent(row.userId(), k -> new ArrayList<>()).add(row.roleId());
            }
        }
        List<KbFileAssignOptionsView.MemberRoles> members = byUser.entrySet().stream()
                .map(e -> new KbFileAssignOptionsView.MemberRoles(e.getKey(), e.getValue()))
                .toList();
        return new KbFileAssignOptionsView(roles, members);
    }

    /** 行装配: 逐行算 canDownload + 上传人显示名/当前部门 (映射一次查, 内存折叠) */
    private List<KbFileRowView> views(List<KbFileEntity> rows, KbFileAssignGate.ActorCtx ctx) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = userNameMap();
        Map<Long, Long> empDept = employeeDeptMap();
        Map<Long, String> deptNames = deptNameMap();
        return rows.stream().map(e -> {
            Long deptId = e.getCreatedBy() == null ? null : empDept.get(e.getCreatedBy());
            String deptName = deptId == null ? EMPTY : deptNames.getOrDefault(deptId, EMPTY);
            String createdByName = e.getCreatedBy() == null ? EMPTY
                    : names.getOrDefault(e.getCreatedBy(), EMPTY);
            return KbFileMapping.row(e, assignGate.canRead(e, ctx), createdByName,
                    deptName.isEmpty() ? null : deptId, deptName);
        }).toList();
    }

    private Map<Long, String> userNameMap() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (KbFileUserRefMapper.NameRow row : userRef.activeUserNames()) {
            if (row.userId() != null && row.name() != null) {
                out.put(row.userId(), row.name());
            }
        }
        return out;
    }

    private Map<Long, Long> employeeDeptMap() {
        Map<Long, Long> out = new LinkedHashMap<>();
        for (KbFileOrgRefMapper.EmpUserDeptRow row : orgRef.allEmployeeDepts()) {
            if (row.userId() != null && row.departmentId() != null) {
                out.put(row.userId(), row.departmentId());
            }
        }
        return out;
    }

    private Map<Long, String> deptNameMap() {
        Map<Long, String> out = new LinkedHashMap<>();
        for (KbFileOrgRefMapper.DeptRow row : orgRef.allDepartments()) {
            out.put(row.id(), text(row.name()));
        }
        return out;
    }
}