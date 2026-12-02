import { http } from '../../lib/http'
import { mockAuctions, mockCategories } from './mockAuctions'
import type { Auction, AuctionInput, AuctionStatus, CategorySummary, PageResponse } from './types'

const useMocks = import.meta.env.VITE_USE_MOCKS === 'true'

const delay = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms))

export async function fetchAuctions(status: AuctionStatus = 'ACTIVE'): Promise<PageResponse<Auction>> {
  if (useMocks) {
    await delay(400)
    const content = mockAuctions.filter((a) => a.status === status)
    return { content, page: 0, size: content.length, totalElements: content.length, totalPages: 1 }
  }
  return http<PageResponse<Auction>>(`/api/v1/auctions?status=${status}&size=50`)
}

export async function fetchAuction(id: number): Promise<Auction> {
  if (useMocks) {
    await delay(300)
    const found = mockAuctions.find((a) => a.id === id)
    if (!found) throw new Error(`Auction ${id} was not found.`)
    return found
  }
  return http<Auction>(`/api/v1/auctions/${id}`)
}

/** The signed-in seller's own auctions in every status, drafts included (R33). */
export async function fetchMyAuctions(): Promise<Auction[]> {
  if (useMocks) return []
  return http<Auction[]>('/api/v1/me/auctions')
}

/** Every seller's auctions in every status. Admins only (R35); anyone else gets 403. */
export async function fetchAllAuctions(): Promise<Auction[]> {
  if (useMocks) return mockAuctions
  return http<Auction[]>('/api/v1/admin/auctions')
}

export async function createAuction(input: AuctionInput): Promise<Auction> {
  if (useMocks) throw new Error('Creating auctions needs the real backend. Run `npm run dev` instead of `npm run dev:mock`.')
  // No sellerId: the server takes the seller from the access token (R29).
  return http<Auction>('/api/v1/auctions', { method: 'POST', body: JSON.stringify(input) })
}

export async function updateAuction(id: number, input: AuctionInput): Promise<Auction> {
  if (useMocks) throw new Error('Editing auctions needs the real backend. Run `npm run dev` instead of `npm run dev:mock`.')
  return http<Auction>(`/api/v1/auctions/${id}`, { method: 'PUT', body: JSON.stringify(input) })
}

export async function publishAuction(id: number): Promise<Auction> {
  if (useMocks) throw new Error('Publishing needs the real backend. Run `npm run dev` instead of `npm run dev:mock`.')
  return http<Auction>(`/api/v1/auctions/${id}/publish`, { method: 'POST' })
}

export async function cancelAuction(id: number): Promise<Auction> {
  if (useMocks) throw new Error('Cancelling needs the real backend. Run `npm run dev` instead of `npm run dev:mock`.')
  return http<Auction>(`/api/v1/auctions/${id}/cancel`, { method: 'POST' })
}

export async function fetchCategories(): Promise<CategorySummary[]> {
  if (useMocks) return mockCategories
  return http<CategorySummary[]>('/api/v1/categories')
}
