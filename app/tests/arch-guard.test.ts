import { readdirSync, readFileSync, statSync } from "node:fs";
import { join, relative } from "node:path";

import { describe, expect, it } from "vitest";

import * as STATE_TEXTS from "@/biz/state-texts.gen";

function walk(dir: string): string[] {
  const entries = readdirSync(dir);
  return entries.flatMap((name) => {
    const full = join(dir, name);
    if (statSync(full).isDirectory()) {
      return walk(full);
    }
    return /\.(ts|vue)$/.test(name) ? [full] : [];
  });
}

const srcDir = join(process.cwd(), "src");
const files = walk(srcDir);
const rel = (file: string) => relative(srcDir, file).replaceAll("\\", "/");
const read = (file: string) => readFileSync(file, "utf8");

describe("app 分层守卫", () => {
  it("biz 层保持纯函数：不依赖 data/api/视图层，不触 uni 全局", () => {
    const violations = files
      .filter((file) => rel(file).startsWith("biz/"))
      .filter((file) => {
        const text = read(file);
        return /from\s+["']@\/(api|data|pages|components)\//.test(text) || /\buni\./.test(text);
      });
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("视图层（pages/components）不得直连 api 层，须经 data", () => {
    const violations = files
      .filter((file) => /^(pages|components)\//.test(rel(file)))
      .filter((file) => /from\s+["']@\/api\//.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("data 层不得反向依赖视图层", () => {
    const violations = files
      .filter((file) => rel(file).startsWith("data/"))
      .filter((file) => /from\s+["']@\/(pages|components)\//.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  // —— 域边界从严刀 (2026-11-07, 仓根规则「规则从严」) ——
  // components/ 是全站公共地基, 不许起公共名装单域私货: 域专用弹窗吃多域数据
  // 先例在案 —— 域专用弹窗一律落 pages/<页>/ 私有件 (如 my-tasks/TaskDetailSheet), 公共层只留
  // 真跨页复用件。
  // 基建口径 (非域, 界定写死在此): data/feedback = 视图写反馈唯一出口 (红线 A6 同源, 全站一出口);
  // data/dict = 字典 code/标签单源 (红线 C1 同源, 视图禁散字典字面量)。其余 data 模块都是域,
  // 值和类型 import 都算违规。
  it("公共层 components 禁 import data 域模块（feedback/dict 为基建口径，见上方注释；值和类型都算）", () => {
    const INFRA = ["feedback", "dict"];
    const violations = files
      .filter((file) => rel(file).startsWith("components/"))
      .flatMap((file) =>
        [...read(file).matchAll(/from\s+["']@\/data\/([\w.-]+)["']/g)]
          .map((m) => m[1]!)
          .filter((mod) => !INFRA.includes(mod))
          .map((mod) => `${rel(file)} → data/${mod}`),
      );
    expect(
      violations,
      `公共组件 import 域 data 模块 —— 域专用件迁 pages/<页>/ 私有件 (如 my-tasks/TaskDetailSheet) 或解耦: ${violations.join(", ")}`,
    ).toEqual([]);
  });

  it("src 全域禁 console 与 debugger", () => {
    const violations = files.filter((file) => /\bconsole\.(log|debug)\b|\bdebugger\b/.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("模板禁 v-html（vue-best-practices 模板安全规则；将来有信任 HTML 需求再走 sanitize 登记白名单）", () => {
    const violations = files.filter((file) => file.endsWith(".vue")).filter((file) => /\bv-html\b/.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("原始值字面量用 shallowRef 而非 ref（vue-best-practices 响应式规则）", () => {
    const violations = files.filter((file) => /\bref\(\s*(["'][^"']*["']|\d+|true|false|null)\s*\)/.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("页面视图禁写视觉字面量：圆角/阴影/色值只能来自通用组件与令牌（语义组件单源化）", () => {
    // 提取声明值再逐 token 判定（直接写 lookahead 会被 \s* 回溯绕过）：
    // 圆角值只许 var(--oa-*) / 0 / 50%（正圆）；阴影值只许 var(--oa-*)；色值字面量一律不放行。
    const radiusOkToken = /^(var\(--[a-z0-9-]+\)|0|50%)$/;
    const shadowOk = /^(var\(--[a-z0-9-]+\))( var\(--[a-z0-9-]+\))*$/;
    const hexColor = /#[0-9a-fA-F]{3,8}\b/;
    const valuesOf = (text: string, prop: string): string[] => {
      const out: string[] = [];
      const re = new RegExp(`${prop}\\s*:\\s*([^;}]+)`, "g");
      let m: RegExpExecArray | null;
      while ((m = re.exec(text)) !== null) out.push(m[1]!.trim());
      return out;
    };
    const violations = files
      .filter((file) => rel(file).startsWith("pages/") && file.endsWith(".vue"))
      .filter((file) => {
        const text = read(file);
        const radiusBad = valuesOf(text, "border-radius").some((v) =>
          v.split(/\s+/).some((tok) => !radiusOkToken.test(tok)),
        );
        const shadowBad = valuesOf(text, "box-shadow").some((v) => !shadowOk.test(v));
        return radiusBad || shadowBad || hexColor.test(text);
      });
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("wd-select-picker 的 columns 必须是 {label,value} 形状（红线 B1：裸字符串让全选项变 undefined——选项无文字/点一下全选/回显空三连病根）", () => {
    // 文本级判定：喂法要么走 toOptions 映射，要么内联 { label: ... } 对象映射（value 语义不同时允许内联）。
    // 下条单源断言落地后本条实扫面只剩 OaPicker 自体；页面经 OaPicker 的喂法形状由其 columns: Option[] 类型经 typecheck 机拦。
    const violations = files
      .filter((file) => file.endsWith(".vue"))
      .filter((file) => read(file).includes("<wd-select-picker"))
      .filter((file) => {
        const text = read(file);
        return !text.includes("toOptions(") && !/label\s*:/.test(text);
      });
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("选择器单源收口：src 内裸 wd-select-picker 只许 OaPicker 包装件自体，页面与其他组件一律 OaPicker（红线 B1）", () => {
    const WRAPPER = "components/OaPicker.vue";
    // 孤儿自检：包装件不再包 wd-select-picker 时本断言单源口径失效，须同步改
    expect(read(join(srcDir, WRAPPER)), `${WRAPPER} 已不再包装 wd-select-picker`).toContain("<wd-select-picker");
    const violations = files
      .filter((file) => file.endsWith(".vue") && rel(file) !== WRAPPER)
      .filter((file) => read(file).includes("<wd-select-picker"));
    expect(violations, `裸用 wd-select-picker，改走 OaPicker：${violations.map(rel).join(", ")}`).toEqual([]);
  });

  it("提示单源收口：uni.showToast 只许 data/feedback.ts 自体，写动作 submitWithToast、普通提示 showHint、失败提示 showFailure（红线 A6）", () => {
    const FACADE = "data/feedback.ts";
    // 孤儿自检：门面不再调 uni.showToast 时本断言单源口径失效，须同步改
    expect(read(join(srcDir, FACADE)), `${FACADE} 已不再调 uni.showToast`).toContain("uni.showToast");
    const violations = files.filter((file) => rel(file) !== FACADE).filter((file) => read(file).includes("uni.showToast"));
    expect(violations, `直连 uni.showToast，改走 data/feedback.ts 出口：${violations.map(rel).join(", ")}`).toEqual([]);
  });

  it("页面字典 code 禁散字符串字面量，一律走 DICT_CODES 单源（红线 C1：acceptance_stage/data_type 写错教训）", () => {
    const violations = files
      .filter((file) => rel(file).startsWith("pages/"))
      .filter((file) => /\.labels\(\s*["']/.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  // —— 审批发起单源化（2026-11-16 刀）：审批类型码/名一律吃服务端 customtype 行投影 ——
  // 发起下拉 ≡ 流程列表（改名即时生效）；前端留码表 = 改名不同步、清单凭空多行（公出旧病）。
  describe("审批类型单源：码表与名称镜像不入 app（前端零审批类型字面量）", () => {
    it("内置码表退役：src 全域不出现 FORM_TYPE_OPTIONS（回潮即红）", () => {
      const violations = files.filter((file) => read(file).includes("FORM_TYPE_OPTIONS")).map(rel);
      expect(
        violations,
        `审批类型码表回潮：发起清单/名称只认服务端 customtype 行（launchable/endRequired）：${violations.join(", ")}`,
      ).toEqual([]);
    });

    it("审批类型名不入 src 字面量（名称单源 = 模板行 name，含停发/停用行供历史回显）", () => {
      // 19 个组件预设行 + 域预设（报销）的行名；模板文案/注释无论述不受影响（只扫引号包裹的完整字面量）
      const NAMES = [
        "录用", "转正申请", "离职申请", "调岗", "请假", "外出", "出差", "加班", "打卡补卡", "调班", "销假",
        "物品领用", "资产租借", "资产归还", "物品维修", "资产报废",
        "入职定薪", "薪资调整", "薪资发放", "报销",
      ];
      const re = new RegExp(`["'\`](${NAMES.join("|")})["'\`]`);
      // 守卫自检：正则可命中手抄名、不误伤散文/更长的词（如「请填写请假小时数」）
      expect(re.test('{ code: 11, label: "出差" }')).toBe(true);
      expect(re.test('throw new Error("请填写请假小时数")')).toBe(false);
      const violations = files.filter((file) => re.test(read(file))).map(rel);
      expect(
        violations,
        `审批类型名手抄回潮：型名只出服务端 customtype 行 name（改名单源）：${violations.join(", ")}`,
      ).toEqual([]);
    });
  });

  it("页面弹窗收口：禁 uni.showModal 与裸 wd-popup，一律 OaDialog/OaSheet（红线 B3）", () => {
    const violations = files
      .filter((file) => rel(file).startsWith("pages/") && file.endsWith(".vue"))
      .filter((file) => /uni\.showModal|<wd-popup/.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("页面按钮收口：禁裸 wd-button，一律 BizButton 变体（红线 B4）", () => {
    const violations = files
      .filter((file) => rel(file).startsWith("pages/") && file.endsWith(".vue"))
      .filter((file) => read(file).includes("<wd-button"));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  // —— 红线 B5/B6/B7（2026-10-28 交互统一刀）——

  /** pages.json 驱动：登记清单里的页面必须真实注册（页面删了清单必须同步减），防清单腐化。 */
  const registeredPages = new Set(
    [...read(join(process.cwd(), "src", "pages.json")).matchAll(/"path"\s*:\s*"([^"]+)"/g)].map((m) => m[1]!),
  );
  const LIST_PAGES = [
    "pages/todo/todo",
    "pages/customers/customers",
    "pages/projects/projects",
    "pages/settles/settles",
    "pages/bills/bills",
    "pages/message/message",
    "pages/urges/urges",
  ];
  const FILTERED_PAGES = LIST_PAGES.filter((p) => !p.startsWith("pages/message") && !p.startsWith("pages/urges"));

  it("列表页收口：登记清单逐页断言 ListScreen 骨架，页面须在 pages.json 注册（红线 B5）", () => {
    const ghosts = LIST_PAGES.filter((p) => !registeredPages.has(p));
    expect(ghosts, `清单页已不在 pages.json，请同步缩减清单: ${ghosts.join(", ")}`).toEqual([]);
    const violations = LIST_PAGES.filter((p) => !read(join(srcDir, `${p}.vue`)).includes("ListScreen"));
    expect(violations, violations.join(", ")).toEqual([]);
  });

  it("筛选条收口：带筛选的列表页筛选一律经 ListScreen/FilterChips 单源，禁横滑筛选回潮（红线 B6）", () => {
    const ghosts = FILTERED_PAGES.filter((p) => !registeredPages.has(p));
    expect(ghosts, `清单页已不在 pages.json，请同步缩减清单: ${ghosts.join(", ")}`).toEqual([]);
    // options 经骨架 filters prop 喂入（ListScreen 内部渲染 FilterChips）或页面直接用 FilterChips（第二排筛选）都算合规。
    const offSource = FILTERED_PAGES.filter(
      (p) => !/ListScreen|FilterChips/.test(read(join(srcDir, `${p}.vue`))),
    );
    expect(offSource, `筛选未走 FilterChips 单源: ${offSource.join(", ")}`).toEqual([]);
    const horizontal = LIST_PAGES.filter((p) => read(join(srcDir, `${p}.vue`)).includes("scroll-x"));
    expect(horizontal, `列表页出现横滑筛选（旧 FilterChips 模式回潮）: ${horizontal.join(", ")}`).toEqual([]);
  });

  it("搜索/悬浮钮直用收口：页面禁裸 wd-search（走 SearchBar）与 wd-fab（走 BizFab）（红线 B6/B7）", () => {
    const violations = files
      .filter((file) => rel(file).startsWith("pages/") && file.endsWith(".vue"))
      .filter((file) => /<wd-search|<wd-fab/.test(read(file)));
    expect(violations, violations.map(rel).join(", ")).toEqual([]);
  });

  it("悬浮定位收口：src 内 position:fixed 只许豁免清单（组件单源+表单底条），豁免只减不增+孤儿自检（红线 B7）", () => {
    const FIXED_EXEMPT = [
      "components/BizFab.vue",
      "pages/customer-edit/customer-edit.vue",
      "pages/project-form/project-form.vue",
      "pages/settle-apply-form/settle-apply-form.vue",
      "pages/daily-form/daily-form.vue",
      "pages/work-report-form/work-report-form.vue", // 工作汇报表单底条 (V203, 2026-11-03)
      "pages/base-daily/base-daily.vue", // 任务日报表单底条 (V219, 2026-11-06)
      "pages/approval-apply-form/approval-apply-form.vue", // 发起审批表单底条 (审批线刀2 切片2, 2026-11-15)
      "pages/checkin/checkin.vue", // 打卡结果全屏浮层（企微式沉浸结果页, 2026-10-30 联动刀拍板 Q8）
    ];
    const withFixed = files
      .filter((file) => /position:\s*fixed/.test(read(file)))
      .map(rel);
    const ghosts = FIXED_EXEMPT.filter((p) => !withFixed.includes(p));
    expect(ghosts, `豁免条目已无 fixed 定位，请同步缩减清单: ${ghosts.join(", ")}`).toEqual([]);
    const violations = withFixed.filter((p) => !FIXED_EXEMPT.includes(p));
    expect(violations, `新增 fixed 定位须先议进豁免清单（表单底条或通用组件）: ${violations.join(", ")}`).toEqual([]);
  });

  // —— 红线 B8（2026-10-29 列表卡全局统一刀）——

  /** 卡片观感令牌豁免清单（文件级，只减不增）：全为非列表卡面——表单容器/详情区块/宫格/hero/弹窗/悬浮钮。
   *  单选等表单控件不在射程；新页面想画卡先套 BizCard，确属非列表卡面再议进本清单。 */
  const CARD_TOKEN_EXEMPT = [
    "components/OaHeroCard.vue", // hero 卡组件：主色反白底大卡，非 BizCard 场景
    "components/OaDialog.vue", // 弹窗容器圆角
    "components/OaSheet.vue", // 底部弹层壳容器圆角
    "components/BizFab.vue", // 悬浮钮阴影
    "pages/login/login.vue", // 登录表单卡
    "pages/workbench/workbench.vue", // 工作台宫格
    "pages/mine/mine.vue", // 「我的」面板
    "pages/customer-detail/customer-detail.vue", // 详情区块面板
    "pages/settle-detail/settle-detail.vue", // 详情区块面板
    "pages/bill-detail/bill-detail.vue", // 详情区块面板+警示条
    "pages/project-form/project-form.vue", // 表单容器
    "pages/customer-edit/customer-edit.vue", // 表单容器
    "pages/settle-apply-form/settle-apply-form.vue", // 表单容器
    "pages/daily-form/daily-form.vue", // 表单容器（明细行面板）
    "pages/base-daily/base-daily.vue", // 任务日报表单容器 (V219, 2026-11-06)
    "pages/work-report-form/work-report-form.vue", // 工作汇报表单容器/周期卡 (V203, 2026-11-03)
    "pages/approval-apply-form/approval-apply-form.vue", // 发起审批表单容器 (审批线刀2 切片2, 2026-11-15)
    "pages/approval-apply-form/ApprovalCtrlFields.vue", // 发起审批动态控件区（说明块/明细行卡, 审批线刀2 切片2）
    "pages/project-detail/project-detail.vue", // tab 面板容器圆角（列表卡已 BizCard 化）
    "pages/checkin/checkin.vue", // 打卡 hero 负边距浮层面板 + 结果浮层卡（地图叠层, 2026-10-30 联动刀）
  ];

  it("列表卡收口：登记页面（七列表页+项目详情）展示列表一律 BizCard，页面须在 pages.json 注册（红线 B8）", () => {
    const CARD_PAGES = [...LIST_PAGES, "pages/project-detail/project-detail"];
    const ghosts = CARD_PAGES.filter((p) => !registeredPages.has(p));
    expect(ghosts, `清单页已不在 pages.json，请同步缩减清单: ${ghosts.join(", ")}`).toEqual([]);
    const violations = CARD_PAGES.filter((p) => !read(join(srcDir, `${p}.vue`)).includes("<BizCard"));
    expect(violations, `列表页弃用 BizCard（手写卡回潮）: ${violations.join(", ")}`).toEqual([]);
  });

  it("卡片观感令牌收口：--oa-radius-card/--oa-shadow-card 只许 BizCard 定义，豁免只减不增+孤儿自检（红线 B8）", () => {
    const withToken = files.filter((file) => /--oa-(radius|shadow)-card/.test(read(file))).map(rel);
    const ghosts = CARD_TOKEN_EXEMPT.filter((p) => !withToken.includes(p));
    expect(ghosts, `豁免条目已不用卡片令牌，请同步缩减清单: ${ghosts.join(", ")}`).toEqual([]);
    const violations = withToken.filter((p) => p !== "components/BizCard.vue" && !CARD_TOKEN_EXEMPT.includes(p));
    expect(
      violations,
      `卡片观感只能出自 BizCard；页面画卡先套 BizCard，非列表卡面再议进豁免清单: ${violations.join(", ")}`,
    ).toEqual([]);
  });
});

// —— 红线 C2（2026-11-11 收编刀）：表单校验单源 = biz/validators.ts ——
// 组件内 toast 出口（showHint/submitWithToast）的首参出现校验词 = 内联校验文案回潮。
// 射程：视图层 .vue 的 script 段。data 层 throw 的后端闸镜像、模板 placeholder、失败提示
// （拍照失败等）不在射程；validators.ts 与 data/*.ts 非视图不扫。
describe("表单校验单源（红线 C2）：必填/格式/聚合报错只写 biz/validators.ts", () => {
  const INLINE_VALIDATION =
    /(showHint|submitWithToast)\(\s*(?:"[^"]*|'[^']*|`[^`]*)(?:必填|请选择|请填写|不能为空|不能早于|不能小于|请至少)[^"']*/;

  it("守卫正则自检：内联校验命中、动作回执与模板 placeholder 不命中", () => {
    expect(INLINE_VALIDATION.test('showHint("驳回意见为必填");')).toBe(true);
    expect(INLINE_VALIDATION.test('showHint(\n    "请选择供应商",\n  )')).toBe(true);
    expect(INLINE_VALIDATION.test('submitWithToast(`已向 ${pm} 发送站内催办消息`, ...)')).toBe(false);
    expect(INLINE_VALIDATION.test('placeholder="驳回意见（必填）"')).toBe(false);
    expect(INLINE_VALIDATION.test('showHint(`拍照失败：${message}`)')).toBe(false);
  });

  it("视图层 script 段禁内联校验 toast 文案（收编后零存在）", () => {
    const violations = files
      .filter((file) => /\.vue$/.test(file))
      .filter((file) => /^(pages|components)\//.test(rel(file)))
      .flatMap((file) => {
        const script = /<script[^>]*>([\s\S]*?)<\/script>/.exec(read(file))?.[1] ?? "";
        const m = INLINE_VALIDATION.exec(script);
        return m ? [`${rel(file)}: ${m[0].slice(0, 60)}`] : [];
      });
    expect(
      violations,
      `组件内联校验回潮（红线 C2）：空值校验+人话报错只写 biz/validators.ts，组件调函数拿文案再走 showHint:\n${violations.join("\n")}`,
    ).toEqual([]);
  });
});

// —— 红线 C4（2026-11-09 刀B2）：状态词单源 = 生成物 biz/state-texts.gen.ts ——
// 词面只住生成物（server state-texts.json → node web/tools/gen-state-texts.mjs 一次产 web/app 两份）。扫描口径：剥注释后，状态词出现在「当数据用」的位置即红——比较位、对象键位、类型联合位、
// 相邻词表位；动作回执（submitWithToast("已驳回")）、确认散文、按钮动词不在这些位置，天然不扫。零基线，豁免只有生成物自体。
describe("状态词单源（红线 C4）：词面只住生成物，消费方引键、直引不转手", () => {
  const GEN = "biz/state-texts.gen.ts";
  /** 词集从生成物现取（全部字符串数组导出 = 各族 *_LIST 与列表族），不手抄第二份。 */
  const words = [
    ...new Set(
      Object.values(STATE_TEXTS)
        .filter(Array.isArray)
        .flat()
        .filter((w): w is string => typeof w === "string"),
    ),
  ];
  const W = `(?:${words.map((w) => w.replace(/[.*+?^${}()|[\]\\]/g, "\\$&")).join("|")})`;
  const Q = "([\"'`])";
  const POSITIONS: [string, RegExp][] = [
    ["比较位", new RegExp(`(?:[!=]==?|\\bcase)\\s*${Q}${W}\\1`, "g")],
    ["比较位", new RegExp(`${Q}${W}\\1\\s*[!=]==?`, "g")],
    ["比较位", new RegExp(`\\.includes\\(\\s*${Q}${W}\\1`, "g")],
    ["比较位", new RegExp(`\\[[^\\[\\]]*${Q}${W}\\1[^\\[\\]]*\\]\\s*\\.includes\\(`, "g")],
    ["键位", new RegExp(`(?<=(?:^|[{,])\\s*)(["'\`]?)${W}\\1\\s*:(?!:)`, "gm")],
    ["类型联合位", new RegExp(`${Q}${W}\\1\\s*\\|(?!\\|)`, "g")],
    ["类型联合位", new RegExp(`(?<!\\|)\\|\\s*${Q}${W}\\1`, "g")],
    ["词表位", new RegExp(`${Q}${W}\\1\\s*,\\s*(["'\`])${W}\\2`, "g")],
  ];
  /** 剥注释但保留换行（报行号用）；字符串里含注释符的遮蔽可接受（自家守卫，同 web A8 口径）。 */
  const strip = (text: string) =>
    text
      .replace(/\/\*[\s\S]*?\*\/|<!--[\s\S]*?-->/g, (m) => m.replace(/[^\n]/g, ""))
      .replace(/\/\/[^\n]*/g, "");

  it("词集自检：生成物在位且词集非空（生成物缺失或改形状时本守卫不许静默放行）", () => {
    expect(files.map(rel)).toContain(GEN);
    expect(words.length).toBeGreaterThan(50);
  });

  it("src 内（除生成物）状态词不许出现在比较位 / 键位 / 类型联合位 / 词表位——改引生成物的键（APPLY_STATES.draft 式）", () => {
    const violations = files
      .filter((file) => rel(file) !== GEN)
      .flatMap((file) => {
        const text = strip(read(file));
        return POSITIONS.flatMap(([kind, re]) =>
          [...text.matchAll(re)].map(
            (m) => `${rel(file)}:${text.slice(0, m.index).split("\n").length} ${kind} ${m[0].replace(/\s+/g, " ").trim()}`,
          ),
        );
      });
    expect(
      violations,
      `状态词面手抄回潮（红线 C4）：比较引键、筛选吃 *_LIST、色表用计算键 [BILL_KEYS.pay]，类型从生成物派生:\n${violations.join("\n")}`,
    ).toEqual([]);
  });

  it("生成物绑定直引不转手：不许 export…from 生成物、import 进来再 export 或别名再导出（web 同病登记专刀在还，app 不新增）", () => {
    const violations = files
      .filter((file) => rel(file) !== GEN)
      .flatMap((file) => {
        const text = read(file);
        const hits: string[] = [];
        if (/export\s*(?:\*|\{[^}]*\})\s*from\s*["'][^"']*state-texts\.gen["']/.test(text)) hits.push("export…from 生成物");
        const names = [...text.matchAll(/import\s*\{([^}]*)\}\s*from\s*["'][^"']*state-texts\.gen["']/g)].flatMap((m) =>
          m[1]!
            .split(",")
            .map((s) => s.trim().replace(/^type\s+/, "").split(/\s+as\s+/).pop()!)
            .filter(Boolean),
        );
        for (const name of names) {
          if (new RegExp(`export\\s*\\{[^}]*\\b${name}\\b[^}]*\\}(?!\\s*from)`).test(text)) hits.push(`转出 ${name}`);
          if (new RegExp(`export\\s+const\\s+\\w+(?:\\s*:[^=]+)?\\s*=\\s*${name}(?:\\.\\w+)?\\s*;`).test(text)) hits.push(`别名再导出 ${name}`);
        }
        return hits.map((h) => `${rel(file)}: ${h}`);
      });
    expect(violations, `消费方直接 import 生成物，不建转出门面:\n${violations.join("\n")}`).toEqual([]);
  });
});
