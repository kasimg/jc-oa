/**
 * HTTP 薄封装：与 web 同一契约——统一信封 {code,message,data}，业务失败 HTTP 200 + code!=="OK"；
 * 会话走 cookie（App 原生网络层自动携带），401 单点出口交给 App.vue 注册的处理器。
 */
interface ApiEnvelope<T> {
  code: string;
  message: string;
  data: T;
}

/**
 * 后端基址：
 * - H5：空基址（同源相对路径）。业务 path 自带 `/api` 前缀（如 /api/auth/login），请求原样
 *   落在 dev server 上，由 vite 的 server.proxy 转发到后端 —— 服务端按定稿不开 CORS，直连
 *   绝对地址会跨域失败。注意此处不能再加 `/api`，否则会拼成 /api/api/... 双前缀；
 * - App 端/小程序：无 dev server 可代理，走绝对地址（真机联调由 .env.development.local
 *   覆盖为 dev 机 LAN 地址）。
 */
const ABSOLUTE_BASE_URL: string = import.meta.env.VITE_API_BASE ?? "http://localhost:8083";
let BASE_URL: string = ABSOLUTE_BASE_URL;
// #ifdef H5
BASE_URL = "";
// #endif

/** 供「我的」页展示当前接口地址（视图层不直连 api 模块，经 data/session 转出）。 */
export function apiBaseUrl(): string {
  // H5 走同源代理时基址为空，展示后端真实地址便于定位。
  return BASE_URL || ABSOLUTE_BASE_URL;
}

let unauthorizedHandler: (() => void) | null = null;

export function setUnauthorizedHandler(handler: () => void): void {
  unauthorizedHandler = handler;
}

export function apiGet<T>(path: string): Promise<T> {
  return request<T>(path, "GET");
}

export function apiPost<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, "POST", body);
}

export function apiPatch<T>(path: string, body?: unknown): Promise<T> {
  return request<T>(path, "PATCH", body);
}

function request<T>(path: string, method: "GET" | "POST" | "PATCH", body?: unknown): Promise<T> {
  return new Promise((resolve, reject) => {
    uni.request({
      url: `${BASE_URL}${path}`,
      // @dcloudio/types 的 method 联合类型没收录 PATCH（H5/原生运行时实际支持），此处收敛类型而非改协议。
      method: method as "GET" | "POST",
      data: body as Record<string, unknown> | undefined,
      header: { "Content-Type": "application/json" },
      success: (res) => {
        if (res.statusCode === 401) {
          unauthorizedHandler?.();
          reject(new Error("登录已过期"));
          return;
        }
        if (res.statusCode < 200 || res.statusCode >= 300) {
          reject(new Error(`请求失败（HTTP ${res.statusCode}）`));
          return;
        }
        const envelope = res.data as ApiEnvelope<T>;
        if (envelope.code !== "OK") {
          reject(new Error(envelope.message !== "" ? envelope.message : "请求失败"));
          return;
        }
        resolve(envelope.data);
      },
      fail: (err) => {
        reject(new Error(err.errMsg !== "" ? err.errMsg : "网络异常"));
      },
    });
  });
}
