import { apiRequest } from './http'

export interface FundWatch {
  fundCode: string; name: string; enabled: boolean; createdAt: string
  lastError: string | null; lastCheckedAt: string | null; reportDate: string | null
  version: number | null; summary: string | null; fundType: string | null; publishedAt: string | null
}
export interface FundSource { id: string; title: string; publisher: string; url: string; publishedOn?: string; dataAsOf?: string }
export interface FundNavPoint { date: string; nav: number; dailyChangePct?: number; returnIndex?: number }
export interface FundHolding {
  securityCode: string; name: string; market: 'CN' | 'HK' | 'US' | 'OTHER'
  relation: 'DIRECT' | 'INDIRECT' | 'INDEX'; weight?: number; weightScope: 'FUND' | 'TARGET_FUND' | 'INDEX'
  viaFundCode?: string; sourceId: string
}
export interface FundMetric { label: string; value: number; unit: string; period: string; basis: string; previousValue?: number }
export interface FundEvent {
  id: string; title: string; kind: 'NEWS' | 'EARNINGS' | 'ANNOUNCEMENT'; attention: 'IMPORTANT' | 'WATCH' | 'GENERAL'
  publishedOn: string; eventOn?: string; companyCodes: string[]; sourceIds: string[]
  facts: string; impact: string; uncertainty: string; metrics: FundMetric[]
}
export interface FundReportData {
  fundName: string; fundType: string; reportDate: string; dataCutoff: string; summary: string
  holdingsAsOf: string; holdingsPublishedOn: string; coverage: string; status: 'COMPLETE' | 'PARTIAL'
  holdings: FundHolding[]; sources: FundSource[]; events: FundEvent[]; observations: string[]; limitations: string[]
  navHistory: FundNavPoint[]; navSourceId?: string; navCurrency?: string; returnSourceId?: string
}
export interface FundReport { fundCode: string; reportDate: string; version: number; updatedAt: string; data: FundReportData }
export interface FundContext { fund: FundWatch; report: FundReport | null; dates: string[] }
export const listFunds = () => apiRequest<FundWatch[]>('/api/funds')
export const addFund = (fundCode: string, name: string) => apiRequest<FundWatch[]>('/api/funds', { method: 'POST', body: JSON.stringify({ fundCode, name }) })
export const readFund = (code: string, date?: string) => apiRequest<FundContext>(`/api/funds/${encodeURIComponent(code)}${date ? `?date=${encodeURIComponent(date)}` : ''}`)
export const toggleFund = (code: string, enabled: boolean) => apiRequest<void>(`/api/funds/${encodeURIComponent(code)}`, { method: 'PATCH', body: JSON.stringify({ enabled }) })
export const removeFund = (code: string) => apiRequest<void>(`/api/funds/${encodeURIComponent(code)}`, { method: 'DELETE' })
