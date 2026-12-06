<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiError, describeApiError } from '../api/http'
import { deleteRecord, formatRecordType, getRecordLibrary, normalizeRecordType, renameRecordType } from '../api/records'
import type { RecordListItem } from '../api/records'
import { useAuthStore } from '../stores/auth'
import { peekReadCache } from '../api/read-cache'
import { useContentReveal } from '../composables/useContentReveal'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const pageSize = 20
const records = ref<RecordListItem[] | null>(peekReadCache<RecordListItem[]>('records:library') ?? null)
const loading = ref(!records.value)
const error = ref('')
const deletingId = ref<number | null>(null)
const search = ref(typeof route.query.q === 'string' ? route.query.q : '')
const renameDialog = ref<HTMLDialogElement | null>(null)
const renameInput = ref<HTMLInputElement | null>(null)
const managedType = ref('')
const typeDraft = ref('')
const renameMembers = ref<RecordListItem[]>([])
const renaming = ref(false)
const renameError = ref('')
let loadGeneration = 0
const libraryContent = ref<HTMLElement | null>(null)

const selectedType = computed(() => typeof route.query.recordType === 'string' ? normalizeRecordType(route.query.recordType) : '')
const overview = computed(() => !selectedType.value && route.query.view !== 'all')
const heading = computed(() => overview.value ? '写作类型' : selectedType.value ? formatRecordType(selectedType.value) : '全部记录')
const searchTerm = computed(() => search.value.trim().toLocaleLowerCase())
const groups = computed(() => {
  const grouped = new Map<string, { type: string; label: string; count: number; latest: string }>()
  for (const record of records.value ?? []) {
    const group = grouped.get(record.recordType)
    if (group) {
      group.count += 1
      if (record.recordDate > group.latest) group.latest = record.recordDate
    } else {
      grouped.set(record.recordType, { type: record.recordType, label: formatRecordType(record.recordType), count: 1, latest: record.recordDate })
    }
  }
  return [...grouped.values()].sort((left, right) => left.label.localeCompare(right.label, 'zh-CN'))
})
const visibleGroups = computed(() => groups.value.filter(group => group.label.toLocaleLowerCase().includes(searchTerm.value)))
const filteredRecords = computed(() => (records.value ?? []).filter(record =>
  (!selectedType.value || record.recordType === selectedType.value)
  && (!searchTerm.value || `${record.title ?? ''} ${record.excerpt ?? record.content ?? ''}`.toLocaleLowerCase().includes(searchTerm.value))))
const totalPages = computed(() => Math.max(1, Math.ceil(filteredRecords.value.length / pageSize)))
const currentPage = computed(() => Math.min(totalPages.value, Math.max(1, Math.floor(Number(route.query.page) || 1))))
// 分类、分页才承接切换；输入搜索词时保留焦点，不反复播放整栏动画。
useContentReveal(libraryContent, () => `${overview.value}:${selectedType.value}:${currentPage.value}:${!!records.value}`)
const pageRecords = computed(() => filteredRecords.value.slice((currentPage.value - 1) * pageSize, currentPage.value * pageSize))
const newRecordLocation = computed(() => ({ path: '/records/new', query: selectedType.value ? { recordType: selectedType.value } : {} }))
const renameTarget = computed(() => normalizeRecordType(typeDraft.value))
const mergeTarget = computed(() => renameTarget.value !== managedType.value && groups.value.some(group => group.type === renameTarget.value))

function typeLocation(type = '', all = false) {
  return { path: '/records', query: type ? { recordType: type } : all ? { view: 'all' } : {} }
}

function goToPage(page: number) {
  // 列表位置放进当前历史项，从详情返回时沿用同一页和同一筛选条件。
  void router.replace({ query: { ...route.query, page: page > 1 ? String(page) : undefined } })
}

function updateSearch() {
  void router.replace({ query: { ...route.query, q: search.value || undefined, page: undefined } })
}

async function loadRecords(fresh = false): Promise<boolean> {
  const generation = ++loadGeneration
  loading.value = true
  error.value = ''
  try {
    const nextRecords = await getRecordLibrary(fresh)
    if (generation !== loadGeneration) return false
    records.value = nextRecords
    return true
  } catch (caught) {
    if (generation !== loadGeneration) return false
    error.value = describeApiError(caught, '记录暂时没有加载成功，请稍后再试。')
    return false
  } finally {
    if (generation === loadGeneration) loading.value = false
  }
}

