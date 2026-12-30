package com.jc.oa.kbfile.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.kbfile.KbFileConstants;
import com.jc.oa.kbfile.KbFileErrorCode;
import com.jc.oa.kbfile.dto.KbFileItemView;
import com.jc.oa.kbfile.entity.KbDirEntity;
import com.jc.oa.kbfile.entity.KbDirFileEntity;
import com.jc.oa.kbfile.mapper.KbDirFileMapper;
import com.jc.oa.kbfile.mapper.KbDirMapper;
import com.jc.oa.kbfile.mapper.KbFileMapper;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

/**
 * 公司资料树业务规则外置组件 (红线 I-24, 照 ContractSaveValidator 先例):
 * 名空/超长/同层查重/父存在/子树文件闸/文件登记校验/删文件双语义全在这里,
 * service 只留「取行 + 委托校验 + 业务动作」。
 * 失败一律抛域 ErrorCode (HTTP 恒 200 envelope); 并发窗撞库侧唯一由 DupKeyGuard 折同句。
 */
@Component
@RequiredArgsConstructor
public class KbTreeValidator {

    private final KbDirMapper dirMapper;
    private final KbDirFileMapper fileMapper;
    private final KbFileMapper kbFileMapper;
    private final PointGate gate;
    private final KbDirLockService lockService;
    private final PasswordEncoder passwordEncoder;

    /** path 落盘形状单源 (FileStore 同源正则, 盲审补: path 校验只认上传通道产物) */
    private static final Pattern PATH_SHAPE = Pattern.compile(FileConstants.RE_STORED_PATH);

    /** 目录名规整 + 必填 + 长度 (V322 列宽 100 同源); 返回 trim 后的名 */
    public String requireName(String raw) {
        String name = OaTexts.trim(raw);
        if (name.isEmpty()) {
            throw KbFileErrorCode.DIR_NAME_EMPTY.of();
        }
        if (name.length() > KbFileConstants.DIR_NAME_MAX) {
            throw KbFileErrorCode.DIR_NAME_TOO_LONG.of(KbFileConstants.DIR_NAME_MAX);
        }
        return name;
    }

    /** 目录行定位: 空 id/非数字/查无一律折 KBF-0009 (白名单方向不给枚举探子回话) */
    public KbDirEntity requireDir(String id) {
        Long parsed = OaTexts.longOr(OaTexts.blankToNull(id), null);
        if (parsed == null) {
            throw KbFileErrorCode.DIR_NOT_FOUND.of();
        }
        return KbFileErrorCode.DIR_NOT_FOUND.require(dirMapper.selectById(parsed));
    }

    /** 父目录 id: 空 = 根 (null); 非空须存在 (KBF-0009), 返回父 id */
    public Long requireParentId(String parentId) {
        String raw = OaTexts.blankToNull(parentId);
        if (raw == null) {
            return null;
        }
        return requireDir(raw).getId();
    }

    /** 同层重名预检 (改名排除自身); 判据与库侧 uk_kb_dir_sibling 同义 (parent_id + name) */
    public void requireFreeSibling(Long parentId, String name, Long exceptId) {
        LambdaQueryWrapper<KbDirEntity> q = Wrappers.<KbDirEntity>lambdaQuery()
                .eq(KbDirEntity::getName, name);
        if (parentId == null) {
            q.isNull(KbDirEntity::getParentId);
        } else {
            q.eq(KbDirEntity::getParentId, parentId);
        }
        if (exceptId != null) {
            q.ne(KbDirEntity::getId, exceptId);
        }
        if (dirMapper.selectCount(q) > 0) {
            throw KbFileErrorCode.DIR_DUP.of();
        }
    }

    /** 子树文件闸: 任一 live 文件在即拒删带数量 (KBF-0010, 零副作用); 软删行不计入 */
    public void requireNoFiles(List<Long> dirIds) {
        long count = fileMapper.countByDirIds(dirIds);
        if (count > 0) {
            throw KbFileErrorCode.DIR_HAS_FILES.of(count);
        }
    }

    /**
     * 文件登记数组规整 + 校验 (S2 tree-file-add; 盲审补 path 形状/域前缀/引用查重):
     * 空数组拒 (KBF-0013); null 元素/path/name 残缺/type 超长拒 (KBF-0014);
     * path 须匹配 FileStore 落盘形状且首段 kbfile/ (KBF-0015, 防跨域删盘);
     * path 不得已被 kb_file 或 kb_dir_file live 行引用 (KBF-0016, 防借自己行 + tree-file-remove
     * 删他人盘文件 —— 所有内部角色可从 /api/kbfiles 读到他人附件 path); name ≤255 (KBF-0012)。
     * 返回规整后的数组供造行。
     */
    public List<KbFileItemView> requireUploadFiles(List<KbFileItemView> raw) {
        if (CollectionUtils.isEmpty(raw)) {
            throw KbFileErrorCode.NO_UPLOAD_FILES.of();
        }
        if (raw.stream().anyMatch(Objects::isNull)) {
            throw KbFileErrorCode.FILE_META_BAD.of();
        }
        List<KbFileItemView> files = raw.stream().map(KbFileItemView::compact).toList();
        for (KbFileItemView f : files) {
            checkUploadFile(f);
        }
        return files;
    }

