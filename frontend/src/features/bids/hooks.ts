import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { auctionKeys } from '../auctions/hooks'
import { fetchBids, fetchMyBids, placeBid } from './api'
import type { BidAttempt } from './bidAttempt'

export const bidKeys = {
  list: (auctionId: number) => [...auctionKeys.detail(auctionId), 'bids'] as const,
  /** The account id is part of the key, so after switching accounts nobody sees the previous user's bids. */
  mine: (accountId: number) => ['myBids', accountId] as const,
  allMine: ['myBids'] as const,
}

export function useBids(auctionId: number) {
  return useQuery({
    queryKey: bidKeys.list(auctionId),
    queryFn: () => fetchBids(auctionId),
    // Same polling as the auction itself, so other people's bids show up. WebSockets replace this in Milestone 7.
    refetchInterval: 5_000,
  })
}

export function useMyBids(accountId: number) {
  return useQuery({
    queryKey: bidKeys.mine(accountId),
    queryFn: fetchMyBids,
    // "Leading" turns into "Outbid" when someone else bids, so keep polling like the auction pages do.
    refetchInterval: 10_000,
  })
}

/**
 * A bid changes the auction's price and leader, and every list that shows it.
 * The bid list sits under the auction's detail key, so invalidating auctionKeys.all refreshes it too.
 * A rejected bid refreshes as well: "too low" or a conflict usually means someone else just bid.
 */
export function usePlaceBid(auctionId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ amount, idempotencyKey }: BidAttempt) => placeBid(auctionId, { amount }, idempotencyKey),
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: auctionKeys.all }),
        queryClient.invalidateQueries({ queryKey: bidKeys.allMine }),
      ]),
  })
}
