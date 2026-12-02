import CloudOffRounded from '@mui/icons-material/CloudOffRounded'
import SearchOffRounded from '@mui/icons-material/SearchOffRounded'
import Button from '@mui/material/Button'
import Container from '@mui/material/Container'
import Stack from '@mui/material/Stack'
import Tab from '@mui/material/Tab'
import Tabs from '@mui/material/Tabs'
import Typography from '@mui/material/Typography'
import { useDeferredValue, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router'

import { EmptyState } from '../components/EmptyState'
import { AuctionFilters } from '../features/auctions/components/AuctionFilters'
import { AuctionGrid } from '../features/auctions/components/AuctionGrid'
import { filterAuctions } from '../features/auctions/filterAuctions'
import { useAuctions } from '../features/auctions/hooks'
import type { AuctionFilter, AuctionStatus } from '../features/auctions/types'

const initialFilter: AuctionFilter = { search: '', categorySlug: null, sort: 'ENDING_SOON' }

/** The public statuses (R34). The tab lives in the URL, so "Upcoming" can be bookmarked or shared. */
const tabs = [
  { key: 'live', status: 'ACTIVE', title: 'Live auctions', count: (n: number) => `${n} auctions open for bidding right now` },
  { key: 'upcoming', status: 'SCHEDULED', title: 'Upcoming auctions', count: (n: number) => `${n} auctions opening soon` },
  { key: 'ended', status: 'COMPLETED', title: 'Ended auctions', count: (n: number) => `${n} auctions closed` },
] as const satisfies readonly { key: string; status: AuctionStatus; title: string; count: (n: number) => string }[]

export function AuctionsPage() {
  const [searchParams, setSearchParams] = useSearchParams()
  const tab = tabs.find((t) => t.key === searchParams.get('tab')) ?? tabs[0]
  const { data, isLoading, isError, error, refetch } = useAuctions(tab.status)
  const [filter, setFilter] = useState<AuctionFilter>(initialFilter)
  // Typing stays responsive: React filters with the "deferred" value when it has time.
  const deferredFilter = useDeferredValue(filter)

  const visible = useMemo(
    () => (data ? filterAuctions(data.content, deferredFilter) : undefined),
    [data, deferredFilter],
  )

  return (
    <Container maxWidth="lg" sx={{ py: { xs: 4, md: 6 } }}>
      <Stack spacing={1} sx={{ mb: 3 }}>
        <Typography variant="h3" component="h1">
          {tab.title}
        </Typography>
        <Typography color="text.secondary">
          {data ? tab.count(data.totalElements) : 'Finding the best deals for you...'}
        </Typography>
      </Stack>

      <Tabs
        value={tab.key}
        onChange={(_, key: string) => setSearchParams(key === 'live' ? {} : { tab: key })}
        sx={{ mb: 3, borderBottom: 1, borderColor: 'divider' }}
      >
        <Tab value="live" label="Live" />
        <Tab value="upcoming" label="Upcoming" />
        <Tab value="ended" label="Ended" />
      </Tabs>

      <Stack spacing={4}>
        <AuctionFilters value={filter} onChange={setFilter} />

        {isError ? (
          <EmptyState
            icon={<CloudOffRounded />}
            title="We couldn't load auctions"
            description={error.message}
            action={<Button variant="contained" onClick={() => refetch()}>Try again</Button>}
          />
        ) : !isLoading && visible?.length === 0 ? (
          <EmptyState
            icon={<SearchOffRounded />}
            title="No auctions match your filters"
            description="Try a different search term or category."
            action={<Button onClick={() => setFilter(initialFilter)}>Clear filters</Button>}
          />
        ) : (
          <AuctionGrid auctions={visible} loading={isLoading} />
        )}
      </Stack>
    </Container>
  )
}
