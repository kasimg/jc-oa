// gen-map.mjs 的类型声明 (node 侧工具脚本, 源文件是 .mjs 无类型)
export interface MapRow {
  group: string
  name: string
  title: string
  path: string
  detail: boolean
  placeholder: boolean
  page: string
  modules: string[]
  tests: string[]
}
export function build(): { rows: MapRow[], out: string }
