import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";

const mocks = vi.hoisted(() => ({ apiGet: vi.fn(), apiPost: vi.fn() }));

vi.mock("@/api/http", () => ({
  apiGet: mocks.apiGet,
  apiPost: mocks.apiPost,
  apiBaseUrl: () => "http://api.test",
}));

import { useCustomerStore } from "@/data/customers";
import { useProjectStore } from "@/data/projects";
import { useSessionStore } from "@/data/session";

/** 按 URL 分发 GET：每条用例只声明自己关心的端点，未声明的直接炸，防静默拿到空值。 */
function serve(get: Record<string, unknown>): void {
  mocks.apiGet.mockImplementation(async (url: string) => {
    if (!(url in get)) throw new Error(`未预设的 GET ${url}`);
    return get[url];
  });
}

const custRow = { id: "C1", code: "CUS-1", name: "甲客户", short: "甲", industry: "标识", status: "启用" };
const projRow = { id: "P1", name: "甲项目", pm: "张三", state: "执行中" };

describe("账号作用域缓存（F7 换号串数据）", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    mocks.apiGet.mockReset();
    mocks.apiPost.mockReset();
  });

  it("customers：rows=null（无权限）清空上一个账号的行并标 denied", async () => {
    const store = useCustomerStore();
    serve({ "/api/customers": { rows: [custRow] } });
    await store.fetch();
    expect(store.rows).toHaveLength(1);
    expect(store.denied).toBe(false);

    serve({ "/api/customers": { rows: null } });
    await store.fetch(true);
    expect(store.rows).toEqual([]);
    expect(store.denied).toBe(true);
  });

  it("customers：rows=[]（有权限但库里没数据）不算 denied", async () => {
    const store = useCustomerStore();
    serve({ "/api/customers": { rows: [] } });
    await store.fetch();
    expect(store.rows).toEqual([]);
    expect(store.denied).toBe(false);
  });

  it("projects：rows=null 清空并标 denied，rows=[] 不算 denied", async () => {
    const store = useProjectStore();
    serve({ "/api/projects": { rows: [projRow] } });
    await store.fetch();
    expect(store.rows).toHaveLength(1);

    serve({ "/api/projects": { rows: null } });
    await store.fetch(true);
    expect(store.rows).toEqual([]);
    expect(store.denied).toBe(true);

    serve({ "/api/projects": { rows: [] } });
    await store.fetch(true);
    expect(store.rows).toEqual([]);
    expect(store.denied).toBe(false);
  });

  it("logout：清掉客户/项目行并复位 loaded（否则下个账号 fetch 直接早退）", async () => {
    const customers = useCustomerStore();
    const projects = useProjectStore();
    serve({ "/api/customers": { rows: [custRow] }, "/api/projects": { rows: [projRow] } });
    await customers.fetch();
    await projects.fetch();
    expect(customers.rows).toHaveLength(1);
    expect(projects.rows).toHaveLength(1);

    mocks.apiPost.mockResolvedValue(undefined);
    await useSessionStore().logout();

    expect(customers.rows).toEqual([]);
    expect(customers.loaded).toBe(false);
    expect(customers.denied).toBe(false);
    expect(projects.rows).toEqual([]);
    expect(projects.loaded).toBe(false);
  });

  it("login：登入前先清缓存，上一段会话的行不会挂到新账号名下", async () => {
    const customers = useCustomerStore();
    serve({ "/api/customers": { rows: [custRow] } });
    await customers.fetch();
    expect(customers.rows).toHaveLength(1);

    mocks.apiPost.mockResolvedValue({
      id: "1",
      username: "emp",
      nickname: "员工甲",
      mustChangePassword: false,
      permissions: [],
    });
    serve({ "/api/sysadmin/me": { user: { username: "emp", displayName: "员工甲" }, role: { code: "employee", name: "员工", can: [] } } });
    const session = useSessionStore();
    await session.login("emp", "pw");

    expect(session.loggedIn).toBe(true);
    expect(customers.rows).toEqual([]);
    expect(customers.loaded).toBe(false);
  });
});
