<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { FundEvent, FundNavPoint } from '../../api/funds'
import { dailyChange, eventGroups, moveWindow, nearestPoint, periodWindow, signed, windowMetrics, zoomWindow } from './fund-trend'
import type { WindowRange } from './fund-trend'

const props = defineProps<{ points: FundNavPoint[]; events: FundEvent[]; currency?: string }>()
const emit = defineEmits<{ open: [id: string] }>()
const periods = [{ label: '近1月', months: 1 }, { label: '近3月', months: 3 }, { label: '近6月', months: 6 }, { label: '近1年', months: 12 }, { label: '全部', months: 0 }]
const range = ref<WindowRange>([0, 0]), activePeriod = ref<number | null>(3)
const mode = ref<'nav' | 'change'>('nav'), selectedIndex = ref<number | null>(null)
const markerKind = ref('ALL'), pickedEvents = ref<FundEvent[]>([]), svg = ref<SVGSVGElement | null>(null)
const dragging = ref(false)
const compact = ref(window.innerWidth <= 650)
function resize() { compact.value = window.innerWidth <= 650 }
onMounted(() => window.addEventListener('resize', resize))
onBeforeUnmount(() => window.removeEventListener('resize', resize))
let drag: { x: number; range: WindowRange } | null = null
const time = (date: string) => Date.parse(`${date}T00:00:00Z`)
watch(() => props.points, () => { range.value = periodWindow(props.points, 3); activePeriod.value = 3; selectedIndex.value = null; pickedEvents.value = [] }, { immediate: true })
const latest = computed(() => props.points.at(-1))
const dayChange = computed(() => dailyChange(props.points, props.points.length - 1))
const visible = computed(() => props.points.slice(range.value[0], range.value[1] + 1))
const stats = computed(() => windowMetrics(visible.value))
const first = computed(() => visible.value[0]), last = computed(() => visible.value.at(-1))
const selected = computed(() => props.points[selectedIndex.value ?? range.value[1]])
const selectedDayChange = computed(() => dailyChange(props.points, selectedIndex.value ?? range.value[1]))
const changeLabel = computed(() => stats.value.totalReturn ? '区间收益' : '净值涨跌')
const selectedEvents = computed(() => pickedEvents.value.length ? pickedEvents.value : props.events.filter(e => e.publishedOn === selected.value?.date))
const history = computed(() => visible.value.map((point, index) => ({ point, index: index + range.value[0] })).reverse().slice(0, 30))
const geometry = computed(() => {
  if (!first.value || !last.value) return null
  const start = time(first.value.date), end = time(last.value.date)
  const value = (p: FundNavPoint) => stats.value.totalReturn ? p.returnIndex! : p.nav
  const yValue = (p: FundNavPoint) => mode.value === 'nav' ? p.nav : (value(p) / value(first.value!) - 1) * 100
  const values = visible.value.map(yValue), low = Math.min(...values), high = Math.max(...values)
  const pad = Math.max((high - low) * .14, mode.value === 'nav' ? Math.abs(high) * .002 : .1)
  const min = low - pad, max = high + pad
  const width = compact.value ? 600 : 920, right = width - 34
  const x = (date: string) => 66 + (time(date) - start) / Math.max(end - start, 1) * (right - 66)
  const y = (p: FundNavPoint) => 246 - (yValue(p) - min) / (max - min) * 220
  const path = visible.value.map((p, i) => `${i ? 'L' : 'M'}${x(p.date).toFixed(2)},${y(p).toFixed(2)}`).join(' ')
  const ticks = Array.from({ length: 5 }, (_, i) => ({ y: 26 + i * 55, value: max - i / 4 * (max - min) }))
  const dates = (compact.value ? [0, .5, 1] : [0, .25, .5, .75, 1]).map(f => ({ x: 66 + f * (right - 66), label: new Date(start + f * (end - start)).toISOString().slice(0, 10) }))
  const groups = eventGroups(props.events.filter(e => markerKind.value === 'ALL' || e.kind === markerKind.value), first.value.date, last.value.date)
  const clusters: { x: number; dates: string[]; events: FundEvent[] }[] = []
  for (const group of groups) {
    const previous = clusters.at(-1), position = x(group.date)
    if (previous && position - previous.x < 34) { previous.dates.push(group.date); previous.events.push(...group.events) }
    else clusters.push({ x: position, dates: [group.date], events: [...group.events] })
  }
  const point = selected.value
  return { width, right, path, area: `${path} L${x(last.value.date)},246 L66,246 Z`, ticks, dates, clusters,
    cursor: point && point.date >= first.value.date && point.date <= last.value.date ? { x: x(point.date), y: y(point) } : null }
})
const overview = computed(() => {
  if (props.points.length < 2) return ''
  const values = props.points.map(p => p.nav), min = Math.min(...values), max = Math.max(...values)
  return props.points.map((p, i) => `${i ? 'L' : 'M'}${(i / (values.length - 1) * 900).toFixed(1)},${(36 - (p.nav - min) / (max - min || 1) * 30).toFixed(1)}`).join(' ')
})
function choose(months: number) { range.value = periodWindow(props.points, months); activePeriod.value = months; selectedIndex.value = null; pickedEvents.value = [] }
function setRange(next: WindowRange) { range.value = next; activePeriod.value = null; selectedIndex.value = null; pickedEvents.value = [] }
function zoom(factor: number, anchor = .5) { setRange(zoomWindow(range.value, factor, anchor, props.points.length)) }
function changeDate(which: 0 | 1, value: string) {
  if (!value || props.points.length < 2) return
  const index = nearestPoint(props.points, time(value))
  setRange(which === 0 ? [Math.min(index, range.value[1] - 1), range.value[1]] : [range.value[0], Math.max(index, range.value[0] + 1)])
}
function slide(which: 0 | 1, event: Event) {
  const value = Number((event.target as HTMLInputElement).value)
  setRange(which === 0 ? [Math.min(value, range.value[1] - 1), range.value[1]] : [range.value[0], Math.max(value, range.value[0] + 1)])
}
function fraction(clientX: number) {
  const rect = svg.value!.getBoundingClientRect()
  const width = geometry.value?.width ?? 920
  return Math.max(0, Math.min(1, ((clientX - rect.left) / rect.width * width - 66) / (width - 100)))
}
function hover(event: PointerEvent) {
  if (!first.value || !last.value) return
  if (pickedEvents.value.length && !drag) return
  if (drag) { setRange(moveWindow(drag.range, -(event.clientX - drag.x) / svg.value!.getBoundingClientRect().width * (drag.range[1] - drag.range[0]), props.points.length)); return }
  const target = time(first.value.date) + fraction(event.clientX) * (time(last.value.date) - time(first.value.date))
  selectedIndex.value = range.value[0] + nearestPoint(visible.value, target); pickedEvents.value = []
}
function startDrag(event: PointerEvent) {
  if (event.button !== 0) return
  pickedEvents.value = []; hover(event); drag = { x: event.clientX, range: [...range.value] }; dragging.value = true; svg.value?.setPointerCapture(event.pointerId)
}
function endDrag() { drag = null; dragging.value = false }
function wheel(event: WheelEvent) { if (event.ctrlKey || event.metaKey) { event.preventDefault(); zoom(event.deltaY > 0 ? 1.25 : .8, fraction(event.clientX)) } }
function keyboard(event: KeyboardEvent) {
  if (event.key === 'ArrowLeft' || event.key === 'ArrowRight') {
    event.preventDefault(); pickedEvents.value = []
    selectedIndex.value = Math.max(range.value[0], Math.min(range.value[1], (selectedIndex.value ?? range.value[1]) + (event.key === 'ArrowLeft' ? -1 : 1)))
  } else if (event.key === '+' || event.key === '=') { event.preventDefault(); zoom(.7) }
  else if (event.key === '-') { event.preventDefault(); zoom(1.4) }
}
const markerTitle = (events: FundEvent[]) => events.map(e => `${e.publishedOn} ${e.title}`).join('；')
</script>