async function removeRecord(record: RecordListItem) {
  if (deletingId.value !== null || renaming.value) return
  const displayTitle = record.title || '这篇无标题记录'
  if (!window.confirm(`确定删除“${displayTitle}”吗？删除后不会继续出现在列表和回忆中。`)) return

  deletingId.value = record.recordId
  error.value = ''
  try {
    await deleteRecord(record.recordId, record.version)
    if (await loadRecords(true)) goToPage(currentPage.value)
  } catch (caught) {
    if (caught instanceof ApiError && (caught.status === 409 || caught.code.includes('VERSION_CONFLICT'))) {
      if (await loadRecords(true)) error.value = '这篇记录刚刚在别处更新过，列表已刷新。请确认内容后再删除。'
    } else {
      error.value = describeApiError(caught, '删除失败，请稍后再试。')
    }
  } finally {
    deletingId.value = null
  }
}

async function openTypeRename(type: string) {
  if (auth.readOnly || loading.value || deletingId.value !== null || renaming.value) return
  managedType.value = type
  typeDraft.value = formatRecordType(type)
  renameMembers.value = (records.value ?? []).filter(record => record.recordType === type)
  renameError.value = ''
  await nextTick()
  renameDialog.value?.showModal()
  renameInput.value?.focus()
  renameInput.value?.select()
}

function closeTypeRename() {
  if (renaming.value) return
  renameDialog.value?.close()
  managedType.value = ''
  renameError.value = ''
}

async function saveTypeRename() {
  if (renaming.value || !managedType.value) return
  if (!typeDraft.value.trim()) { renameError.value = '请输入写作类型。'; return }
  if (Array.from(typeDraft.value.trim()).length > 20) { renameError.value = '写作类型最多 20 字。'; return }
  if (renameTarget.value === managedType.value) { closeTypeRename(); return }
  renaming.value = true
  renameError.value = ''
  try {
    const sourceType = managedType.value
    const updated = await renameRecordType(sourceType, renameTarget.value, renameMembers.value)
    await loadRecords(true)
    // 类型改名后沿用新的筛选地址；清掉旧搜索词，避免刚改好的分类被隐藏。
    await router.replace(selectedType.value === sourceType ? typeLocation(updated.recordType) : { query: { ...route.query, q: undefined } })
    renameDialog.value?.close()
    managedType.value = ''
  } catch (caught) {
    if (caught instanceof ApiError && (caught.status === 409 || caught.status === 404)) {
      const refreshed = await loadRecords(true)
      if (refreshed) {
        renameMembers.value = (records.value ?? []).filter(record => record.recordType === managedType.value)
      }
      renameError.value = refreshed ? '这个类型的记录已发生变化，列表已刷新，请核对后再保存。' : '这个类型的记录已发生变化，暂时无法刷新，请关闭后重新加载列表。'
    } else {
      renameError.value = describeApiError(caught, '修改类型失败，请稍后再试。')
    }
  } finally {
    renaming.value = false
  }
}

watch(() => route.query.q, value => { search.value = typeof value === 'string' ? value : '' })
onMounted(() => void loadRecords())
onBeforeUnmount(() => { loadGeneration += 1 })
</script>

