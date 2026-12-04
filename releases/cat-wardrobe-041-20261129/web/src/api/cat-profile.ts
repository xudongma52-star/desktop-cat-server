import { apiRequest } from './http'
export { ApiError } from './http'
export type OutfitId = 'original' | 'red-scarf'

export interface CatProfile {
  profileId: number
  catName: string
  version: number
  updatedAt: string
  outfitId?: OutfitId
}

export async function getCatProfile(): Promise<CatProfile> {
  return apiRequest<CatProfile>('/api/cat/profile')
}

export async function updateCatName(profile: CatProfile, catName: string): Promise<CatProfile> {
  return apiRequest<CatProfile>('/api/cat/profile/name', {
    method: 'PATCH',
    body: JSON.stringify({ profileId: profile.profileId, catName, version: profile.version }),
  })
}

export function updateCatOutfit(profile: CatProfile, outfitId: OutfitId): Promise<CatProfile> {
  return apiRequest<CatProfile>('/api/cat/profile/outfit', {
    method: 'PATCH',
    body: JSON.stringify({ profileId: profile.profileId, version: profile.version, outfitId }),
  })
}
