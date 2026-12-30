package com.jc.oa.kbfile;

import com.jc.oa.common.web.ErrorCode;
import java.util.Map;

/**
 * 公司资料域错误码 (KBF-0001~0016) —— /api/kbfile 写链 (KB4, 任务计划 2026-10-19 刀④):
 * save (新增/编辑合一) 与 delete (双语义); 0005 打包下载无实体附件 (分配刀 2026-12-15);
 * 0006~0011 公司资料树目录/文件链 (任务计划 2026-12-16, S1 目录三写 + S2 文件两写);
 * 0012~0014 S2 文件登记校验 (名超长/空数组/元数据残缺);
 * 0015~0016 盲审补: 文件路径形状/域前缀校验 + path 引用查重 (防借自己行删他人盘文件);
 * 0017~0021 根目录密码 (2026-12-17 追加: 仅根可设/密码规则/校验失败/锁态文件操作拒)。
 * HTTP 恒 200, 业务失败走 envelope code; 删除双语义都不满足不在此枚举 ——
 * 走 AUTH-403 与写闸/动态闸同形 (照 FileController.download 先例)。
 */
public enum KbFileErrorCode implements ErrorCode {

    /** KBF-0001 标题留空 */
    TITLE_EMPTY("KBF-0001", "标题不能为空"),

    /** KBF-0002 类目留空 (存字典名称, 前端下拉单选) */
    CAT_EMPTY("KBF-0002", "类目不能为空"),

    /** KBF-0003 行不存在 (编辑/删除按 id 定位不到 live 行; 白名单方向不给枚举探子回话) */
    NOT_FOUND("KBF-0003", "规章制度不存在或已删除"),

    /** KBF-0004 标题超长 (V64 列宽 200 同源) */
    TITLE_TOO_LONG("KBF-0004", "标题不能超过 {} 字"),

    /** KBF-0005 打包下载无实体附件 (2026-12-16 测后改单: 历史档只存元数据, 无件可打包) */
    NO_FILES("KBF-0005", "这份资料没有可下载的附件"),

    /** KBF-0006 目录名留空 (公司资料树 S1) */
    DIR_NAME_EMPTY("KBF-0006", "目录名称不能为空"),

    /** KBF-0007 目录名超长 (V322 列宽 100 同源) */
    DIR_NAME_TOO_LONG("KBF-0007", "目录名称不能超过 {} 字"),

    /** KBF-0008 同层重名 (库侧 uk_kb_dir_sibling 同判据, 应用层先拦为好文案) */
    DIR_DUP("KBF-0008", "同级已存在同名目录"),

    /** KBF-0009 目录不存在 (改名/删除按 id 定位不到; parentId 非法同用) */
    DIR_NOT_FOUND("KBF-0009", "目录不存在或已删除"),

    /** KBF-0010 子树内有文件拒删 (带数量, 零副作用; 空子树才连带物理删) */
    DIR_HAS_FILES("KBF-0010", "目录下还有 {} 份资料，不能删除"),

    /** KBF-0011 目录文件不存在 (S2 tree-file-remove 按 id 定位不到 live 行) */
    DIR_FILE_NOT_FOUND("KBF-0011", "文件不存在或已删除"),

    /** KBF-0012 文件名超长 (V322 kb_dir_file.name 列宽 255 同源; S2 小溢出登记) */
    FILE_NAME_TOO_LONG("KBF-0012", "文件名不能超过 {} 字"),

    /** KBF-0013 登记文件空数组 (S2 tree-file-add 没有可上传的文件; 小溢出登记) */
    NO_UPLOAD_FILES("KBF-0013", "没有可上传的文件"),

    /** KBF-0014 上传元数据残缺 (path/name 任一为空/null 元素/type 超长; S2 小溢出登记) */
    FILE_META_BAD("KBF-0014", "文件信息不完整，请重新上传"),

    /** KBF-0015 文件路径形状不合法 (须匹配 FileStore 落盘形状且首段 kbfile/; 盲审补) */
    FILE_PATH_BAD("KBF-0015", "文件路径不合法，请重新上传"),

    /** KBF-0016 path 已被其他资料引用 (kb_file/kb_dir_file live 行已有, 盲审防借行删他人文件补) */
    FILE_PATH_IN_USE("KBF-0016", "该文件已被其他资料引用，请重新上传"),

    /** KBF-0017 仅根目录可设密码 (子目录继承所属根密码; 2026-12-17 追加需求) */
    DIR_PWD_ROOT_ONLY("KBF-0017", "仅根目录可以设置密码"),

    /** KBF-0018 目录密码为空 */
    DIR_PWD_EMPTY("KBF-0018", "目录密码不能为空"),

    /** KBF-0019 目录密码长度越界 (4–20 位任意字符) */
    DIR_PWD_LENGTH("KBF-0019", "目录密码长度须为 {}–{} 位"),

    /** KBF-0020 目录密码不正确 (dir-unlock 校验失败) */
    DIR_PWD_WRONG("KBF-0020", "密码不正确"),

    /** KBF-0021 目录已设密码未解锁 (fileAdd/fileRemove 锁态拒) */
    DIR_LOCKED("KBF-0021", "该目录已设密码，解锁后才能查看或上传文件");

    /**
     * uk 约束名 → 业务码 (DupKeyGuard 撞号翻译, ExpErrorCode.DUP_UKS 同款)。
     * 应用层同层查重放行后 insert/update 撞库侧唯一 (并发窗) 折 KBF-0008 同句人话, 不冒 SYS-500。
     */
    public static final Map<String, ErrorCode> DUP_UKS =
            Map.of("uk_kb_dir_sibling", DIR_DUP);

    private final String code;
    private final String message;

    KbFileErrorCode(String code, String message) {
        this.code = code;
        this.message = message;
    }

    @Override
    public String code() {
        return code;
    }

    @Override
    public String message() {
        return message;
    }
}
