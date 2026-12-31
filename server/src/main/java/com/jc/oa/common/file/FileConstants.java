package com.jc.oa.common.file;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 附件域共享常量 (业务域白名单), 收编自散落字面量。
 */
public final class FileConstants {

    /** ar 域 biz 值 (收款管理发票 OCR 附件识别; 与 BIZ_POINTS 的 "ar" 键同值) */
    public static final String BIZ_AR = "ar";

    /** 业务域白名单: 参与路径首段拼接, 名单外一律 COMMON-0001 (禁把请求方字符串当目录名; 本文件单源)。
     *  KB5 (2026-10-19): +kbfile (公司资料附件), 上传按 biz 分闸见 {@link #BIZ_KBFILE};
     *  V142 (人事主档明细): +personnel (员工材料附件), 类型/大小分闸见 {@link #BIZ_PERSONNEL};
     *  V169 (flow 退役): -flow 上传桶 (历史 uploads/flow/ 附件下载走归属闸缺关联兜底, 不经此名单);
     *  本刀 (自定义审批): +approval 审批附件 (全类型通用, 上传分闸见 {@link #BIZ_APPROVAL});
     *  V173 (App 打卡): +checkin 打卡照片 (只经打卡端点落盘, 不开放通用上传口);
     *  V203 (工作汇报): +report 工作汇报附件 (照 approval 登录口先例, 见 {@link #BIZ_REPORT});
     *  V273 (需求管理): +demand 需求附件 (通用上传口, 读闸 = 域点 demand.use, 见 {@link #BIZ_DEMAND});
     *  V383 (询报价记录): +inquiry 询报价凭证附件 (通用上传口, 读闸 = 域点 inquiry.edit, 见 {@link #BIZ_INQUIRY}) */
    public static final Set<String> BIZ = Set.of("settle", "reim", BIZ_AR, "contract", "supplier", "kbfile",
            "personnel", "approval", "checkin", "report", "demand", "inquiry");

    /** kbfile 域 biz 值 (上传分闸/读闸「登录即可读」判定共用; 本域点常量走 {@link #KBFILE_UPLOAD_POINT}) */
    public static final String BIZ_KBFILE = "kbfile";

    /** kbfile 域上传点 (与 kbfile 包 KbFileConstants.UPLOAD_POINT 同值 —— common 不反向依赖业务域包,
     *  附件通道自持一份防跨域边; 改点值两处同步) */
    public static final String KBFILE_UPLOAD_POINT = "kbfile.upload";

    /** 审批附件域: 上传走 /api/file/upload-approval 登录口, 读 = 登录即可读 (2026-10-29
     *  指派即授权, 相关性闸在审批详情 APR-1060); 老点 approval.form.apply/review 已退役,
     *  sys_menu 里两行点记录清理另立刀 (TODO 总板登记) */
    public static final String BIZ_APPROVAL = "approval";

    /** 工作汇报附件域 (V203): 上传走 /api/file/upload-report 登录口 (普通员工无任何业务点,
     *  通用口七点闸会误伤填报人 —— 照 approval 专口先例), biz 服务端固定; 读 = 登录即可读
     *  (相关人 = 提交人本人与汇报对象, 相关性闸在工作汇报读键/详情, path 不带单据关联) */
    public static final String BIZ_REPORT = "report";

    /** 需求管理附件域 (V273): 上传走通用 /api/file/upload (提交/编辑/留言都在 demand.use 点闸之内);
     *  读 = 该域写点 demand.use (URL 含 12hex 随机段, 不做行级归属 —— 相关性闸在需求读键/详情)。
     *  点值与 demand 包 DemandConstants.USE_POINT 同源 —— common 不反向依赖业务域包, 附件通道
     *  自持一份防跨域边, 改点值两处同步 (双源比对见 FileBizPointParityTest)。 */
    public static final String BIZ_DEMAND = "demand";
    public static final String DEMAND_UPLOAD_POINT = "demand.use";

    /** 询报价记录附件域 (V383 ticket 03): 上传走通用 /api/file/upload (save 在 inquiry.edit 点闸内);
     *  读 = 该域写点 inquiry.edit。点值与 inquiry 包 InquiryConstants.EDIT_POINT 同源 —— common 不反向
     *  依赖业务域包, 附件通道自持一份防跨域边, 改点值两处同步 (双源比对见 FileBizPointParityTest)。 */
    public static final String BIZ_INQUIRY = "inquiry";
    public static final String INQUIRY_UPLOAD_POINT = "inquiry.edit";

    /** 供应商材料域的扩展名白名单 (乙4, Q6 定案): 仅此域设限, 清洗后 ext 比对; 其余五域行为不变 */
    public static final String BIZ_SUPPLIER = "supplier";
    public static final Set<String> SUPPLIER_UPLOAD_EXTS = Set.of("pdf", "jpg", "jpeg", "png");

