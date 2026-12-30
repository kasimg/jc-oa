// HBuilderX 判定 cli 工程 vue3 只认 vite.config.js/ts（getVueVersion 硬编码）；
// 真实配置在 vite.config.mts（ESM，unocss/vite 等 ESM-only 依赖必须走 import 加载）。
// 本文件仅作 HBuilderX 探测占位：CLI 构建（build:app）显式 --config 指向 .mts；
// HX 自身编译（GUI 运行/制作基座）不认 --config，会优先加载本 .ts 并按 CJS 捆包——
// 捆包里相对路径动态 import 必被内联（写死被常量折叠、模板串被当 glob、拼运行时表达式
// 被改成抛错桩），require 到 ESM-only 的 unocss/vite 必炸。# 裸说明符走 package.json
// 的 imports 字段（node CJS/ESM 双栈可解析），vite 的 externalize-deps 只外置裸说明符，
// import() 得以原样保留，运行时经 node ESM 加载 .mts。
export default async () => (await import("#vite-config")).default
