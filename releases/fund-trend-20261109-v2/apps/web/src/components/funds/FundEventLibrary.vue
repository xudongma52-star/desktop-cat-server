<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import type { FundEvent, FundHolding } from '../../api/funds'
const props = defineProps<{ events: FundEvent[]; holdings: FundHolding[]; financial: boolean; company?: string }>()
const emit = defineEmits<{ open: [id: string] }>()
const search = ref(''), company = ref(props.company ?? ''), type = ref('ALL'), page = ref(1)
watch(() => props.company, value => { company.value = value ?? '' })
watch([search, company, type, () => props.financial, () => props.events], () => { page.value = 1 })
const filtered = computed(() => props.events.filter(event =>
  (props.financial ? event.kind === 'EARNINGS' : event.kind !== 'EARNINGS') &&
  (!company.value || event.companyCodes.includes(company.value)) &&
  (type.value === 'ALL' || event.kind === type.value) &&
  (!search.value.trim() || [event.title, event.facts, ...event.companyCodes.map(code => props.holdings.find(h => h.securityCode === code)?.name ?? code)].join(' ').toLowerCase().includes(search.value.trim().toLowerCase()))
).sort((a, b) => b.publishedOn.localeCompare(a.publishedOn)))
const pages = computed(() => Math.max(1, Math.ceil(filtered.value.length / 6)))
const visible = computed(() => filtered.value.slice((page.value - 1) * 6, page.value * 6))
const companies = computed(() => props.holdings.filter(h => props.events.some(e => e.companyCodes.includes(h.securityCode))))
const label = (kind: string) => ({ NEWS: '公司新闻', EARNINGS: '财报业绩', ANNOUNCEMENT: '重要公告' } as Record<string, string>)[kind]
</script>
<template>
  <section class="event-library">
    <div class="library-heading"><div><h3>{{ financial ? '财报与业绩' : '公司新闻与公告' }}</h3><p>{{ financial ? '按公司与发布时间管理财报，点开查看指标、口径和分析。' : '按公司筛选重要变化，正文与原始来源在详情中查看。' }}</p></div><span>{{ filtered.length }} 条</span></div>
    <div class="library-filters"><label>搜索<input v-model="search" type="search" placeholder="公司、标题或关键词" aria-label="搜索公司信息"></label><label>关联公司<select v-model="company" aria-label="按关联公司筛选"><option value="">全部公司</option><option v-for="item in companies" :key="item.securityCode" :value="item.securityCode">{{ item.name }} · {{ item.securityCode }}</option></select></label><label v-if="!financial">信息类型<select v-model="type" aria-label="按信息类型筛选"><option value="ALL">新闻与公告</option><option value="NEWS">公司新闻</option><option value="ANNOUNCEMENT">重要公告</option></select></label></div>
    <div v-if="!visible.length" class="library-empty">当前报告中暂无符合条件的信息。未收录不代表该公司没有新消息。</div>
    <div class="library-list"><button v-for="event in visible" :key="event.id" class="library-row" @click="emit('open', event.id)"><time>{{ event.publishedOn }}<small>{{ label(event.kind) }}</small></time><div><h4>{{ event.title }}</h4><p>{{ event.facts.length > 110 ? event.facts.slice(0, 110) + '…' : event.facts }}</p><span>{{ event.companyCodes.map(code => holdings.find(h => h.securityCode === code)?.name ?? code).join(' · ') }}</span></div><span class="row-arrow" aria-hidden="true">↗</span></button></div>
    <nav class="library-pagination" aria-label="公司信息分页"><span>每页6条 · 第 {{ page }} / {{ pages }} 页</span><button :disabled="page === 1" @click="page--">上一页</button><button :disabled="page === pages" @click="page++">下一页</button></nav>
  </section>
</template>
<style scoped>
.library-heading{display:flex;justify-content:space-between;gap:20px;align-items:center;margin:25px 0}.library-heading h3{font-size:21px;font-weight:500;margin:0 0 9px}.library-heading p{font-size:11px;line-height:1.8;color:#88917b;margin:0}.library-heading>span{font-size:12px;white-space:nowrap;color:#859276}.library-filters{display:flex;gap:15px;flex-wrap:wrap;padding:18px;background:#eef1e6;margin-bottom:13px}.library-filters label{display:flex;flex:1;min-width:130px;flex-direction:column;gap:8px;font-size:10px;color:#7c886f}.library-filters input,.library-filters select{border:1px solid #d9dfd0;background:#fafbf6;padding:10px;font-size:12px;color:#526547;min-width:0;width:100%}.library-row{border:0;border-bottom:1px solid #dce2d3;background:transparent;width:100%;display:grid;grid-template-columns:92px minmax(0,1fr) 20px;gap:19px;text-align:left;cursor:pointer;padding:23px 12px;color:#3f5036}.library-row:hover{background:#edf1e5}.library-row time{font-size:11px;white-space:nowrap;color:#7e8c72}.library-row time small{display:block;font-size:9px;margin-top:12px;color:#9ba38e}.library-row h4{font-size:15px;font-weight:500;line-height:1.7;margin:0 0 8px}.library-row p{font-size:11px;line-height:1.9;color:#86917a;margin:0 0 12px}.library-row div>span{font-size:10px;color:#7c8d6b}.row-arrow{align-self:center;color:#8b9c7a}.library-pagination{display:flex;align-items:center;justify-content:flex-end;gap:12px;margin:22px 0;font-size:11px;color:#8a947e}.library-pagination>span{margin-right:auto}.library-pagination button{border:1px solid #d9dfd0;padding:8px 11px;background:transparent;color:#60764f;font-size:11px;cursor:pointer}.library-pagination button:disabled{opacity:.4;cursor:default}.library-empty{padding:40px 10px;color:#8b957f;font-size:12px;line-height:1.9}.event-library :is(button,input,select):focus-visible{outline:2px solid #728b5c;outline-offset:3px}@media(max-width:650px){.library-heading h3{font-size:18px}.library-row{grid-template-columns:minmax(0,1fr) 18px;gap:8px;padding:20px 5px}.library-row time{grid-column:1/-1;display:flex;gap:15px}.library-row time small{margin:0}.library-row h4{font-size:14px}.library-filters{padding:13px;gap:10px}.library-filters label{min-width:120px}}
</style>
