// verify 分流判定自测：isNonDoc 隐文件/ .agents / 文档边界；fullGateError 硬闸；金额精度门禁正反例。全过退出码 0。
import { fullGateError, isNonDoc } from "./verify.mjs";
import { scanSource } from "./lib/money-guard.mjs";

const cases = [
  ["web", "web/src/a.ts", true, "普通代码改动"],
  ["web", "web/README.md", false, "md 文档不算"],
  ["web", "web/docs/x.md", false, "子树 docs 不算"],
  ["web", "docs/x.md", false, "别域文件不算"],
  ["server", "server/.classpath", false, "作用域根隐藏文件（IDE 元数据）不算"],
  ["server", "server/.settings/org.eclipse.jdt.core.prefs", false, "作用域根隐藏目录里的文件不算"],
  ["server", "server/.agents/scripts/check-standards.sh", true, ".agents 门禁脚本仍算"],
  ["server", "server/src/main/java/A.java", true, "普通 server 代码算"],
  ["app", "app/.env.development", false, "app 根隐藏文件不算"],
];
const bad = [];
for (const [scope, file, want, why] of cases) {
  const got = isNonDoc(scope, file);
  if (got !== want) bad.push(`${why}：${file} 得 ${got} 想 ${want}`);
}
const gateCases = [
  ["full", {}, false, "full 精准化后无 env 放行"],
  ["full", { OA_FULL_RELEASE: "1" }, false, "full 有 OA_FULL_RELEASE=1 放行"],
  ["fast", {}, false, "fast 无 env 放行"],
];
for (const [mode, env, wantError, why] of gateCases) {
  const got = fullGateError(mode, env);
  if (Boolean(got) !== wantError) bad.push(`${why}：得 ${got} 想 ${wantError ? "非 null" : "null"}`);
}
const moneyCases = [
  {
    why: "server 合规代码放行",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/settle/mapping/Good.java",
    source: "String s = OaMoneyUtils.moneyText(amount); BigDecimal c = OaMoneyUtils.cents(amount);",
    blocked: false,
  },
  {
    why: "server 裸 setScale 拦截",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/settle/mapping/Bad.java",
    source: "return amount.setScale(2, RoundingMode.HALF_UP);",
    blocked: true,
  },
  {
    why: "server doubleValue/Double 输出拦截",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/ar/service/Bad.java",
    source: "double a = amount.doubleValue(); Double b = Double.valueOf(1);",
    blocked: true,
  },
  {
    why: "server 薪资模块豁免",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/hros/payroll/service/PayrollCalcSupport.java",
    source: "return raw.setScale(2, RoundingMode.HALF_UP);",
    blocked: false,
  },
  {
    why: "server 公共金额模块豁免",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/common/base/OaMoneyUtils.java",
    source: "return value.setScale(2, RoundingMode.HALF_UP);",
    blocked: false,
  },
  {
    why: "web 合规公共金额调用放行",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: "const gross = moneyFixed(amount);",
    blocked: false,
  },
  {
    why: "web 裸 .toFixed 拦截",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: "return n.toFixed(2)",
    blocked: true,
  },
  {
    why: "web 裸浮点舍入拦截",
    scope: "web",
    file: "web/src/data/reconDiff.ts",
    source: "return Math.round((a - b) * 100) / 100",
    blocked: true,
  },
  {
    why: "web 门户结算页拦截",
    scope: "web",
    file: "web/portal/src/views/settle/index.vue",
    source: "const x = (a / b).toFixed(2)",
    blocked: true,
  },
  {
    why: "web 薪资模块豁免",
    scope: "web",
    file: "web/src/data/selfPayroll.ts",
    source: "return v.toFixed(2)",
    blocked: false,
  },
  {
    why: "web 公共金额模块豁免",
    scope: "web",
    file: "web/src/biz/money.ts",
    source: "return v.toFixed(2)",
    blocked: false,
  },
  {
    why: "web 非金额业务域放行",
    scope: "web",
    file: "web/src/views/demand/DemandRateModal.vue",
    source: "return v.toFixed(1)",
    blocked: false,
  },
  {
    why: "web 注释内违规写法放行",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: "// 每行不要写 n.toFixed(2) 或 Math.round(n * 100) / 100",
    blocked: false,
  },
  {
    why: "app 裸 .toFixed 拦截",
    scope: "app",
    file: "app/src/biz/settle.ts",
    source: "return n.toFixed(2)",
    blocked: true,
  },
  {
    why: "app 裸浮点舍入拦截",
    scope: "app",
    file: "app/src/biz/pricing.ts",
    source: "return Math.round(v * 100) / 100",
    blocked: true,
  },
  {
    why: "app 薪资模块豁免",
    scope: "app",
    file: "app/src/biz/payslip.ts",
    source: "return v.toFixed(2)",
    blocked: false,
  },
  {
    why: "扩域 app 数据层结算模块拦截",
    scope: "app",
    file: "app/src/data/settle.ts",
    source: "return n.toFixed(2)",
    blocked: true,
  },
  {
    why: "扩域 app 数据层供应商模块拦截",
    scope: "app",
    file: "app/src/data/suppliers.ts",
    source: "return Math.round(v * 100) / 100",
    blocked: true,
  },
  {
    why: "扩域服务端供应商域拦截",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/supplier/service/SupplierBad.java",
    source: "return amount.setScale(2, RoundingMode.HALF_UP);",
    blocked: true,
  },
  {
    why: "扩域 web 对账/供应商/计价组件拦截",
    scope: "web",
    file: "web/src/components/BaseSettleReconModal.vue",
    source: "const x = n.toFixed(2)",
    blocked: true,
  },
  {
    why: "扩域 web 供应商组件拦截",
    scope: "web",
    file: "web/src/components/SupplierChangeDrawer.vue",
    source: "const x = n.toFixed(2)",
    blocked: true,
  },
  {
    why: "扩域 web 计价组件拦截",
    scope: "web",
    file: "web/src/components/SysPricingConfigTab.vue",
    source: "const x = Math.round(v * 100) / 100",
    blocked: true,
  },
  {
    why: "服务端字符串含 Double/double 敏感词不误报",
    scope: "server",
    file: "server/src/main/java/com/jc/oa/supplier/service/SupplierText.java",
    source: 'String hint = "double setScale doubleValue";',
    blocked: false,
  },
  {
    why: "前端正则字面量含斜杠与引号后裸浮点仍拦截",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: String.raw`const re = /["'\/]/g
return n.toFixed(2)`,
    blocked: true,
  },
  {
    why: "前端正则字面量内写法不误报",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: String.raw`const re = /x\.toFixed\(2\)/g`,
    blocked: false,
  },
  {
    why: "前端模板字符串插值表达式仍扫描",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: "const s = `amount ${n.toFixed(2)}`",
    blocked: true,
  },
  {
    why: "前端模板字符串普通文本不误报",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: "const s = `don't use n.toFixed(2)`",
    blocked: false,
  },
  {
    why: "前端普通字符串内容不误报",
    scope: "web",
    file: "web/src/data/invoices.ts",
    source: "const re = '.toFixed(2) Math.round(v * 100) / 100'",
    blocked: false,
  },
];
for (const item of moneyCases) {
  const blocked = scanSource(item.scope, item.file, item.source).length > 0;
  if (blocked !== item.blocked) {
    bad.push(`${item.why}：得 ${blocked ? "拦截" : "放行"} 想 ${item.blocked ? "拦截" : "放行"}`);
  }
}
if (bad.length) {
  console.error(`verify 自测垮：\n- ${bad.join("\n- ")}`);
  process.exit(1);
}
console.log(`verify 自测过：isNonDoc ${cases.length} 例 + fullGateError ${gateCases.length} 例 + 金额精度门禁 ${moneyCases.length} 例全对`);