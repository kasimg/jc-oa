import { defineStore } from "pinia";

import { apiGet, apiPost } from "@/api/http";
import { nextFreeDictCode } from "@/biz/dictcode";
import { EP } from "@/data/endpoints";

/** 字典 code 单源（红线 C1）：视图禁散字符串字面量，一律引这里（acceptance_stage/data_type 写错教训）。 */
export const DICT_CODES = {
  industry: "industry",
  acceptStage: "acceptStage",
  tagProject: "tag_project",
  dataType: "dataType",
  unit: "unit",
  payer: "payer",
  /** 假种字典读键登记：attendance 域本表字典（不走 /api/DICT），假种名以 GET /api/attendance/leave-types 为单源。 */
  attendanceLeaveTypes: "attendanceLeaveTypes",
} as const;

interface DictLabel {
  label?: string;
  t?: string;
  v?: string;
}

function asLabels(v: unknown): string[] {
  if (!Array.isArray(v)) return [];
  return v
    .map((item) => {
      if (typeof item === "string") return item.trim();
      if (typeof item === "object" && item !== null) {
        // 对象行 {t,v}（带标识码的字典）与 {label} 两形态都吃（serialize 单口见 server DictService）
        const o = item as DictLabel;
        const label = o.t ?? o.label;
        return typeof label === "string" ? label.trim() : "";
      }
      return "";
    })
    .filter((s) => s !== "");
}

function asCodes(v: unknown): string[] {
  if (!Array.isArray(v)) return [];
  return v
    .map((item) => {
      if (typeof item === "object" && item !== null && typeof (item as DictLabel).v === "string") {
        return ((item as DictLabel).v ?? "").trim();
      }
      return "";
    })
    .filter((s) => s !== "");
}

/** 字典值域（GET /api/DICT 的 rows 是 code→值域映射）：行业/数据类型/单位/验收环节/项目标签。
 *  复合键（tagVals 等非数组值）解析不出标签就忽略，缺码回落空数组由视图兜「无选项」。 */
export const useDictStore = defineStore("dict", {
  state: () => ({
    values: {} as Record<string, string[]>,
    codes: {} as Record<string, string[]>,
    loaded: false,
  }),
  actions: {
    async fetch(force = false): Promise<void> {
      if (this.loaded && !force) return;
      const d = await apiGet<{ rows?: Record<string, unknown> | null }>(EP.dict.rows);
      if (d.rows) {
        const out: Record<string, string[]> = {};
        const outCodes: Record<string, string[]> = {};
        for (const [code, v] of Object.entries(d.rows)) {
          const labels = asLabels(v);
          if (labels.length > 0) out[code] = labels;
          const codes = asCodes(v);
          if (codes.length > 0) outCodes[code] = codes;
        }
        this.values = out;
        this.codes = outCodes;
      }
      this.loaded = true;
    },
    labels(code: string): string[] {
      return this.values[code] ?? [];
    },
    /** 快捷添加（与 web DictQuickAdd 同语义）：查重客户端做，标识码留空自动取两位号，
     *  取满发空串（服务端 plain/tag 轨允许空标识；app 无手填标识输入，不为取满死路）。成功后重拉字典。 */
    async appendDict(code: string, label: string): Promise<string> {
      const name = label.trim();
      if (name === "") throw new Error("名称不能为空");
      if ((this.values[code] ?? []).some((l) => l === name)) throw new Error(`名称「${name}」已经存在`);
      const ident = nextFreeDictCode(this.codes[code] ?? []) ?? "";
      await apiPost(EP.dict.append, { code, label: name, ident });
      await this.fetch(true);
      return name;
    },
  },
});
