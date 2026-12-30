/**
 * 登录回跳纯函数 (2026-11-07 待拍板清账 B6b, 总板 283「登录后回到原页面」)：401 踢回登录页时带上
 * 当前页路径与参数，登录成功回到原页。biz 层禁触 uni 全局：当前页由 App.vue 取 getCurrentPages() 末页传入。
 * 目标只认 pages.json 登记过的页面（APP_PAGES 为其镜像，tests/login-redirect.test.ts 与 pages.json 逐项对账），
 * 否则照旧落待办；tabBar 页 switchTab 不收参数，只给路径。
 */
import { TAB_PAGES } from "@/biz/deeplink";

export const LOGIN_PAGE = "/pages/login/login";

/** 回跳参数名（401 出口拼地址 / 登录页 onLoad 读参同名） */
export const REDIRECT_KEY = "redirect";

/** pages.json 的 pages[].path 全集（含登录页）：新增页面两处同改，单测对账钉住 */
export const APP_PAGES = [
  "/pages/login/login",
  "/pages/todo/todo",
  "/pages/message/message",
  "/pages/workbench/workbench",
  "/pages/mine/mine",
  "/pages/customers/customers",
  "/pages/customer-edit/customer-edit",
  "/pages/customer-detail/customer-detail",
  "/pages/projects/projects",
  "/pages/project-detail/project-detail",
  "/pages/project-form/project-form",
  "/pages/daily-form/daily-form",
  "/pages/my-tasks/my-tasks",
  "/pages/base-daily/base-daily",
  "/pages/work-report-form/work-report-form",
  "/pages/settles/settles",
  "/pages/settle-detail/settle-detail",
  "/pages/settle-apply-form/settle-apply-form",
  "/pages/bills/bills",
  "/pages/bill-detail/bill-detail",
  "/pages/urges/urges",
  "/pages/checkin/checkin",
  "/pages/attendance-stats/attendance-stats",
  "/pages/approvals/approvals",
  "/pages/approval-apply-form/approval-apply-form",
  "/pages/approval-detail/approval-detail",
  "/pages/leave/leave",
  "/pages/attendance/attendance",
  "/pages/payslips/payslips",
  "/pages/assets/assets",
  "/pages/docs/docs",
  "/pages/password/password",
];

/** 回跳目标：url = 可直接交给 uni 路由的地址；tab = tabBar 页（只能 switchTab、不带参数） */
export interface RedirectTarget {
  url: string;
  tab: boolean;
}

/** 回跳得到的页面：pages.json 登记过、且不是登录页自身（回到登录页 = 原地打转） */
function isReturnable(path: string): boolean {
  return path !== LOGIN_PAGE && APP_PAGES.includes(path);
}

/**
 * 401 出口的登录页地址：当前页（route 不带前导 /）+ onLoad 参数逐个编码拼成目标，整段再编码进 redirect；
 * 无当前页 / 当前就是登录页 / 未登记页 → 裸登录页。
 */
export function loginUrlFor(route: string | undefined, options: Record<string, unknown> | undefined): string {
  const path = `/${route ?? ""}`;
  if (!isReturnable(path)) return LOGIN_PAGE;
  const query = Object.entries(options ?? {})
    .filter(([, v]) => v !== undefined && v !== null && v !== "")
    .map(([k, v]) => `${encodeURIComponent(k)}=${encodeURIComponent(String(v))}`)
    .join("&");
  const target = query === "" ? path : `${path}?${query}`;
  return `${LOGIN_PAGE}?${REDIRECT_KEY}=${encodeURIComponent(target)}`;
}

/**
 * 登录页 redirect 参数 → 回跳目标；不合格（非字符串 / 解不开 / 不是 /pages/ 下登记页 / 登录页自身）→ null。
 * uni 各端 onLoad 参数是否已解码不一：不以 / 开头才再解一次（已解过的不重复解，防把参数值里的 %26 解成 &）。
 */
export function redirectTargetOf(raw: unknown): RedirectTarget | null {
  if (typeof raw !== "string" || raw === "") return null;
  let target = raw;
  if (!target.startsWith("/")) {
    try {
      target = decodeURIComponent(target);
    } catch {
      return null;
    }
  }
  const qIdx = target.indexOf("?");
  const path = qIdx < 0 ? target : target.slice(0, qIdx);
  if (!isReturnable(path)) return null;
  const tab = TAB_PAGES.includes(path);
  return { url: tab ? path : target, tab };
}