<template>
  <div class="records-page record-library content-page">
    <header class="library-heading">
      <div>
        <p class="library-eyebrow">日常 · 归档</p>
        <h1>我的记录</h1>
        <p class="library-description">给每一种思绪，留一个位置。</p>
      </div>
      <RouterLink v-if="!auth.readOnly" class="library-create" :to="newRecordLocation"><span aria-hidden="true">＋</span> 写一篇记录</RouterLink>
    </header>

    <section class="library-workspace" aria-label="记录书架">
      <aside class="library-sidebar">
        <p class="library-sidebar-title">我的书架</p>
        <nav class="library-navigation" aria-label="写作类型导航">
          <RouterLink :to="typeLocation()" :class="{ 'is-active': overview }" :aria-current="overview ? 'page' : undefined">
            <svg viewBox="0 0 20 20" aria-hidden="true"><rect x="3" y="3" width="5" height="5" rx="1"/><rect x="12" y="3" width="5" height="5" rx="1"/><rect x="3" y="12" width="5" height="5" rx="1"/><rect x="12" y="12" width="5" height="5" rx="1"/></svg>
            <span>按类型归档</span><small>{{ groups.length }}</small>
          </RouterLink>
          <RouterLink :to="typeLocation('', true)" :class="{ 'is-active': !overview && !selectedType }" :aria-current="!overview && !selectedType ? 'page' : undefined">
            <svg viewBox="0 0 20 20" aria-hidden="true"><path d="M4 4h12M4 10h12M4 16h12"/></svg>
            <span>全部记录</span><small>{{ records?.length ?? 0 }}</small>
          </RouterLink>
          <p class="library-nav-label">写作类型</p>
          <RouterLink v-for="group in groups" :key="group.type" :to="typeLocation(group.type)" :class="{ 'is-active': selectedType === group.type }" :aria-current="selectedType === group.type ? 'page' : undefined">
            <svg viewBox="0 0 20 20" aria-hidden="true"><path d="M5 3h10v14H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2ZM6 3v14M9 7h3"/></svg>
            <span :title="group.label">{{ group.label }}</span><small>{{ group.count }}</small>
          </RouterLink>
        </nav>
        <p class="library-sidebar-note">写作时填写类型，记录就会自动归入对应的册子。</p>
      </aside>

      <div ref="libraryContent" class="library-content" :aria-busy="loading">
        <div class="library-toolbar">
          <div>
            <p v-if="!overview" class="library-breadcrumb"><RouterLink to="/records">我的书架</RouterLink><span aria-hidden="true">/</span>{{ heading }}</p>
            <div class="library-type-title">
              <h2>{{ heading }} <span>{{ overview ? groups.length + ' 个类型' : filteredRecords.length + ' 篇' }}</span></h2>
              <button v-if="selectedType && !auth.readOnly" type="button" class="library-rename-type" :disabled="loading || renaming" @click="openTypeRename(selectedType)">修改类型</button>
            </div>
          </div>
          <label class="library-search">
            <svg viewBox="0 0 20 20" aria-hidden="true"><circle cx="8.5" cy="8.5" r="5.5"/><path d="m13 13 4 4"/></svg>
            <input v-model="search" type="search" :aria-label="overview ? '搜索写作类型' : '搜索记录'" :placeholder="overview ? '搜索写作类型' : '搜索标题或摘要'" @input="updateSearch" />
          </label>
        </div>

        <div v-if="loading && !records" class="library-state state-panel" role="status">正在整理你的记录…</div>
        <div v-else-if="error && !records" class="library-state" role="alert">
          <p>{{ error }}</p><button type="button" class="button secondary" @click="loadRecords(true)">重新加载</button>
        </div>
        <template v-else>
          <p v-if="error" class="inline-alert" role="alert">{{ error }}</p>
          <div v-if="overview && visibleGroups.length" class="library-books">
            <div v-for="(group, index) in visibleGroups" :key="group.type" class="library-book-shell">
            <RouterLink class="library-book" :to="typeLocation(group.type)">
              <span class="library-book-index" aria-hidden="true">{{ String(index + 1).padStart(2, '0') }}</span>
              <span class="library-book-icon" :class="`book-tone-${index % 4}`">
                <svg viewBox="0 0 32 40" aria-hidden="true"><path d="M8 2h20a2 2 0 0 1 2 2v32H8a5 5 0 0 1-5-5V7a5 5 0 0 1 5-5Z" fill="currentColor"/><path d="M9 3v32M14 10h10" stroke="white" stroke-opacity=".65" stroke-width="1.5"/><path d="M8 36h22v2H8a5 5 0 0 1-5-5" fill="none" stroke="currentColor" stroke-width="2"/></svg>
              </span>
              <span class="library-book-copy"><strong :title="group.label">{{ group.label }}</strong><span>{{ group.count }} 篇记录<span class="book-meta-divider">·</span>{{ group.latest.replaceAll('-', '.') }}</span></span>
              <span class="library-book-arrow" aria-hidden="true">↗</span>
            </RouterLink>
            <button v-if="!auth.readOnly" type="button" class="library-book-rename" :aria-label="`修改“${group.label}”类型`" :disabled="loading || renaming" @click="openTypeRename(group.type)">修改</button>
            </div>
          </div>
          <div v-else-if="!overview && pageRecords.length" class="library-records">
            <div class="library-row library-table-heading" aria-hidden="true"><span>标题</span><span>可见范围</span><span>记录日期</span><span>操作</span></div>
            <article v-for="record in pageRecords" :key="record.recordId" class="library-row library-record">
              <div class="library-record-copy">
                <RouterLink class="library-record-title" :title="record.title || '没有标题的一天'" :to="{ path: `/records/${record.recordId}`, query: route.query }">
                  <svg viewBox="0 0 20 22" aria-hidden="true"><path d="M4 1h8l5 5v15H4Z"/><path d="M12 1v6h5M7 11h7M7 15h5"/></svg>
                  <span>{{ record.title || '没有标题的一天' }}</span>
                </RouterLink>
                <div class="library-record-meta"><span>{{ formatRecordType(record.recordType) }}</span><span v-if="record.mood">{{ record.mood }}</span><span v-if="record.recallEnabled">首页图文</span><span v-if="record.ragEnabled">允许智能检索</span></div>
              </div>
              <span class="library-visibility" :class="{ 'is-private': record.visibility === 'PRIVATE' }">{{ record.visibility === 'PRIVATE' ? '仅自己' : '公开' }}</span>
              <time class="library-record-date" :datetime="record.recordDate">{{ record.recordDate.replaceAll('-', '.') }}</time>
              <div class="library-record-actions">
                <RouterLink :to="{ path: `/records/${record.recordId}`, query: route.query }">阅读</RouterLink>
                <RouterLink v-if="!auth.readOnly" :to="{ path: `/records/${record.recordId}/edit`, query: route.query }">编辑</RouterLink>
                <button v-if="!auth.readOnly" type="button" :disabled="deletingId !== null" :aria-label="`删除${record.title || '无标题记录'}`" @click="removeRecord(record)">{{ deletingId === record.recordId ? '删除中' : '删除' }}</button>
              </div>
            </article>
          </div>
          <div v-else class="library-state">
            <span class="library-empty-icon" aria-hidden="true">✎</span>
            <h3>{{ searchTerm ? '没有找到匹配的内容' : overview ? '从第一篇记录开始' : '这个类型里还没有记录' }}</h3>
            <p>{{ searchTerm ? '试试其他关键词。' : '写作时填写一个类型，就能在这里拥有自己的册子。' }}</p>
            <RouterLink v-if="!auth.readOnly && !searchTerm" class="library-create" :to="newRecordLocation">写一篇记录</RouterLink>
          </div>
          <nav v-if="!overview && totalPages > 1" class="library-pagination" aria-label="记录分页">
            <span>共 {{ filteredRecords.length }} 篇</span>
            <button type="button" :disabled="currentPage <= 1" @click="goToPage(currentPage - 1)">上一页</button>
            <span>{{ currentPage }} / {{ totalPages }}</span>
            <button type="button" :disabled="currentPage >= totalPages" @click="goToPage(currentPage + 1)">下一页</button>
          </nav>
        </template>
      </div>
    </section>

    <dialog ref="renameDialog" class="library-rename-dialog" aria-labelledby="rename-type-title" @cancel.prevent="closeTypeRename">
      <form @submit.prevent="saveTypeRename">
        <h2 id="rename-type-title">修改写作类型</h2>
        <p>“{{ formatRecordType(managedType) }}”中的 {{ renameMembers.length }} 篇记录会一起修改类型。</p>
        <label for="rename-type-input">类型名称</label>
        <input id="rename-type-input" ref="renameInput" v-model="typeDraft" type="text" autocomplete="off" :disabled="renaming" aria-describedby="rename-type-hint" />
        <p id="rename-type-hint" class="library-rename-hint">{{ mergeTarget ? '该名称已存在，保存后会合并到对应类型。' : '最多 20 字；使用已有名称时，两组记录会合并。' }}</p>
        <p v-if="managedType === 'DIARY' || renameTarget === 'DIARY'" class="library-rename-hint">首页写作足迹会按修改后属于“日记”类型的记录重新统计。</p>
        <p v-if="renameError" class="inline-alert" role="alert">{{ renameError }}</p>
        <div class="library-rename-actions">
          <button type="button" class="button secondary" :disabled="renaming" @click="closeTypeRename">取消</button>
          <button type="submit" class="library-create" :disabled="renaming || !renameMembers.length || renameTarget === managedType">{{ renaming ? '保存中…' : mergeTarget ? '保存并合并' : '保存修改' }}</button>
        </div>
      </form>
    </dialog>
  </div>
