export type RecordType = string

export const recordTypeLabels: Readonly<Record<string, string>> = {
  DIARY: '日记',
  THOUGHT: '心得',
  WORK_NOTE: '实习笔记',
  NOTE: '笔记',
}

export function formatRecordType(value: string): string {
  return Object.hasOwn(recordTypeLabels, value) ? recordTypeLabels[value]! : value
}

export function normalizeRecordType(value: string): string {
  const trimmed = value.trim()
  // 老类型继续保存原代码，避免编辑“日记”后脱离原有写作统计；自定义名称保留大小写。
  const legacy = Object.entries(recordTypeLabels).find(([code, label]) =>
    code === trimmed.toUpperCase() || label === trimmed)
  return legacy?.[0] ?? trimmed
}
