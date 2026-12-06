import { apiRequest } from './http'
import { readCached, recordPageCacheKey } from './read-cache'

import type { RecordType } from './record-types'
export type { RecordType } from './record-types'
export { formatRecordType, normalizeRecordType, recordTypeLabels } from './record-types'
export type RecordVisibility = 'PUBLIC' | 'PRIVATE'

export interface PersonalRecord {
  visibility: RecordVisibility
  recordId: number
  recordType: RecordType
  title: string | null
  content: string
  recordDate: string
  mood: string | null
  recallEnabled: boolean
  ragEnabled: boolean
  version: number
  createdAt: string
  updatedAt: string
  coverImageKey?: string | null
  homeExcerpt?: string | null
  imageUrl?: string | null
}

export interface RecordPage {
  items: RecordListItem[]
  page: number
  pageSize: number
  total: number
  totalPages: number
}

export interface RecordListItem {
  visibility: RecordVisibility
  recordId: number
  recordType: RecordType
  title: string | null
  content?: string
  excerpt?: string | null
  recordDate: string | null
  mood: string | null
  recallEnabled: boolean
  ragEnabled: boolean
  version: number
  createdAt?: string
  updatedAt?: string
}

export interface RecallRecord {
  recordId: number
  recordType: RecordType
  title: string | null
  excerpt: string
  recordDate: string
  mood: string | null
}

export interface RecordActivityDay {
  recordDate: string
  recordCount: number
}

export interface RecordActivity {
  startDate: string
  endDate: string
  totalRecords: number
  activeDays: number
  days: RecordActivityDay[]
}

export interface RecordInput {
  visibility?: RecordVisibility
  recordType: RecordType
  title: string | null
  content: string
  recordDate: string
  mood: string | null
  recallEnabled: boolean
  ragEnabled: boolean
  coverImageKey?: string | null
  homeExcerpt?: string | null
}

export interface UpdateRecordInput extends RecordInput {
  version: number
}

export async function createRecord(input: RecordInput): Promise<PersonalRecord> {
  return apiRequest<PersonalRecord>('/api/records', {
    method: 'POST',
    body: JSON.stringify(input),
  })
}

export async function getRecords(page = 1, pageSize = 12, recordType = '', fresh = false): Promise<RecordPage> {
  const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
  if (recordType) params.set('recordType', recordType)
  return readCached(recordPageCacheKey(page, pageSize, recordType), 60_000,
    () => apiRequest<RecordPage>(`/api/records?${params.toString()}`), fresh)
}

export function getRecordLibrary(fresh = false): Promise<RecordListItem[]> {
  return readCached('records:library', 60_000, async () => {
    // 类型目录必须覆盖全部分页；复用现有摘要接口及其用户、可见性过滤，不读取正文。
    const first = await getRecords(1, 100, '', fresh)
    const items = [...first.items]
    for (let page = 2; page <= first.totalPages; page += 1) {
      items.push(...(await getRecords(page, 100, '', fresh)).items)
    }
    return items
  }, fresh)
}

export async function getRecord(recordId: number, fresh = false): Promise<PersonalRecord> {
  return readCached(`record:${recordId}`, 60_000,
    () => apiRequest<PersonalRecord>(`/api/records/${recordId}`), fresh)
}

export async function updateRecord(recordId: number, input: UpdateRecordInput): Promise<PersonalRecord> {
  return apiRequest<PersonalRecord>(`/api/records/${recordId}`, {
    method: 'PUT',
    body: JSON.stringify(input),
  })
}

export async function deleteRecord(recordId: number, version: number): Promise<void> {
  return apiRequest<void>(`/api/records/${recordId}?version=${version}`, { method: 'DELETE' })
}

export function renameRecordType(sourceType: string, targetType: string, records: RecordListItem[]): Promise<{ recordType: string; updatedRecords: number }> {
  return apiRequest('/api/records/types', {
    method: 'PUT',
    body: JSON.stringify({ sourceType, targetType, records: records.map(({ recordId, version }) => ({ recordId, version })) }),
  })
}

export async function getRecallRecords(limit = 10): Promise<RecallRecord[]> {
  return apiRequest<RecallRecord[]>(`/api/records/recalls?limit=${limit}`)
}

export async function getRecordActivity(
  startDate: string,
  endDate: string,
  recordType: RecordType = 'DIARY',
): Promise<RecordActivity> {
  const params = new URLSearchParams({ startDate, endDate, recordType })
  return readCached(`activity:${params.toString()}`, 60_000,
    () => apiRequest<RecordActivity>(`/api/records/activity?${params.toString()}`))
}

export function getWritingActivity(startDate: string, endDate: string): Promise<RecordActivity> {
  const params = new URLSearchParams({ startDate, endDate })
  return apiRequest<RecordActivity>(`/api/records/writing-activity?${params}`)
}

export interface HomeArticle {
  recordId: number
  title: string | null
  excerpt: string
  imageUrl: string
  createdAt: string
}

export function getHomeArticles(page: number, signal?: AbortSignal): Promise<{ items: HomeArticle[]; page: number; hasMore: boolean }> {
  // 带页面取消信号的请求不合并，避免一个组件卸载时取消其他调用者的共享请求。
  return readCached(`home:${page}`, 60_000,
    () => apiRequest<{ items: HomeArticle[]; page: number; hasMore: boolean }>(`/api/records/home-feed?page=${page}`, { signal }),
    false, !signal)
}

export function uploadRecordImage(file: File, signal: AbortSignal): Promise<{ imageKey: string; imageUrl: string }> {
  const body = new FormData()
  body.append('file', file)
  // 原图可能较大，不继承普通 JSON 请求的八秒超时；离开编辑页仍可取消。
  return apiRequest('/api/records/images', { method: 'POST', body, signal })
}

export function formatRecordDate(value: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(value)
  if (!match) return value
  const [, year, month, day] = match
  return `${year}年${Number(month)}月${Number(day)}日`
}

export function todayInLocalTime(): string {
  const now = new Date()
  const year = now.getFullYear()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${year}-${month}-${day}`
}
