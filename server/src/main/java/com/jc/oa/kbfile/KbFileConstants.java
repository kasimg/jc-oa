package com.jc.oa.kbfile;

/**
 * 公司资料域共享常量 (权限点 / 域读键 / 写端点)。
 * 权限树四节点 (V65, 挂行政 grp 1173): menu:kbfiles / page:kbfile /
 * act:kbfile.upload / act:kbfile.deleteAny —— 菜单与页面两键本域 Java 暂无消费方
 * (路由闸在前端), 故只常量化后端要用的两枚操作点与读键。
 */
public final class KbFileConstants {

    /** 权限点: 公司资料上传+编辑 (一把锁) */
    public static final String UPLOAD_POINT = "kbfile.upload";

    /** 权限点: 删除任意人的公司资料文件 (默认仅 admin 勾) */
    public static final String DELETE_ANY_POINT = "kbfile.deleteAny";

    /** 域读键: GET /api/kbfiles (KB3 读端点挂点, permission-policy.json readAcl 键名同源) */
    public static final String KEY_KBFILES = "kbfiles";

    /** 分配选项读键: GET /api/kbfile/assign-options (启用角色 + 用户直接角色映射) */
    public static final String KEY_ASSIGN_OPTIONS = "kbfileAssignOptions";

    /** files JSONB 坏值告警文案 (读侧退化为空数组, 不炸整站) */

    /** mapper 检索参数名 (@Param 值常量化; 签名行在注解豁免窗外, 字面量门禁按新增拦) */
    public static final String PARAM_KW = "kw";

    /** 同上: 类目精确筛选参数名 */
    public static final String PARAM_CAT = "cat";

    /** 同上: 物理删/单行定位参数名 */
    public static final String PARAM_ID = "id";

    /** 标题长度上限 (V64 列宽 title VARCHAR(200) 同源) */
    public static final int TITLE_MAX = 200;

    // ---- 下载分配 (任务计划 2026-12-15) ----

    /** assign JSONB 探针键 (KbFileItemView.path 同名; files containment 反查单源) */
    public static final String KEY_PATH = "path";

    /** mapper 参数名: path 反查探针 JSONB 原文 */
    public static final String PARAM_PROBE = "probe";

    /** mapper 参数名: 登录用户 id (组织反查 empByUser) */
    public static final String PARAM_USER_ID = "userId";

    /** zip 打包下载文件名后缀 (2026-12-16 测后改单: 多附件一包, 名 = 资料标题 + 此后缀) */
    public static final String ZIP_SUFFIX = ".zip";

    /** zip 条目重名去重模板 (stem + 序号 + ext: a.pdf → a (1).pdf) */
    public static final String ZIP_DEDUP_TEMPLATE = "%s (%d)%s";

    // ---- KB4 写端点 ----

    /** files 数组写侧序列化失败告警 (前端传来的规整形状不该失败, 发生即留痕不炸请求) */

    // ---- 公司资料树 (任务计划 2026-12-16, S1 目录树垂直打穿) ----

    /** 域读键: GET /api/kbfiletree (permission-policy.json readAcl 键名同源, denyBases=[supplier]) */
    public static final String KEY_KBFILETREE = "kbfiletree";

    /** 目录名长度上限 (V322 列宽 name VARCHAR(100) 同源) */
    public static final int DIR_NAME_MAX = 100;

    /** mapper 参数名: 子树批量 id 列表 (目录物理删 / 子树文件计数) */
    public static final String PARAM_IDS = "ids";

    /** 文件名长度上限 (V322 kb_dir_file.name VARCHAR(255) 同源, S2 文件登记校验) */
    public static final int FILE_NAME_MAX = 255;

    /** 文件 MIME 长度上限 (V322 kb_dir_file.type VARCHAR(100) 同源, 盲审补校验) */
    public static final int FILE_TYPE_MAX = 100;

    /** 树文件落盘路径前缀: 只收 kbfile 域 (跨域 path 拒, 防借 tree-file-remove 删别域文件) */
    public static final String PATH_PREFIX = "kbfile/";

    /** mapper 参数名: 按 path 查引用 (kb_dir_file 登记查重) */
    public static final String PARAM_PATH = "path";

    // ---- 根目录密码 (2026-12-17 追加需求) ----

    /** 目录密码长度下限 (用户拍板 4–20 位任意字符) */
    public static final int DIR_PWD_MIN = 4;

    /** 目录密码长度上限 */
    public static final int DIR_PWD_MAX = 20;

    /** 会话解锁态属性名 (Spring Session JDBC 自定义属性; 值 = Map<Long,String> rootId→解锁时哈希快照) */
    public static final String SESSION_UNLOCK_ATTR = "kbfiletree.unlockedRoots";

    /** mapper 参数名: 密码哈希 (updatePassword) */
    public static final String PARAM_HASH = "hash";

    /** mapper 参数名: 操作人 id (updatePassword updated_by) */
    public static final String PARAM_BY = "by";

    private KbFileConstants() {
    }
}
