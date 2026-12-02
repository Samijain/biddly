import { AuctionOverview } from '../features/auctions/components/AuctionOverview'
import { useAllAuctions } from '../features/auctions/hooks'
import { useAuth } from '../features/auth/hooks'

/** Admins only (R35). The link is hidden from everyone else, and the API answers them with 403. */
export function AllAuctionsPage() {
  const { account } = useAuth()
  const { data, error } = useAllAuctions(account!.id)

  return (
    <AuctionOverview
      title="All auctions"
      subtitle="Every seller's auctions in every state, drafts first."
      emptyTitle="No auctions yet"
      emptyDescription="When anyone creates an auction, it shows up here."
      auctions={data}
      error={error}
      viewerId={account!.id}
      showSeller
    />
  )
}
