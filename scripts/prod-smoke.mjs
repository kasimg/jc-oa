#!/usr/bin/env node
/**
 * 生产只读冒烟 —— 负向用例固化 (2026-12-17 生产发版实测发现线 · 刀 1)
 *
 * 用法: node scripts/prod-smoke.mjs
 * 连接参数: 环境变量 (OA_PROD_API_BASE / OA_PROD_ADMIN_PASSWORD) — 无缺省, 缺即拒跑。
 * 铁律: 只用管理员 + 匿名会话; 不建账号; 不碰数据库; 只发读端点与「应当被拒」的负向调用
 *   (非法页签值 / 附件 6 条 / 字典写 + 号值 / 已删端点), 被拒即不落库; 跑完零写入。
 * 输出: 「用例 | 期望 | 实际」表, 任一条不符即非零退出。
 */
const BASE = (process.env.OA_PROD_API_BASE ?? "").replace(/\/$/, "");
const PASS = process.env.OA_PROD_ADMIN_PASSWORD ?? "";
if (!BASE || !PASS) {
  console.error("缺 OA_PROD_API_BASE / OA_PROD_ADMIN_PASSWORD (环境变量) — 拒跑");
  process.exit(2);
}

async function call(method, path, { body, cookie } = {}) {
  const headers = {};
  if (body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  if (cookie) {
    headers.Cookie = cookie;
  }
  const res = await fetch(`${BASE}${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
    redirect: "manual",
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    json = null;
  }
  const setCookie = res.headers.get("set-cookie") ?? "";
  const matched = /SESSION=([^;]+)/.exec(setCookie);
  return { status: res.status, json, session: matched ? `SESSION=${matched[1]}` : "" };
}

const outcome = (res) => `${res.status} ${res.json?.code ?? "?"}`;
const rowsOf = (res) => (Array.isArray(res.json?.data?.rows) ? res.json.data.rows : null);

const login = await call("POST", "/api/auth/login", { body: { username: "admin", password: PASS } });
if (login.status !== 200 || login.json?.code !== "OK" || !login.session) {
  console.error(`管理员登录失败: ${outcome(login)} — 检查 OA_PROD_API_BASE / OA_PROD_ADMIN_PASSWORD`);
  process.exit(2);
}
const COOKIE = login.session;
const admin = { cookie: COOKIE };

const month = (() => {
  const now = new Date();
  return `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}`;
})();

const cases = [
  {
    id: "P1",
    title: "匿名读项目页签",
    expect: "401 AUTH-401",
    run: async () => outcome(await call("GET", "/api/projectTabs?tab=pm")),
  },
  {
    id: "P2",
    title: "projectTabs 缺 tab",
    expect: "200 PRJ-0066",
    run: async () => outcome(await call("GET", "/api/projectTabs", admin)),
  },
  {
    id: "P3",
    title: "projectTabs?tab=foo",
    expect: "200 PRJ-0066",
    run: async () => outcome(await call("GET", "/api/projectTabs?tab=foo", admin)),
  },
  {
    id: "P4",
    title: "projectTabs?tab=ALL (大小写不归一)",
    expect: "200 PRJ-0066",
    run: async () => outcome(await call("GET", "/api/projectTabs?tab=ALL", admin)),
  },
  {
    id: "P5",
    title: "projectTabs?tab=all 合法读",
    expect: "200 OK 且 rows 非空",
    run: async () => {
      const res = await call("GET", "/api/projectTabs?tab=all", admin);
      const rows = rowsOf(res);
      return `${outcome(res)} rows=${rows ? rows.length : "null"}`;
    },
    pass: (actual) => /^200 OK rows=([1-9]\d*)$/.test(actual),
  },
  {
    id: "P6",
    title: "已删端点 settleMonths（旧月报下线）",
    expect: "404 COMMON-0002",
    run: async () => outcome(await call("GET", "/api/settleMonths?tab=proj", admin)),
  },
  {
    id: "P10",
    title: "mySettleApplies?tab=xx",
    expect: "200 STL-0038",
    run: async () => outcome(await call("GET", "/api/mySettleApplies?tab=xx", admin)),
  },
  {
    id: "P11",
    title: "mySettleApplies 无 tab（兼容 mine）",
    expect: "200 OK",
    run: async () => outcome(await call("GET", "/api/mySettleApplies", admin)),
  },
  {
    id: "P12",
    title: "匿名调企微群刷新",
    expect: "401 AUTH-401",
    run: async () => outcome(await call("POST", "/api/wecom/groups/refresh")),
  },
  {
    id: "P13",
    title: "已删端点 wecom/cache/clear",
    expect: "404 COMMON-0002",
    run: async () => outcome(await call("POST", "/api/wecom/cache/clear", admin)),
  },
  {
    id: "P14",
    title: "企微群快照读",
    expect: "200 OK",
    run: async () => {
      const res = await call("POST", "/api/wecom/groups", admin);
      const groups = res.json?.data?.groups;
      return `${outcome(res)} groups=${Array.isArray(groups) ? groups.length : "null"}`;
    },
    pass: (actual) => /^200 OK groups=\d+$/.test(actual),
  },
  {
    id: "P15",
    title: "企微群刷新（只替换内存快照）",
    expect: "200 OK",
    run: async () => {
      const res = await call("POST", "/api/wecom/groups/refresh", admin);
      const groups = res.json?.data?.groups;
      return `${outcome(res)} groups=${Array.isArray(groups) ? groups.length : "null"}`;
    },
    pass: (actual) => /^200 OK groups=\d+$/.test(actual),
  },
  {
    id: "P16",
    title: "字典写 acceptStage 含 +",
    expect: "200 SYS-0060",
    run: async () =>
      outcome(await call("POST", "/api/system/dictSave", {
        ...admin,
        body: { code: "acceptStage", values: ["标+检"] },
      })),
  },
  {
    id: "P17",
    title: "字典追加 acceptStage 含全角 ＋",
    expect: "200 SYS-0060",
    run: async () =>
      outcome(await call("POST", "/api/system/dictAppend", {
        ...admin,
        body: { code: "acceptStage", label: "标＋检" },
      })),
  },
  {
    id: "P18",
    title: "附件超 5 个（发起申请被拒，不落库）",
    expect: "200 STL-0005",
    run: async () => {
      const tabs = await call("GET", "/api/projectTabs?tab=all", admin);
      const proj = rowsOf(tabs)?.[0]?.id;
      if (!proj) {
        return "SKIP 无项目可取夹具";
      }
      const attachments = Array.from({ length: 6 }, (_, i) => ({
        id: `smoke-${i}`,
        name: `smoke-${i}.pdf`,
        size: 1,
        type: "application/pdf",
        path: `settle/smoke-${i}.pdf`,
      }));
      const res = await call("POST", "/api/settle/create", {
        ...admin,
        body: {
          proj,
          sup: "1",
          month,
          payMonth: month,
          payer: "冒烟",
          note: "prod-smoke 负向探针（应被 STL-0005 拒，不落库）",
          asDraft: false,
          lines: [{ type: "冒烟", unit: "条", qty: 1 }],
          attachments,
        },
      });
      return outcome(res);
    },
    pass: (actual) => actual === "200 STL-0005" || actual.startsWith("SKIP"),
  },
  {
    id: "P19",
    title: "文件下载路径不存在（读闸后回 FILE-0001）",
    expect: "200 FILE-0001",
    run: async () =>
      outcome(await call("GET", "/api/file/download?path=settle/__prod_smoke_missing__.pdf", admin)),
  },
];

const results = [];
for (const item of cases) {
  let actual = "";
  try {
    actual = await item.run();
  } catch (err) {
    actual = `异常: ${err instanceof Error ? err.message : String(err)}`;
  }
  const ok = item.pass ? item.pass(actual) : actual === item.expect;
  results.push({ ...item, actual, ok });
}

const width = Math.max(...results.map((r) => r.title.length), 8);
console.log(`${"用例".padEnd(4)} | ${"检查项".padEnd(width)} | ${"期望".padEnd(14)} | 实际 | 结果`);
for (const r of results) {
  console.log(`${r.id.padEnd(4)} | ${r.title.padEnd(width)} | ${r.expect.padEnd(14)} | ${r.actual} | ${r.ok ? "✓" : "✗"}`);
}
const failed = results.filter((r) => !r.ok);
console.log(`\n共 ${results.length} 条, 通过 ${results.length - failed.length}, 失败 ${failed.length}`);
if (failed.length > 0) {
  process.exit(1);
}