<template>
  <section class="trend-panel" aria-label="每日净值与中长期走势">
    <div class="trend-market">
      <div><span class="trend-caption">最新正式单位净值 <small>{{ currency || '币种待核实' }}</small></span><strong class="latest-nav">{{ latest?.nav.toFixed(4) ?? '—' }}</strong><time>净值日期 {{ latest?.date ?? '待获取' }}</time></div>
      <div><span class="trend-caption">{{ latest?.dailyChangePct !== undefined || latest?.returnIndex !== undefined ? '日涨跌幅' : '较上一净值日变动' }}</span><strong :class="['latest-change', { rise: (dayChange ?? 0) > 0, fall: (dayChange ?? 0) < 0 }]">{{ signed(dayChange) }}</strong></div>
    </div>
    <template v-if="points.length > 1 && geometry && first && last">
      <div class="trend-toolbar">
        <div class="period-buttons" role="group" aria-label="走势时间范围"><button v-for="period in periods" :key="period.months" :aria-pressed="activePeriod === period.months" @click="choose(period.months)">{{ period.label }}</button></div>
        <div class="chart-mode" role="group" aria-label="走势显示方式"><button :aria-pressed="mode === 'nav'" @click="mode = 'nav'">单位净值</button><button :aria-pressed="mode === 'change'" @click="mode = 'change'">{{ changeLabel }}</button></div>
      </div>
      <div class="trend-dates"><label>开始日期 <input type="date" aria-label="走势开始日期" :min="points[0]?.date" :max="last.date" :value="first.date" @change="changeDate(0, ($event.target as HTMLInputElement).value)"></label><span>—</span><label>结束日期 <input type="date" aria-label="走势结束日期" :min="first.date" :max="latest?.date" :value="last.date" @change="changeDate(1, ($event.target as HTMLInputElement).value)"></label><span class="range-count">{{ visible.length }} 个净值日</span></div>
      <div class="trend-body">
        <div class="plot-column">
          <div class="plot-actions"><span>{{ mode === 'nav' ? `单位净值 · ${currency || '币种待核实'}` : `${changeLabel} · %` }}</span><div><button aria-label="放大走势" @click="zoom(.65)">＋</button><button aria-label="缩小走势" @click="zoom(1.5)">－</button><button @click="choose(3)">还原</button></div></div>
          <svg ref="svg" class="nav-chart" :class="{ dragging }" :viewBox="`0 0 ${geometry.width} 310`" tabindex="0" role="application" aria-label="交互净值走势图。左右方向键逐日查看，加减键缩放；也可拖动平移、按住Ctrl滚轮缩放。" @pointermove="hover" @pointerdown="startDrag" @pointerup="endDrag" @pointercancel="endDrag" @lostpointercapture="endDrag" @keydown="keyboard" @wheel="wheel">
            <g v-for="tick in geometry.ticks" :key="tick.y"><path :d="`M66,${tick.y} H${geometry.right}`" stroke="#e1e5da" stroke-dasharray="3 5" /><text x="55" :y="tick.y + 4" text-anchor="end">{{ tick.value.toFixed(mode === 'nav' ? 4 : 2) }}{{ mode === 'change' ? '%' : '' }}</text></g>
            <path :d="geometry.area" fill="#729261" fill-opacity=".08" /><path :d="geometry.path" class="nav-line" />
            <g v-if="geometry.cursor"><path :d="`M${geometry.cursor.x},26 V246 M66,${geometry.cursor.y} H${geometry.right}`" class="crosshair" /><circle :cx="geometry.cursor.x" :cy="geometry.cursor.y" r="4.5" fill="#526d45" stroke="#fff" stroke-width="2" /></g>
            <g v-for="tick in geometry.dates" :key="tick.x"><text :x="tick.x" y="268" :text-anchor="tick.x === 66 ? 'start' : tick.x === geometry.right ? 'end' : 'middle'">{{ tick.label }}</text></g>
            <path :d="`M66,293 H${geometry.right}`" stroke="#e1e5da" />
            <g v-for="cluster in geometry.clusters" :key="cluster.dates[0]" class="event-marker" role="button" tabindex="0" :aria-label="markerTitle(cluster.events)" :transform="`translate(${cluster.x},293)`" @pointerdown.stop @pointermove.stop @click.stop="pickedEvents = cluster.events" @keydown.enter.prevent="pickedEvents = cluster.events" @keydown.space.prevent="pickedEvents = cluster.events">
              <title>{{ markerTitle(cluster.events) }}</title><circle r="13" :fill="cluster.events.some(e => e.kind === 'EARNINGS') ? '#b28b4b' : '#657f59'" /><text y="4" text-anchor="middle">{{ cluster.events.length > 1 ? cluster.events.length : cluster.events[0]?.kind === 'EARNINGS' ? '财' : cluster.events[0]?.kind === 'NEWS' ? '新' : '公' }}</text>
            </g>
          </svg>
          <div class="marker-filters" role="group" aria-label="图中事件类型"><span>事件标记</span><button v-for="kind in ['ALL', 'NEWS', 'EARNINGS', 'ANNOUNCEMENT']" :key="kind" :aria-pressed="markerKind === kind" @click="markerKind = kind; pickedEvents = []">{{ ({ ALL: '全部', NEWS: '新闻', EARNINGS: '财报', ANNOUNCEMENT: '公告' } as Record<string, string>)[kind] }}</button></div>
        </div>
        <aside class="trend-inspector" aria-label="选中日期与关联事件">
          <span class="trend-caption">{{ pickedEvents.length ? '选中关联事件' : '逐日查看' }} <button v-if="pickedEvents.length" class="unpin-event" @click="pickedEvents = []">返回逐日查看</button></span>
          <template v-if="!pickedEvents.length"><time>{{ selected?.date }}</time><strong>{{ selected?.nav.toFixed(4) }}</strong><span :class="{ rise: (selectedDayChange ?? 0) > 0, fall: (selectedDayChange ?? 0) < 0 }">{{ signed(selectedDayChange) }}</span></template>
          <div v-if="selectedEvents.length" class="inspector-events"><button v-for="event in selectedEvents" :key="event.id" @click="emit('open', event.id)"><small>{{ event.publishedOn }} · {{ event.kind === 'EARNINGS' ? '财报' : event.kind === 'NEWS' ? '新闻' : '公告' }}</small><b>{{ event.title }}</b><span>查看分析与来源 ↗</span></button></div>
        </aside>
      </div>
      <div class="trend-brush" aria-label="净值全局缩略图"><svg viewBox="0 0 900 42" preserveAspectRatio="none" aria-hidden="true"><path :d="overview" fill="none" stroke="#9eae90" stroke-width="1.5" /></svg><div class="brush-shade" :style="{ left: `${range[0] / Math.max(points.length - 1, 1) * 100}%`, right: `${(1 - range[1] / Math.max(points.length - 1, 1)) * 100}%` }"></div></div>
      <div class="brush-handles"><label>区间起点<input type="range" aria-label="调整走势区间起点" :min="0" :max="points.length - 2" :value="range[0]" @input="slide(0, $event)"></label><label>区间终点<input type="range" aria-label="调整走势区间终点" :min="1" :max="points.length - 1" :value="range[1]" @input="slide(1, $event)"></label></div>
      <div class="trend-statistics"><div><span>{{ stats.totalReturn ? '所选区间收益' : '所选区间净值变动' }}</span><strong :class="{ rise: stats.change > 0, fall: stats.change < 0 }">{{ signed(stats.change) }}</strong></div><div><span>{{ stats.totalReturn ? '区间最大回撤' : '区间净值最大回撤' }}</span><strong>{{ stats.drawdown.toFixed(2) }}%</strong></div><div><span>区间最高净值</span><strong>{{ stats.high.nav.toFixed(4) }}</strong><small>{{ stats.high.date }}</small></div><div><span>区间最低净值</span><strong>{{ stats.low.nav.toFixed(4) }}</strong><small>{{ stats.low.date }}</small></div></div>
      <details class="nav-history-table"><summary>查看区间每日净值明细 <span>最近 {{ history.length }} 条</span></summary><div class="nav-table-scroll"><table><thead><tr><th>净值日期</th><th>单位净值</th><th>日涨跌 / 净值变动</th><th>公司事件</th></tr></thead><tbody><tr v-for="row in history" :key="row.point.date"><td>{{ row.point.date }}</td><td>{{ row.point.nav.toFixed(4) }}</td><td :class="{ rise: (dailyChange(points, row.index) ?? 0) > 0, fall: (dailyChange(points, row.index) ?? 0) < 0 }">{{ signed(dailyChange(points, row.index)) }}</td><td>{{ events.filter(e => e.publishedOn === row.point.date).length || '—' }}</td></tr></tbody></table></div></details>
    </template>
    <p v-else class="missing-nav">{{ points.length ? '只有一个已核实净值，尚不足以形成走势。' : '尚未取得正式净值序列，等待下一次分析补充。' }}</p>
  </section>
</template>

<style scoped src="../../styles/fund-trend.css"></style>
