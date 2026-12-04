import { apiRequest } from './http'
import type { PersonalRecord } from './records'
import type { Reminder } from './reminders'

export type AgentStatus = 'QUEUED' | 'RUNNING' | 'WAITING_USER' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED'

export interface AgentRun {
  runId: string
  instruction: string
  status: AgentStatus
  result: {
    message?: string
    article?: PersonalRecord
    reminder?: Reminder
    draft?: { title: string; content: string; captureIds: string[] }
  }
  error: string | null
  createdAt: string
  updatedAt: string
}

export interface AgentEvent {
  eventId: number
  type: string
  payload: { status?: AgentStatus; tool?: string; message?: string; result?: { status: string; message?: string } }
  createdAt: string
}

export const listAgentRuns = () => apiRequest<AgentRun[]>('/api/agent/runs')
export const getAgentRun = (id: string) => apiRequest<AgentRun>(`/api/agent/runs/${encodeURIComponent(id)}`)
export const createAgentRun = (instruction: string) => apiRequest<AgentRun>('/api/agent/runs', {
  method: 'POST', body: JSON.stringify({ instruction }),
})
export const sendAgentInput = (id: string, instruction: string) => apiRequest<AgentRun>(`/api/agent/runs/${encodeURIComponent(id)}/input`, {
  method: 'POST', body: JSON.stringify({ instruction }),
})
export const cancelAgentRun = (id: string) => apiRequest<AgentRun>(`/api/agent/runs/${encodeURIComponent(id)}/cancel`, { method: 'POST' })