    /** 人事材料附件域 (企微人事口径): 证件/学历/离职证明/照片, 单文件 ≤10MB */
    public static final String BIZ_PERSONNEL = "personnel";
    public static final Set<String> PERSONNEL_UPLOAD_EXTS =
            Set.of("jpeg", "jpg", "png", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx");
    // 人事材料单文件上限已迁 FileProps (oa.upload.personnel-max-file-mb, 2026-11 配置化刀)

    /** App 打卡照片域 (V173): 只收图片, 单文件 ≤10MB; 点值与 checkin 包 CheckinConstants.PUNCH_POINT
     *  同源 —— common 不反向依赖业务域包, 附件通道自持一份防跨域边, 改点值两处同步。
     *  上传只在 POST /api/checkin/punch 内部走 store, 通用 /api/file/upload 不接本域 (静态挂点不含本点)。 */
    public static final String BIZ_CHECKIN = "checkin";
    public static final String CHECKIN_UPLOAD_POINT = "checkin.punch.self";
    public static final Set<String> CHECKIN_UPLOAD_EXTS = Set.of("jpeg", "jpg", "png");
    // 打卡照片单文件上限已迁 FileProps (oa.upload.checkin-max-file-mb, 同上)

    /** 其余 9 域高危可执行与脚本后缀黑名单 (ADR 0023): 永远优先于白名单 (含 extra-allowed-exts) */
    public static final Set<String> DENIED_UPLOAD_EXTS = Set.of(
            "html", "htm", "xhtml", "svg",
            "js", "mjs", "cjs",
            "jsp", "jspx", "asp", "aspx", "php", "phtml",
            "sh", "bash", "bat", "cmd", "ps1",
            "exe", "dll", "msi", "com", "scr", "vbs",
            "jar", "war");

    /** 其余 9 域默认宽白名单 (ADR 0023): 常见办公文档/图片/压缩包/音视频/VI 设计源文件 */
    public static final Set<String> DEFAULT_ALLOWED_UPLOAD_EXTS = Set.of(
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "csv", "txt", "rtf", "md", "wps", "et", "dps",
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "tif", "tiff", "heic",
            "zip", "rar", "7z", "tar", "gz",
            "mp3", "wav", "m4a", "mp4", "mov", "avi",
            "ai", "psd", "eps", "cdr", "indd", "sketch", "fig", "xd",
            "dwg", "dxf", "otf", "ttf", "woff", "woff2");

    /** 六域业务写点自持 (2026-11-07 域边界从严刀, 照 KBFILE/CHECKIN 自持先例): common 不反向
     *  依赖业务域包, 附件通道自持一份防跨域边; 改点值两处同步 —— 双源校验见 FileBizPointParityTest
     *  (与各域 Constants 对应六值逐字比对, 防漂移)。 */
    public static final String SETTLE_BILL_UPLOAD_POINT = "bill.upload";
    public static final String REIM_APPLY_POINT = "reim.apply";
    public static final String AR_ENTRY_POINT = "ar.entry";
    public static final String CONTRACT_EDIT_POINT = "contract.edit";
    public static final String SUPPLIER_SELF_EDIT_POINT = "supplier.selfEdit";
    public static final String PERSONNEL_EMPLOYEE_EDIT_POINT = "personnel.employee.edit";

    /** 下载归属闸 (FX6): biz 首段 → 该域写点 (值 = 各域自持点, 与 FileController.upload
     *  挂点集机械同源)。LinkedHashMap 载体: Map.of 族 get(null) 抛 NPE, 而无前缀 path 恰以
     *  null 键走任一点兜底 (F12) */
    public static final Map<String, String> BIZ_POINTS = Collections.unmodifiableMap(new LinkedHashMap<>(Map.of(
            "settle", SETTLE_BILL_UPLOAD_POINT,
            "reim", REIM_APPLY_POINT,
            BIZ_AR, AR_ENTRY_POINT,
            "contract", CONTRACT_EDIT_POINT,
            "supplier", SUPPLIER_SELF_EDIT_POINT,
            "personnel", PERSONNEL_EMPLOYEE_EDIT_POINT,
            "checkin", CHECKIN_UPLOAD_POINT,
            BIZ_DEMAND, DEMAND_UPLOAD_POINT,
            BIZ_INQUIRY, INQUIRY_UPLOAD_POINT)));

    /** 上传/下载端点参数名 (@RequestParam) */
    public static final String PARAM_BIZ = "biz";
    public static final String PARAM_FILE = "file";
    public static final String PARAM_PATH = "path";
    /** zip 打包下载参数名: 归属行 id (2026-12-16 公司资料分配刀) */
    public static final String PARAM_ID = "id";

    /** 无原名文件的兜底显示名 (IE 连路径给 / 清洗后为空) */
    public static final String UNTITLED = "file";

    /** PDF MIME (演示件/账单扫描件固定类型) */
    public static final String MIME_PDF = "application/pdf";

    /** ZIP MIME (多附件打包下载固定类型, 2026-12-16 公司资料分配刀) */
    public static final String MIME_ZIP = "application/zip";

    /** 存储路径正则与安全替换词 (FileStore) */
    public static final String RE_STORED_PATH = "^[a-z]{2,10}/\\d{6}/[0-9a-f]{12}_[^/.]{1,100}(\\.[A-Za-z0-9]{1,8})?$";
    public static final String RE_UNSAFE = "[\\\\/:*?\"<>|\\p{Cntrl}]";
    public static final String RE_EXT = "[A-Za-z0-9]{1,8}";
    public static final String SEP_PATH = "/";

    /** 磁盘文件名 = <12hex>_<原名>; 下载名偏移 = 12hex 加下划线 */
    public static final int UUID_NAME_PREFIX_LEN = 13;
    public static final String SEP_DASH = "-";
    public static final String UNSAFE_SUB = "_";
    public static final String DOT = ".";

    /** FileStore.delete (KB4): 删除请求里形状不符/越根路径的留痕文案 (不阻断, 目标态=盘上没有) */
    public static final String LOG_DELETE_BAD_PATH = "file 删除跳过 (形状不符或越根目录): {}";
    public static final String LOG_DELETE_MISSING = "file 删除时盘上已不存在 (目标态达成): {}";
    public static final String LOG_DELETE_FAILED = "file 删除 IO 失败 (孤儿文件留盘): {}";


    private FileConstants() {
    }
}
