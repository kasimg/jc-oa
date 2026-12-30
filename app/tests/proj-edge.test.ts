// 项目推进权限点（E1–E3）：手机 PROJ_EDGE_POINT / canAdvanceEdge 与网页、服务端 gateEdge 同构。
import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it } from "vitest";

import { canAdvanceEdge, PROJ_EDGE_POINT } from "@/biz/states";
import { useSessionStore } from "@/data/session";

describe("PROJ_EDGE_POINT 状态×点矩阵（与 gateEdge to∈{1..5} 同构）", () => {
  it("链上五态各对一条边点，终态无键", () => {
    expect(PROJ_EDGE_POINT["试标中"]).toBe("status.exec");
    expect(PROJ_EDGE_POINT["执行中"]).toBe("status.accept");
    expect(PROJ_EDGE_POINT["已验收"]).toBe("status.recon");
    expect(PROJ_EDGE_POINT["已对账"]).toBe("status.invoice");
    expect(PROJ_EDGE_POINT["已开票"]).toBe("status.paid");
    expect(PROJ_EDGE_POINT["已收款"]).toBeUndefined();
    expect(PROJ_EDGE_POINT["已终止"]).toBeUndefined();
  });

  it("五态边点矩阵逐格对号，终态持任意点都不推进", () => {
    const matrix: Array<[string, string]> = [
      ["试标中", "status.exec"],
      ["执行中", "status.accept"],
      ["已验收", "status.recon"],
      ["已对账", "status.invoice"],
      ["已开票", "status.paid"],
    ];
    for (const [state, point] of matrix) {
      expect(canAdvanceEdge(state, (pt) => pt === point)).toBe(true);
      for (const [otherState, otherPoint] of matrix) {
        if (otherState === state) continue;
        expect(canAdvanceEdge(state, (pt) => pt === otherPoint)).toBe(false);
      }
      expect(canAdvanceEdge("已收款", (pt) => pt === point)).toBe(false);
      expect(canAdvanceEdge("已终止", (pt) => pt === point)).toBe(false);
    }
    expect(canAdvanceEdge("未知状态", () => true)).toBe(false);
  });
});

describe("canAdvanceEdge 按目标态所需点显隐（E1–E3）", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
  });

  function sessionWith(can: string[]) {
    const session = useSessionStore();
    session.$patch({ loggedIn: true, can });
    return session;
  }

  it("E1 仅持 status.exec：执行中不推进，试标中推进", () => {
    const session = sessionWith(["status.exec"]);
    expect(canAdvanceEdge("执行中", session.hasPoint)).toBe(false);
    expect(canAdvanceEdge("试标中", session.hasPoint)).toBe(true);
  });

  it("E2 持 status.accept：执行中推进", () => {
    const session = sessionWith(["status.accept"]);
    expect(canAdvanceEdge("执行中", session.hasPoint)).toBe(true);
    expect(canAdvanceEdge("试标中", session.hasPoint)).toBe(false);
  });

  it("E3 持任意 status.* 点不越边判定：只持 exec 打开执行中不得推进", () => {
    for (const pt of ["status.exec", "status.recon", "status.invoice", "status.paid"]) {
      const session = sessionWith([pt]);
      expect(canAdvanceEdge("执行中", session.hasPoint)).toBe(false);
    }
  });
});
