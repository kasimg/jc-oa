/** 选择器选项形状单源：wot-design-uni 的 wd-select-picker 只认 {label,value}，
 *  裸字符串硬喂会让所有选项值变 undefined（选项无文字/点一下全选/回显空三连，2026-10-27 真机教训）。
 *  视图里凡喂 columns 的字符串池一律过 toOptions（OaPicker columns 类型 Option[]，typecheck 机拦）。 */
export interface Option {
  label: string;
  value: string;
}

/** 字符串池（人名/字典标签等）→ 选择器选项；label=value 同串，业务值就是显示文本。 */
export function toOptions(labels: string[]): Option[] {
  return labels.map((l) => ({ label: l, value: l }));
}