</template>

<style scoped>
.corner-app .record-library { max-width: 1280px; padding-block: 48px 40px; }
.library-heading { display: flex; justify-content: space-between; align-items: center; gap: 24px; margin-bottom: 42px; }
.library-eyebrow { margin: 0 0 9px; color: #808776; font-size: 12px; letter-spacing: .2em; }
.library-heading h1 { margin: 0; font-size: clamp(38px, 4vw, 56px); line-height: 1.25; font-weight: 400; }
.library-description { margin: 16px 0 0; color: #7b8272; font-size: 12px; }
.library-create { display: inline-flex; align-items: center; justify-content: center; gap: 7px; min-height: 40px; padding: 0 17px; border-radius: 2px; background: #4b5c47; color: #fff; font-size: 12px; white-space: nowrap; text-decoration: none; }
.library-create:hover { background: #3f503b; }
.library-workspace { display: grid; grid-template-columns: 205px minmax(0, 1fr); min-height: 470px; border-top: 1px solid #a6a595; border-bottom: 1px solid #d4d0c3; background: transparent; }
.library-sidebar { padding: 30px 24px 30px 0; border-right: 1px solid #d4d0c3; background: transparent; }
.library-sidebar-title { margin: 0 12px 20px; color: #596151; font-size: 13px; font-weight: 600; }
.library-navigation { display: flex; flex-direction: column; gap: 4px; }
.library-navigation a { display: flex; align-items: center; gap: 10px; height: 40px; padding: 0 12px; border-radius: 2px; color: #68715e; text-decoration: none; font-size: 12px; }
.library-navigation a:hover { background: #e7ece1; }
.library-navigation a.is-active { background: #dfe7db; color: #34482f; }
.library-navigation a > span { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.library-navigation small { margin-left: auto; color: #909985; font-size: 12px; }
.library-navigation svg, .library-search svg { flex-shrink: 0; width: 16px; height: 16px; fill: none; stroke: currentColor; stroke-width: 1.25; }
.library-nav-label { margin: 26px 12px 8px; color: #939b89; font-size: 10px; letter-spacing: .1em; }
.library-sidebar-note { margin: 30px 12px 0; color: #949c8b; font-size: 11px; line-height: 1.9; }
.library-content { min-width: 0; padding: 30px 0 38px 36px; }
.library-toolbar { display: flex; align-items: center; justify-content: space-between; gap: 20px; min-height: 42px; margin-bottom: 32px; }
.library-toolbar h2 { display: flex; align-items: baseline; gap: 12px; margin: 0; color: #394333; font-family: var(--inner-serif); font-size: 27px; font-weight: 500; overflow-wrap: anywhere; }
.library-toolbar h2 span { color: #929988; font-size: 11px; font-weight: 400; white-space: nowrap; }
.library-type-title { display: flex; flex-wrap: wrap; align-items: center; gap: 12px; }
.library-rename-type, .library-book-rename { padding: 4px 6px; border: 0; border-radius: 4px; color: #7e8c72; background: transparent; font-size: 12px; white-space: nowrap; cursor: pointer; }
.library-rename-type:hover, .library-book-rename:hover { background: #e7ece1; color: #34482f; }
.library-rename-type:disabled, .library-book-rename:disabled { opacity: .45; cursor: wait; }
.library-breadcrumb { display: flex; gap: 9px; margin: 0 0 10px; color: #989f90; font-size: 12px; overflow-wrap: anywhere; }
.library-breadcrumb a { color: #7b8570; text-decoration: none; }
.library-search { display: flex; flex-shrink: 0; align-items: center; gap: 8px; width: 225px; height: 39px; padding: 0 2px; border-bottom: 1px solid #bfc1ad; color: #8b917b; background: transparent; }
.library-search:focus-within { border-color: #9ba98d; }
.library-search input { min-width: 0; width: 100%; padding: 0; border: 0; outline: 0; color: #4e5e45; background: transparent; font-size: 11px; }
.library-search input::placeholder { color: #9ca392; }
.library-books { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 23px 22px; }
.library-book-shell { position: relative; min-width: 0; }
.library-book-rename { position: absolute; right: 10px; bottom: 8px; }
.library-book { display: flex; align-items: center; gap: 15px; position: relative; min-height: 167px; padding: 40px 18px 38px 22px; border: 1px solid #d3d3c2; border-left: 3px solid #939e7b; background: #eeeee2; text-decoration: none; transition: background-color .35s, border-color .35s, transform .35s cubic-bezier(.22,1,.36,1); }
.library-book:hover { transform: translateY(-3px); border-color: #8f9979; background: #e7e9d9; }
.library-book-icon { flex-shrink: 0; width: 25px; height: 34px; color: #819576; }
.library-book-icon svg { width: 100%; height: 100%; }
.book-tone-1 { color: #899a94; }.book-tone-2 { color: #ac9b77; }.book-tone-3 { color: #a2949c; }
.library-book-copy { display: flex; flex: 1; flex-direction: column; gap: 10px; min-width: 0; }
.library-book-copy strong { overflow: hidden; color: #384030; font-family: var(--inner-serif); font-size: 22px; font-weight: 400; text-overflow: ellipsis; white-space: nowrap; }
.library-book-copy > span { color: #858b75; font-size: 11px; white-space: nowrap; }
.book-meta-divider { padding: 0 7px; }
.library-book-arrow { align-self: flex-start; color: #acb5a2; font-size: 14px; }
.library-row { display: grid; grid-template-columns: minmax(0, 1fr) 64px 90px 110px; align-items: center; gap: 18px; }
.library-table-heading { min-height: 37px; padding: 0 12px; border-bottom: 1px solid #e1e5da; color: #929b86; font-size: 12px; }
.library-record { min-height: 95px; padding: 20px 0; border-bottom: 1px solid #e7eade; }
.library-record:hover { background: #f0f4e9a6; }
.library-record-copy { min-width: 0; }
.library-record-title { display: flex; align-items: center; gap: 11px; min-width: 0; color: #394432; text-decoration: none; font-size: 13px; }
.library-record-title:hover { color: #283f21; }
.library-record-title svg { flex-shrink: 0; width: 15px; height: 18px; fill: none; stroke: #99a58e; stroke-width: 1.2; }
.library-record-title > span { display: -webkit-box; overflow: hidden; -webkit-box-orient: vertical; -webkit-line-clamp: 2; line-height: 1.7; }
.library-record-meta { display: flex; flex-wrap: wrap; gap: 12px; margin: 8px 0 0 26px; color: #939980; font-size: 11px; }
.library-visibility { color: #8e9c83; font-size: 12px; }
.library-visibility.is-private { color: #a49177; }
.library-record-date { color: #929b87; font-size: 12px; font-variant-numeric: tabular-nums; }
.library-record-actions { display: flex; justify-content: flex-end; gap: 11px; }
.library-record-actions a, .library-record-actions button { padding: 3px 0; border: 0; color: #7e8c72; background: none; text-decoration: none; font-size: 12px; white-space: nowrap; cursor: pointer; }
.library-record-actions button { color: #a29987; }
.library-record-actions button:disabled { opacity: .45; cursor: wait; }
.library-state { display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 13px; min-height: 330px; color: #89947d; text-align: center; font-size: 12px; }
.library-state h3 { margin: 0; color: #56654b; font-size: 16px; font-weight: 400; }
.library-state p { margin: 0 0 6px; line-height: 1.8; }
.library-empty-icon { color: #a9b49e; font-size: 32px; }
.library-pagination { display: flex; align-items: center; justify-content: flex-end; gap: 16px; margin-top: 24px; color: #8c9780; font-size: 11px; }
.library-pagination > span:first-child { margin-right: auto; }
.library-pagination button { padding: 5px 10px; border: 1px solid #dce2d4; border-radius: 4px; color: #6a7a5d; background: #fff8; cursor: pointer; }
.library-pagination button:disabled { opacity: .4; cursor: default; }
.library-rename-dialog { width: min(440px, calc(100vw - 32px)); max-height: calc(100dvh - 40px); padding: 28px; border: 1px solid #dce2d4; border-radius: 3px; color: #4e5e45; background: #f9faf6; box-shadow: 0 20px 80px #26301b30; }
.library-rename-dialog::backdrop { background: #26301b55; }
.library-rename-dialog h2 { margin: 0 0 15px; font-family: var(--inner-serif); font-size: 27px; font-weight: 400; }
.library-rename-dialog p { margin: 0 0 20px; font-size: 12px; line-height: 1.8; overflow-wrap: anywhere; }
.library-rename-dialog label { display: block; margin-bottom: 8px; font-size: 12px; }
.library-rename-dialog input { box-sizing: border-box; width: 100%; padding: 10px 12px; border: 1px solid #cfd8c5; border-radius: 2px; outline-color: #839875; color: #34482f; background: #fff; font-size: 14px; }
.library-rename-dialog .library-rename-hint { margin: 9px 0 0; color: #8b957e; font-size: 11px; }
.library-rename-dialog .inline-alert { margin-top: 16px; }
.library-rename-actions { display: flex; justify-content: flex-end; gap: 10px; margin-top: 25px; }
.library-rename-actions .library-create { border: 0; cursor: pointer; }
.library-rename-actions button:disabled { opacity: .45; cursor: default; }

.library-book-index { position: absolute; top: 13px; left: 21px; color: #969b84; font-family: Georgia, serif; font-style: italic; font-size: 14px; }
.library-book-shell:nth-child(4n+2) .library-book { background: #e9ece6; border-left-color: #899994; }
.library-book-shell:nth-child(4n+3) .library-book { background: #eee8dc; border-left-color: #ac9c7b; }
.library-book-shell:nth-child(4n+4) .library-book { background: #eae6e5; border-left-color: #a3959d; }
.library-book-arrow { position: absolute; right: 17px; top: 14px; font-size: 17px; transition: transform .35s; }
.library-book:hover .library-book-arrow { transform: translate(2px, -2px); }
.library-sidebar-title { font-family: var(--inner-serif); font-size: 18px; font-weight: 400; }
.library-navigation a { position: relative; min-height: 43px; border-radius: 0; font-size: 13px; transition: color .25s, background-color .25s; }
.library-navigation a::before { content: ''; position: absolute; inset: 11px auto 11px 0; width: 2px; background: #6b7559; transform: scaleY(0); transition: transform .3s cubic-bezier(.22,1,.36,1); }
.library-navigation a.is-active::before { transform: scaleY(1); }
.library-record-title { font-size: 15px; }
.library-record-actions a, .library-record-actions button { font-size: 11px; }
.library-record-meta, .library-book-copy > span { font-size: 10px; }
.library-record { transition: background-color .25s; }
.corner-inner .library-search input { min-height: 38px; border: 0; background: transparent; outline: 0; font-size: 12px; }
.library-rename-type, .library-book-rename { background: transparent; font-size: 11px; }

@media (max-width: 1200px) { .library-books { grid-template-columns: repeat(2, minmax(0, 1fr)); }.library-workspace { grid-template-columns: 185px minmax(0, 1fr); }.library-content { padding: 24px; } }
@media (max-width: 900px) { .library-toolbar { align-items: flex-start; flex-direction: column; }.library-search { width: 100%; }.library-row { grid-template-columns: minmax(0, 1fr) 50px 100px; gap: 10px; }.library-record-date, .library-table-heading > span:nth-child(3) { display: none; }.library-book { gap: 12px; padding: 17px 13px; }.library-book-copy > span { font-size: 10px; } }
@media (max-width: 650px) {
  .corner-app .record-library { padding-block: 26px 50px; }.library-heading { gap: 12px; margin-bottom: 24px; }.library-heading h1 { font-size: 34px; }.library-heading .library-create { min-height: 36px; padding-inline: 12px; font-size: 12px; }.library-description { font-size: 12px; }
  .library-workspace { display: block; border-radius: 0; }.library-sidebar { padding: 14px 0; border-right: 0; border-bottom: 1px solid #e0e3d9; }.library-sidebar-title, .library-nav-label, .library-sidebar-note { display: none; }.library-navigation { flex-direction: row; overflow-x: auto; gap: 5px; }.library-navigation a { flex-shrink: 0; height: 34px; padding-inline: 10px; }.library-navigation small { margin-left: 3px; }
  .library-content { padding: 24px 0; }.library-books { grid-template-columns: minmax(0, 1fr); gap: 11px; }.library-book { min-height: 130px; padding: 38px 18px 32px; }.library-book-copy > span { font-size: 12px; }.library-table-heading { display: none; }.library-row { grid-template-columns: minmax(0, 1fr) 48px; gap: 8px; }.library-record { padding-inline: 4px; }.library-record-actions { grid-column: 1 / -1; margin-top: 2px; }.library-pagination { gap: 10px; font-size: 12px; }
}
@media (prefers-reduced-motion: reduce) { .library-book { transition: none; }.library-book:hover { transform: none; } }
</style>
