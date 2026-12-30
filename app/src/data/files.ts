import { apiBaseUrl } from "@/api/http";
import { showHint } from "@/data/feedback";
import { EP } from "@/data/endpoints";

export interface UploadFileView {
  name: string;
  size: number;
  type: string;
  path: string;
}

/** 附件上传：先传文件拿 {name,size,type,path}，再把对象塞进业务请求（bill-upload 的 files.stamps/invs）。 */
export function uploadFile(biz: string, filePath: string): Promise<UploadFileView> {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: `${apiBaseUrl()}/api/file/upload`,
      filePath,
      name: "file",
      formData: { biz },
      success: (res) => {
        if (res.statusCode < 200 || res.statusCode >= 300) {
          reject(new Error(`上传失败（HTTP ${res.statusCode}）`));
          return;
        }
        try {
          const envelope = JSON.parse(res.data) as { code?: string; message?: string; data?: UploadFileView };
          if (envelope.code !== "OK" || envelope.data == null) {
            reject(new Error(envelope.message ?? "上传失败"));
            return;
          }
          resolve(envelope.data);
        } catch {
          reject(new Error("上传响应解析失败"));
        }
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "上传失败"));
      },
    });
  });
}

/** 工作汇报附件上传 (V203)：走登录口 /api/file/upload-report (全员填报无业务点, 通用口七点闸会拦；
 *  biz 服务端固定 report 不收参 —— 照审批 upload-approval 专口先例)。 */
export function uploadReportFile(filePath: string): Promise<UploadFileView> {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: `${apiBaseUrl()}/api/file/upload-report`,
      filePath,
      name: "file",
      success: (res) => {
        if (res.statusCode < 200 || res.statusCode >= 300) {
          reject(new Error(`上传失败（HTTP ${res.statusCode}）`));
          return;
        }
        try {
          const envelope = JSON.parse(res.data) as { code?: string; message?: string; data?: UploadFileView };
          if (envelope.code !== "OK" || envelope.data == null) {
            reject(new Error(envelope.message ?? "上传失败"));
            return;
          }
          resolve(envelope.data);
        } catch {
          reject(new Error("上传响应解析失败"));
        }
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "上传失败"));
      },
    });
  });
}

/** 审批附件上传 (审批线刀2)：走登录口 /api/file/upload-approval (指派即授权, 通用口静态点闸会拦
 *  无业务点的普通员工；biz 服务端固定 approval 不收参)。回包 {name,size,type,path} 四键,
 *  发起侧经 biz/approval.toApprovalAttach 补 id/at/by 成七键附件元素随 apply 提交。 */
export function uploadApprovalFile(filePath: string): Promise<UploadFileView> {
  return new Promise((resolve, reject) => {
    uni.uploadFile({
      url: `${apiBaseUrl()}${EP.approval.uploadApproval}`,
      filePath,
      name: "file",
      success: (res) => {
        if (res.statusCode < 200 || res.statusCode >= 300) {
          reject(new Error(`上传失败（HTTP ${res.statusCode}）`));
          return;
        }
        try {
          const envelope = JSON.parse(res.data) as { code?: string; message?: string; data?: UploadFileView };
          if (envelope.code !== "OK" || envelope.data == null) {
            reject(new Error(envelope.message ?? "上传失败"));
            return;
          }
          resolve(envelope.data);
        } catch {
          reject(new Error("上传响应解析失败"));
        }
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "上传失败"));
      },
    });
  });
}

/** 附件预览：downloadFile 走原生请求带 Cookie 会话；图片进 previewImage，文档走 openDocument。 */
export function previewFile(path: string): void {
  if (path.trim() === "") {
    showHint("该附件无实体文件（演示代点档）");
    return;
  }
  uni.downloadFile({
    url: `${apiBaseUrl()}/api/file/preview?path=${encodeURIComponent(path)}`,
    success: (res) => {
      if (res.statusCode !== 200) {
        showHint("附件下载失败");
        return;
      }
      if (/\.(png|jpe?g|gif|webp|bmp)$/i.test(path)) {
        uni.previewImage({ urls: [res.tempFilePath] });
        return;
      }
      uni.openDocument({
        filePath: res.tempFilePath,
        showMenu: true,
        fail: () => showHint("当前设备无法预览该类型文件"),
      });
    },
    fail: () => showHint("附件下载失败"),
  });
}
