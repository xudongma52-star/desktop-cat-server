import { apiRequest } from './http'

interface Entry {
  recordId: number
  title: string
  weekly: number
  total: number
}

export interface WeeklyBoard {
  weekStart: string
  entries: Entry[]
}

let capability: Promise<boolean> | undefined
export function hasRecommendations(): Promise<boolean> {
  capability ??= apiRequest<boolean>('/api/recommendations/enabled').catch(() => {
    capability = undefined
    return false
  })
  return capability
}

export function getWeeklyBoard() {
  return apiRequest<WeeklyBoard>('/api/recommendations/weekly', { cache: 'no-store' })
}

export function recommendArticle(recordId: number) {
  return apiRequest<void>(`/api/recommendations/articles/${recordId}`, { method: 'POST' }, { invalidatesContent: false })
}
