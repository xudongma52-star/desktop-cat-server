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
const companies = computed(() => props.holdings)
const label = (kind: string) => ({ NEWS: '公司新闻', EARNINGS: '财报业绩', ANNOUNCEMENT: '重要公告' } as Record<string, string>)[kind]
</script>
<template>
  <section class="event-library">
    <div class="library-heading"><div><h3>{{ financial ? '财报与业绩' : '公司新闻与公告' }}</h3></div><span>{{ filtered.length }} 条</span></div>
    <div class="library-filters"><label>搜索<input v-model="search" type="search" placeholder="公司、标题或关键词" aria-label="搜索公司信息"></label><label>关联公司<select v-model="company" aria-label="按关联公司筛选"><option value="">全部公司</option><option v-for="item in companies" :key="item.securityCode" :value="item.securityCode">{{ item.name }} · {{ item.securityCode }}</option></select></label><label v-if="!financial">信息类型<select v-model="type" aria-label="按信息类型筛选"><option value="ALL">新闻与公告</option><option value="NEWS">公司新闻</option><option value="ANNOUNCEMENT">重要公告</option></select></label></div>
    <div v-if="!visible.length" class="library-empty">暂无符合条件的信息</div>
    <div class="library-list"><button v-for="event in visible" :key="event.id" class="library-row" @click="emit('open', event.id)"><time>{{ event.publishedOn }}<small>{{ label(event.kind) }}</small></time><div><h4>{{ event.title }}</h4><p>{{ event.facts.length > 110 ? event.facts.slice(0, 110) + '…' : event.facts }}</p><span>{{ event.companyCodes.map(code => holdings.find(h => h.securityCode === code)?.name ?? code).join(' · ') }}</span></div><span class="row-arrow" aria-hidden="true">↗</span></button></div>
    <nav class="library-pagination" aria-label="公司信息分页"><span>每页6条 · 第 {{ page }} / {{ pages }} 页</span><button :disabled="page === 1" @click="page--">上一页</button><button :disabled="page === pages" @click="page++">下一页</button></nav>
  </section>
</template>
<style scoped src="../../styles/fund-event-library.css"></style>
