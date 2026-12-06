// 仅保存当前主人会话的可丢弃数据；访客必须重新确认公开性，不落盘私密正文。
const entries = new Map<string, { value: unknown; expires: number }>()
const pending = new Map<string, Promise<unknown>>()
const MAX_ENTRIES = 128
let identity = ''
let owner = false
let generation = 0

export function invalidateContentReads() {
  generation += 1
  entries.clear()
  pending.clear()
}

export function setReadCacheIdentity(userId: number | null, readOnly: boolean) {
  const next = userId === null ? '' : `${userId}:${readOnly ? 'PUBLIC' : 'OWNER'}`
  if (next !== identity) invalidateContentReads()
  identity = next
  owner = userId !== null && !readOnly
}

export function peekReadCache<T>(key: string): T | undefined {
  if (!owner) return undefined
  const entry = entries.get(key)
  if (!entry || entry.expires <= Date.now()) {
    entries.delete(key)
    return undefined
  }
  return entry.value as T
}

export function putReadCache<T>(key: string, value: T, ttlMs = 60_000) {
  if (!owner) return
  entries.delete(key)
  entries.set(key, { value, expires: Date.now() + ttlMs })
  while (entries.size > MAX_ENTRIES) entries.delete(entries.keys().next().value!)
}

export async function readCached<T>(key: string, ttlMs: number, loader: () => Promise<T>,
  force = false, coalesce = true): Promise<T> {
  if (!owner) return loader()
  if (!force) {
    const cached = peekReadCache<T>(key)
    if (cached !== undefined) return cached
    if (coalesce && pending.has(key)) return pending.get(key) as Promise<T>
  }
  const startedIdentity = identity
  const startedGeneration = generation
  const request = loader().then((value) => {
    if (identity !== startedIdentity) throw new DOMException('Session changed', 'AbortError')
    // 修改发生在旧 GET 完成前时，不允许旧响应重新写入缓存或覆盖页面。
    if (generation !== startedGeneration) return readCached(key, ttlMs, loader)
    putReadCache(key, value, ttlMs)
    return value
  })
  if (coalesce) pending.set(key, request)
  try {
    return await request
  } finally {
    if (pending.get(key) === request) pending.delete(key)
  }
}

export const recordPageCacheKey = (page: number, pageSize: number, type: string) =>
  `records:${type}:${page}:${pageSize}`
