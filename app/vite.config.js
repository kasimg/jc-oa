// HX 5.34 编译链优先加载 vite.config.js（5.33 认 .ts，壳见 vite.config.ts 同源注释）；
// 本文件为 .js 形态的同一探测/转译壳：真实配置在 vite.config.mts，经 package.json
// imports 字段的 #vite-config 说明符动态加载（裸说明符被 vite externalize-deps 外置
// 原样保留，运行时走 node ESM 解析）。
export default async () => (await import("#vite-config")).default
