<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import type { FundEvent, FundHolding, FundSource } from '../../api/funds'
import FundFinancialCard from './FundFinancialCard.vue'
const props = defineProps<{ event: FundEvent; holdings: FundHolding[]; sources: FundSource[] }>()
const emit = defineEmits<{ close: [] }>()
const dialog = ref<HTMLElement | null>(null)
const originals = computed(() => props.event.sourceIds.map(id => props.sources.find(s => s.id === id)).filter((s): s is FundSource => !!s))
let focus: Element | null = null, previousOverflow = ''
onMounted(() => { focus = document.activeElement; previousOverflow = document.body.style.overflow; document.body.style.overflow = 'hidden'; dialog.value?.focus() })
onBeforeUnmount(() => { document.body.style.overflow = previousOverflow; if (focus instanceof HTMLElement && document.contains(focus)) focus.focus() })
function trap(event: KeyboardEvent) {
  const items = dialog.value?.querySelectorAll<HTMLElement>('button,a[href],summary,input,select')
  if (!items?.length) return
  const first = items[0]!, last = items[items.length - 1]!
  if (event.shiftKey && (document.activeElement === first || document.activeElement === dialog.value)) { event.preventDefault(); last.focus() }
  else if (!event.shiftKey && document.activeElement === last) { event.preventDefault(); first.focus() }
}
</script>
<template>
  <Teleport to="body"><div class="fund-detail-backdrop" @click.self="emit('close')"><section ref="dialog" class="event-detail" role="dialog" aria-modal="true" aria-labelledby="fund-event-title" tabindex="-1" @keydown.esc.stop="emit('close')" @keydown.tab="trap">
    <header><span>{{ event.kind === 'EARNINGS' ? '财报与业绩' : event.kind === 'NEWS' ? '公司新闻' : '重要公告' }}</span><button aria-label="关闭信息详情" @click="emit('close')">×</button></header>
    <div class="event-detail-body"><p class="detail-date">发布于 {{ event.publishedOn }}<template v-if="event.eventOn"> · 事件 / 日程 {{ event.eventOn }}</template></p><h2 id="fund-event-title">{{ event.title }}</h2><div class="detail-companies"><span v-for="code in event.companyCodes" :key="code">{{ holdings.find(h => h.securityCode === code)?.name }} · {{ code }}</span></div>
      <div class="detail-section"><h3>发生了什么</h3><p>{{ event.facts }}</p></div><div class="detail-section"><h3>与基金的关联</h3><p>{{ event.impact }}</p></div><div class="detail-section"><h3>还需要观察什么</h3><p>{{ event.uncertainty }}</p></div>
      <FundFinancialCard v-if="event.kind === 'EARNINGS' && event.metrics.length" :event="event" />
      <div class="detail-section detail-originals"><h3>原始资料</h3><a v-for="source in originals" :key="source.id" :href="source.url" target="_blank" rel="noopener noreferrer">{{ source.title }} ↗<small>{{ source.publisher }} · {{ source.publishedOn ?? '未注明发布日期' }}</small></a></div>
      <p class="detail-foot">走势图按此信息的发布日期标注。时间上的接近不能单独证明基金涨跌由该事件导致。</p>
    </div>
  </section></div></Teleport>
</template>
<style scoped>
.fund-detail-backdrop{position:fixed;inset:0;z-index:300;background:#29322255;display:flex;justify-content:flex-end;backdrop-filter:blur(3px)}.event-detail{width:min(760px,96vw);height:100dvh;background:#f5f5ed;overflow:auto;box-shadow:-10px 0 70px #29322220;color:#3c4935;outline:0}.event-detail header{position:sticky;top:0;z-index:1;background:#f5f5edf5;display:flex;align-items:center;justify-content:space-between;padding:20px 33px;border-bottom:1px solid #dce2d3;font-size:12px}.event-detail header button{border:1px solid #d6ddce;background:transparent;cursor:pointer;font-size:24px;width:38px;height:38px;color:#697e58}.event-detail-body{padding:28px 34px 45px}.detail-date{color:#89937d;font-size:11px;margin:0 0 15px}h2{font-size:25px;line-height:1.7;font-weight:500;margin:0 0 20px}.detail-companies{display:flex;gap:8px;flex-wrap:wrap;margin-bottom:30px}.detail-companies span{font-size:11px;background:#e6ecdd;padding:7px 10px;color:#698057}.detail-section{margin:26px 0}.detail-section h3{font-size:12px;letter-spacing:.05em;font-weight:500;color:#6f855d;margin:0 0 13px}.detail-section p{font-size:14px;line-height:2;margin:0;white-space:pre-wrap;overflow-wrap:anywhere}.detail-originals{padding-top:25px;border-top:1px solid #dce2d3}.detail-originals a{display:block;color:#627b51;font-size:12px;line-height:1.8;text-decoration:none;margin:15px 0}.detail-originals small{display:block;font-size:10px;color:#929b86;margin-top:5px}.detail-foot{font-size:10px;line-height:1.9;color:#919b84;margin:30px 0 0}.event-detail :is(a,button):focus-visible{outline:2px solid #71885f;outline-offset:3px}@media(max-width:650px){.event-detail{width:100vw}.event-detail header{padding:13px 19px}.event-detail-body{padding:23px 20px 35px}h2{font-size:21px}.detail-section p{font-size:13px}}
</style>
