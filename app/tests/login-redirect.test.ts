import { readFileSync } from "node:fs";
import { join } from "node:path";

import { describe, expect, it } from "vitest";

import { TAB_PAGES } from "@/biz/deeplink";
import { APP_PAGES, LOGIN_PAGE, REDIRECT_KEY, loginUrlFor, redirectTargetOf } from "@/biz/loginRedirect";

// 登录回跳（2026-11-07 待拍板清账 B6b）：401 带当前页路径与参数进登录页，登录成功回原页；
// 目标只认 pages.json 登记页（镜像常量与 pages.json 逐项对账），tabBar 页 switchTab 不带参数。

const read = (rel: string): string => readFileSync(join(process.cwd(), rel), "utf8");

interface PagesJson {
  pages: { path: string }[];
  tabBar: { list: { pagePath: string }[] };
}
const pagesJson = JSON.parse(read("src/pages.json")) as PagesJson;

/** 从登录页地址里取出 redirect 参数原文（未解码，模拟 uni 端 onLoad 不解码的形态） */
function rawRedirectOf(loginUrl: string): string {
  const q = loginUrl.slice(loginUrl.indexOf("?") + 1);
  const pair = q.split("&").find((p) => p.startsWith(`${REDIRECT_KEY}=`)) ?? "";
  return pair.slice(REDIRECT_KEY.length + 1);
}

describe("回跳白名单 = pages.json 登记（双源对账）", () => {
  it("APP_PAGES 与 pages.json pages[].path 逐项一致（新增页面两处同改）", () => {
    expect(APP_PAGES).toEqual(pagesJson.pages.map((p) => `/${p.path}`));
  });

  it("TAB_PAGES 与 pages.json tabBar 逐项一致（switchTab 判据）", () => {
    expect(TAB_PAGES).toEqual(pagesJson.tabBar.list.map((t) => `/${t.pagePath}`));
  });
});

describe("loginUrlFor：401 出口带当前页", () => {
  it("详情页路径 + 参数逐个编码进 redirect", () => {
    const url = loginUrlFor("pages/project-detail/project-detail", { id: "P-2026-001" });
    expect(url).toBe(`${LOGIN_PAGE}?${REDIRECT_KEY}=${encodeURIComponent("/pages/project-detail/project-detail?id=P-2026-001")}`);
  });

  it("参数值里的特殊字符先单独编码，空值丢弃", () => {
    const url = loginUrlFor("pages/daily-form/daily-form", { id: "a&b=c", date: "2026-11-07", empty: "", none: undefined });
    const target = decodeURIComponent(rawRedirectOf(url));
    expect(target).toBe("/pages/daily-form/daily-form?id=a%26b%3Dc&date=2026-11-07");
  });

  it("无当前页 / 当前就是登录页 / 未登记页 → 裸登录页（不嵌套 redirect）", () => {
    expect(loginUrlFor(undefined, undefined)).toBe(LOGIN_PAGE);
    expect(loginUrlFor("", {})).toBe(LOGIN_PAGE);
    expect(loginUrlFor("pages/login/login", { [REDIRECT_KEY]: "%2Fpages%2Ftodo%2Ftodo" })).toBe(LOGIN_PAGE);
    expect(loginUrlFor("pages/not-exist/not-exist", { id: "1" })).toBe(LOGIN_PAGE);
  });
});

describe("redirectTargetOf：登录页认回跳目标", () => {
  const url = loginUrlFor("pages/settle-detail/settle-detail", { id: "SA-2603-001" });

  it("uni 端 onLoad 未解码 / 已解码两种形态都还原成同一目标（已解码的不重复解）", () => {
    const expected = { url: "/pages/settle-detail/settle-detail?id=SA-2603-001", tab: false };
    expect(redirectTargetOf(rawRedirectOf(url))).toEqual(expected);
    expect(redirectTargetOf(decodeURIComponent(rawRedirectOf(url)))).toEqual(expected);
    // 已解码形态里参数值的 %26 原样保留（再解一次会变成 & 把参数拆碎）
    expect(redirectTargetOf("/pages/settle-detail/settle-detail?id=a%26b")?.url).toBe("/pages/settle-detail/settle-detail?id=a%26b");
  });

  it("tabBar 页：只给路径（switchTab 不收参数）", () => {
    expect(redirectTargetOf("/pages/message/message?from=push")).toEqual({ url: "/pages/message/message", tab: true });
    expect(redirectTargetOf(encodeURIComponent("/pages/workbench/workbench"))).toEqual({ url: "/pages/workbench/workbench", tab: true });
  });

  it("未登记页 / 外部地址 / 登录页自身 / 畸形编码 / 非字符串 → null（照旧落待办）", () => {
    for (const bad of ["/pages/evil/evil", "https://evil.example", "//evil.example", "/pages/login/login",
      "/pages/login/login?redirect=x", "pages/todo/todo", "%E0%A4%A", ""]) {
      expect(redirectTargetOf(bad), bad).toBeNull();
    }
    for (const bad of [undefined, null, 42, ["/pages/todo/todo"]]) {
      expect(redirectTargetOf(bad)).toBeNull();
    }
  });
});

describe("接线（源钉）", () => {
  const app = read("src/App.vue");
  const login = read("src/pages/login/login.vue");

  it("401 出口：reLaunch 前取栈末页，路径与参数交给 loginUrlFor", () => {
    expect(app).toContain("const current = pages[pages.length - 1];");
    expect(app).toContain("uni.reLaunch({ url: loginUrlFor(current?.route, current?.options) });");
  });

  it("登录页：onLoad 读 redirect；tab 目标 switchTab，其它目标先落待办再 navigateTo（不 reLaunch 困住人）", () => {
    expect(login).toContain("backTo.value = redirectTargetOf(query?.[REDIRECT_KEY]);");
    expect(login).toContain("uni.switchTab({ url: target.url });");
    expect(login).toContain("if (target !== null) uni.navigateTo({ url: target.url });");
    expect(login).not.toContain("uni.reLaunch");
  });
});
