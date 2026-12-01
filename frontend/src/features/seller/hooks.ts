import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'

import { fetchMe } from '../auth/api'
import { updateAccount } from '../auth/session'
import { decideSellerRequest, fetchSellerRequests, requestSellerAccess } from './api'
import type { SellerDecision } from './types'

export const sellerKeys = {
  me: (accountId: number) => ['me', accountId] as const,
  requests: ['sellerRequests'] as const,
}

/** The account from the server, not the copy from sign-in, so an approval shows up without signing in again. */
export function useMyAccount(accountId: number) {
  return useQuery({
    queryKey: sellerKeys.me(accountId),
    queryFn: async () => {
      const account = await fetchMe()
      updateAccount(account)
      return account
    },
    // While a request is pending, look every so often for the admin's decision.
    refetchInterval: (query) => (query.state.data?.sellerStatus === 'PENDING' ? 15_000 : false),
  })
}

export function useRequestSellerAccess(accountId: number) {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: requestSellerAccess,
    onSuccess: () => queryClient.invalidateQueries({ queryKey: sellerKeys.me(accountId) }),
  })
}

export function useSellerRequests() {
  return useQuery({ queryKey: sellerKeys.requests, queryFn: fetchSellerRequests })
}

/** A decision that fails ("not pending") usually means another admin got there first, so refresh either way. */
export function useDecideSellerRequest() {
  const queryClient = useQueryClient()
  return useMutation({
    mutationFn: ({ userId, decision }: { userId: number; decision: SellerDecision }) => decideSellerRequest(userId, decision),
    onSettled: () => queryClient.invalidateQueries({ queryKey: sellerKeys.requests }),
  })
}
