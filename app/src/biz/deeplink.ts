/** 深链映射纯函数：站内信 link（web 路由）与推送 payload.link（app 路由）统一收口。 */

const WEB_TO_APP: Record<string, string> = {
  "/settle": "/pages/settles/settles",
  "/portal/settle": "/pages/bills/bills",
  "/approval": "/pages/approvals/approvals",
  "/todo": "/pages/todo/todo",
  "/messages": "/pages/messages/message",
  "/": "/pages/workbench/workbench",
  // 员工自助（站内信/推送 link 落点；web 无入口的不登记——密码页网页端无路由，映射不到按原逻辑提示去网页端）
  "/attendance/leave": "/pages/leave/leave",
  "/my-attendance": "/pages/attendance/attendance",
  "/payslip": "/pages/payslips/payslips",
  "/my-payslip": "/pages/payslips/payslips",
  "/assets": "/pages/assets/assets",
  "/kbfiles": "/pages/docs/docs",
};

/** 带单号的 web 链接直达 app 详情页（server V171 起站内信 jump_url 渲染单号；详情页参数名 = id）。
 *  idKey = 单号在链接上的参数名：申请用 id、结算单用 billId（同一 web 页 /settle 两种单都挂）；
 *  审批 web 详情走抽屉非路由（msg 路由种子 jump = /approval 列表页无参），带 id 的形态留给
 *  渲染单号的 jump_url，参数名与 app 详情页一致取 id。 */
const WEB_DETAIL_TO_APP: { web: string; idKey: string; target: string }[] = [
  { web: "/settle", idKey: "id", target: "/pages/settle-detail/settle-detail" },
  { web: "/settle", idKey: "billId", target: "/pages/bill-detail/bill-detail" },
  { web: "/portal/settle", idKey: "billId", target: "/pages/bill-detail/bill-detail" },
  { web: "/approval", idKey: "id", target: "/pages/approval-detail/approval-detail" },
];

export const TAB_PAGES = [
  "/pages/todo/todo",
  "/pages/message/message",
  "/pages/workbench/workbench",
  "/pages/mine/mine",
];

/** 取 query 串里指定参数值（手写解析：app 端 JS 核没有稳定的 URLSearchParams）。 */
function queryParam(query: string, key: string): string {
  for (const pair of query.split("&")) {
    const eq = pair.indexOf("=");
    if (eq <= 0) continue;
    if (pair.slice(0, eq) === key) return decodeURIComponent(pair.slice(eq + 1));
  }
  return "";
}

/** link → app 可跳的路由；映射不到给空串（调用方提示「请在网页端查看」）。
 *  带单号的链接转详情页；老链接（无单号）与 web 专属参数照旧落列表页。 */
export function appRouteOf(link: string): string {
  const qIdx = link.indexOf("?");
  const clean = (qIdx < 0 ? link : link.slice(0, qIdx)).trim();
  if (clean === "") return "";
  if (clean.startsWith("/pages/")) return link;
  if (qIdx >= 0) {
    const query = link.slice(qIdx + 1);
    for (const rule of WEB_DETAIL_TO_APP) {
      if (rule.web !== clean) continue;
      const code = queryParam(query, rule.idKey);
      if (code !== "") return `${rule.target}?id=${encodeURIComponent(code)}`;
    }
  }
  return WEB_TO_APP[clean] ?? "";
}

/** 推送 payload 可能是对象也可能是 JSON 串（厂商通道序列化差异），统一解出 link。 */
export function linkOfPayload(payload: unknown): string {
  if (payload == null) return "";
  let raw: unknown = payload;
  if (typeof raw === "string") {
    try {
      raw = JSON.parse(raw) as unknown;
    } catch {
      return "";
    }
  }
  if (typeof raw !== "object") return "";
  const link = (raw as Record<string, unknown>)["link"];
  return typeof link === "string" ? link : "";
}
