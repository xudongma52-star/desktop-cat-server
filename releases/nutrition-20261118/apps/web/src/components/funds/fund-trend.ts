import type { FundNavPoint } from '../../api/funds'

export type WindowRange = [number, number]
const stamp = (date: string) => Date.parse(`${date}T00:00:00Z`)
export function nearestPoint(points: FundNavPoint[], time: number): number {
  if (!points.length) return 0
  let lo = 0, hi = points.length - 1
  while (lo < hi) { const mid = Math.floor((lo + hi) / 2); if (stamp(points[mid]!.date) < time) lo = mid + 1; else hi = mid }
  return lo > 0 && Math.abs(stamp(points[lo - 1]!.date) - time) <= Math.abs(stamp(points[lo]!.date) - time) ? lo - 1 : lo
}
export function periodWindow(points: FundNavPoint[], months: number): WindowRange {
  if (points.length < 2 || !months) return [0, Math.max(0, points.length - 1)]
  const end = new Date(stamp(points.at(-1)!.date))
  const day = end.getUTCDate()
  end.setUTCDate(1); end.setUTCMonth(end.getUTCMonth() - months)
  const monthEnd = new Date(Date.UTC(end.getUTCFullYear(), end.getUTCMonth() + 1, 0)).getUTCDate()
  end.setUTCDate(Math.min(day, monthEnd))
  let index = points.findIndex(p => stamp(p.date) >= end.getTime())
  if (index < 0) index = points.length - 1
  if (index > 0 && stamp(points[index]!.date) > end.getTime()) index--
  return [Math.min(index, points.length - 2), points.length - 1]
}
export function dailyChange(points: FundNavPoint[], index: number): number | null {
  const current = points[index], previous = points[index - 1]
  if (!current) return null
  if (current.dailyChangePct !== undefined) return current.dailyChangePct
  if (!previous) return null
  const before = previous.returnIndex ?? previous.nav, after = current.returnIndex ?? current.nav
  return (after / before - 1) * 100
}
export function windowMetrics(points: FundNavPoint[]) {
  const first = points[0]!, last = points.at(-1)!
  const totalReturn = points.length > 0 && points.every(p => p.returnIndex !== undefined)
  const value = (p: FundNavPoint) => totalReturn ? p.returnIndex! : p.nav
  let peak = first ? value(first) : 0, drawdown = 0
  let high = first, low = first
  for (const point of points) {
    peak = Math.max(peak, value(point)); drawdown = Math.max(drawdown, peak ? (1 - value(point) / peak) * 100 : 0)
    if (point.nav > high.nav) high = point
    if (point.nav < low.nav) low = point
  }
  return { change: first && last ? (value(last) / value(first) - 1) * 100 : 0, drawdown, high, low, totalReturn }
}
export function moveWindow(range: WindowRange, delta: number, length: number): WindowRange {
  const span = range[1] - range[0]
  const start = Math.max(0, Math.min(length - span - 1, range[0] + Math.round(delta)))
  return [start, start + span]
}
export function zoomWindow(range: WindowRange, factor: number, anchor: number, length: number): WindowRange {
  const span = Math.min(length - 1, Math.max(1, Math.round((range[1] - range[0]) * factor)))
  const focus = range[0] + (range[1] - range[0]) * anchor
  const start = Math.max(0, Math.min(length - span - 1, Math.round(focus - span * anchor)))
  return [start, start + span]
}
export function eventGroups<T extends { publishedOn: string }>(events: T[], start: string, end: string) {
  const groups = new Map<string, T[]>()
  for (const event of events) if (event.publishedOn >= start && event.publishedOn <= end) {
    if (!groups.has(event.publishedOn)) groups.set(event.publishedOn, [])
    groups.get(event.publishedOn)!.push(event)
  }
  return [...groups.entries()].sort(([a], [b]) => a.localeCompare(b)).map(([date, grouped]) => ({ date, events: grouped }))
}
export function signed(value: number | null, digits = 2): string {
  return value === null ? '—' : `${value > 0 ? '+' : ''}${value.toFixed(digits)}%`
}
