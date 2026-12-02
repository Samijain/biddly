import { AuctionOverview } from '../features/auctions/components/AuctionOverview'
import { useMyAuctions } from '../features/auctions/hooks'
import { useAuth } from '../features/auth/hooks'

/** Only reached through RequireAuth, so there is always an account. */
export function MyAuctionsPage() {
  const { account } = useAuth()
  const { data, error } = useMyAuctions(account!.id)

  return (
    <AuctionOverview
      title="My auctions"
      subtitle="Everything you've put up for sale, drafts first."
      emptyTitle="Nothing for sale yet"
      emptyDescription="Your drafts and auctions show up here, so you can come back to publish or check on them."
      auctions={data}
      error={error}
      viewerId={account!.id}
      showSeller={false}
    />
  )
}
