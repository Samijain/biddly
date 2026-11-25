import { http } from '../../lib/http'
import type { Bid, MyBid, PlaceBidInput } from './types'

const useMocks = import.meta.env.VITE_USE_MOCKS === 'true'

export async function fetchBids(auctionId: number): Promise<Bid[]> {
  if (useMocks) return []
  return http<Bid[]>(`/api/v1/auctions/${auctionId}/bids`)
}

export async function placeBid(auctionId: number, input: PlaceBidInput, idempotencyKey: string): Promise<Bid> {
  if (useMocks) throw new Error('Bidding needs the real backend. Run `npm run dev` instead of `npm run dev:mock`.')
  return http<Bid>(`/api/v1/auctions/${auctionId}/bids`, {
    method: 'POST',
    body: JSON.stringify(input),
    headers: { 'Idempotency-Key': idempotencyKey },
  })
}

export async function fetchMyBids(): Promise<MyBid[]> {
  if (useMocks) return []
  return http<MyBid[]>('/api/v1/me/bids')
}