    /** 单件上传文件行校验 (path/name/type 残缺与超长 + path 可挂判) */
    private void checkUploadFile(KbFileItemView f) {
        if (!OaTexts.hasText(f.path()) || !OaTexts.hasText(f.name())
                || f.type().length() > KbFileConstants.FILE_TYPE_MAX) {
            throw KbFileErrorCode.FILE_META_BAD.of();
        }
        if (f.name().length() > KbFileConstants.FILE_NAME_MAX) {
            throw KbFileErrorCode.FILE_NAME_TOO_LONG.of(KbFileConstants.FILE_NAME_MAX);
        }
        requireAttachablePath(f.path());
    }

    /** path 形状/域前缀/引用查重 (盲审补): 只认 kbfile 域落盘形状, 且不得被其他资料行占有 */
    private void requireAttachablePath(String path) {
        if (!PATH_SHAPE.matcher(path).matches() || !path.startsWith(KbFileConstants.PATH_PREFIX)) {
            throw KbFileErrorCode.FILE_PATH_BAD.of();
        }
        String probe = OaJsonb.write(List.of(Map.of(KbFileConstants.KEY_PATH, path)));
        if (kbFileMapper.selectByFilePath(probe) != null || fileMapper.countByPath(path) > 0) {
            throw KbFileErrorCode.FILE_PATH_IN_USE.of();
        }
    }

    /** 文件行定位: 空 id/非数字/查无一律折 KBF-0011 (照 requireDir 白名单方向) */
    public KbDirFileEntity requireFile(String id) {
        Long parsed = OaTexts.longOr(OaTexts.blankToNull(id), null);
        if (parsed == null) {
            throw KbFileErrorCode.DIR_FILE_NOT_FOUND.of();
        }
        return KbFileErrorCode.DIR_FILE_NOT_FOUND.require(fileMapper.selectById(parsed));
    }

    /**
     * 删文件双语义 (照 KbFileWriteService.remove 逐字形状): 删自己的 (created_by = 当前用户)
     * 无需权限点; 否则要求 kbfile.deleteAny (PointGate.holds 动态判, admin 基线恒真内置);
     * 双语义都不满足 → AUTH-403 (与写闸/动态闸同形)。
     */
    public void requireFileDeleteAllowed(KbDirFileEntity row) {
        boolean owner = row.getCreatedBy() != null && row.getCreatedBy().equals(ActorUtils.idOrNull());
        if (!owner && !gate.holds(KbFileConstants.DELETE_ANY_POINT)) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
    }

    // ---- 根目录密码 (2026-12-17 追加) ----

    /** 仅根目录可设/改/清密码 (子目录继承所属根密码; 子目录拒 KBF-0017, admin 亦同) */
    public void requireRootDir(KbDirEntity dir) {
        if (dir.getParentId() != null) {
            throw KbFileErrorCode.DIR_PWD_ROOT_ONLY.of();
        }
    }

    /** 密码管理权限: 目录创建人 (root.createdBy = 当前用户) 或 admin (基线), 否则 AUTH-403 */
    public void requirePwdManageAllowed(KbDirEntity root) {
        boolean owner = root.getCreatedBy() != null && root.getCreatedBy().equals(ActorUtils.idOrNull());
        if (!owner && !PermissionConstants.ADMIN.equals(gate.base())) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
    }

    /** 目录密码规则 (设置/修改): 空拒 KBF-0018; 4–20 位任意字符 (用户拍板), 越界 KBF-0019; 返回原值 */
    public String requirePassword(String raw) {
        if (!OaTexts.hasText(raw)) {
            throw KbFileErrorCode.DIR_PWD_EMPTY.of();
        }
        if (raw.length() < KbFileConstants.DIR_PWD_MIN || raw.length() > KbFileConstants.DIR_PWD_MAX) {
            throw KbFileErrorCode.DIR_PWD_LENGTH.of(KbFileConstants.DIR_PWD_MIN, KbFileConstants.DIR_PWD_MAX);
        }
        return raw;
    }

    /** 目录密码校验 (dir-unlock): BCrypt 不匹配 → KBF-0020 (空/坏值同折密码不正确) */
    public void requirePasswordMatch(String raw, String hash) {
        if (!passwordEncoder.matches(OaTexts.text(raw), hash)) {
            throw KbFileErrorCode.DIR_PWD_WRONG.of();
        }
    }

    /** 写行数兜底 (改名/设清密码): 影响行数 <=0 (= 行被并发删) 折 KBF-0009 */
    public void requireAffected(int rows) {
        if (rows <= 0) {
            throw KbFileErrorCode.DIR_NOT_FOUND.of();
        }
    }

    /** 删行数兜底 (目录物理删): 实删 < 应删 (= 子树被并发删) 折 KBF-0009 */
    public void requireDeleted(int deleted, int expected) {
        if (deleted < expected) {
            throw KbFileErrorCode.DIR_NOT_FOUND.of();
        }
    }

    /** 解锁端点拒 supplier (防绕过读键 denyBases:[supplier] 经解锁回整树, AUTH-403) */
    public void requireNonSupplier() {
        if (PermissionConstants.BASE_SUPPLIER.equals(gate.base())) {
            throw CommonErrorCode.FORBIDDEN.of();
        }
    }

    /** 写链锁闸 (文件登记/删除): 当前会话对该目录所属根被锁 → KBF-0021 拒 */
    public void requireDirUnlocked(KbDirEntity dir) {
        if (lockService.lockedFor(lockService.rootOf(dir))) {
            throw KbFileErrorCode.DIR_LOCKED.of();
        }
    }
}