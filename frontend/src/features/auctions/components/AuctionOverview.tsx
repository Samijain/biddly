import EditRounded from '@mui/icons-material/EditRounded'
import RocketLaunchRounded from '@mui/icons-material/RocketLaunchRounded'
import StorefrontRounded from '@mui/icons-material/StorefrontRounded'
import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Card from '@mui/material/Card'
import CardContent from '@mui/material/CardContent'
import Chip from '@mui/material/Chip'
import Container from '@mui/material/Container'
import Link from '@mui/material/Link'
import Skeleton from '@mui/material/Skeleton'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'
import { Link as RouterLink } from 'react-router'

import { EmptyState } from '../../../components/EmptyState'
import { formatDateTime, formatPrice } from '../../../lib/format'
import { groupByStatus, priceLabel } from '../auctionDisplay'
import { usePublishAuction } from '../hooks'
import type { Auction } from '../types'
import { WinnerChip } from './WinnerChip'

interface AuctionOverviewProps {
  title: string
  subtitle: string
  emptyTitle: string
  emptyDescription: string
  auctions: Auction[] | undefined
  error: Error | null
  /** Drafts get Edit and Publish only for their own seller: the server refuses anyone else (R1). */
  viewerId: number
  /** "All auctions" lists many sellers, so each row names its seller. */
  showSeller: boolean
}

/** "My auctions" and the admins' "All auctions": auctions grouped by status, drafts first. */
export function AuctionOverview({ title, subtitle, emptyTitle, emptyDescription, auctions, error, viewerId, showSeller }: AuctionOverviewProps) {
  const publish = usePublishAuction()

  return (
    <Container maxWidth="md" sx={{ py: { xs: 4, md: 6 } }}>
      <Stack spacing={1} sx={{ mb: 4 }}>
        <Typography variant="h3" component="h1">
          {title}
        </Typography>
        <Typography color="text.secondary">{subtitle}</Typography>
      </Stack>

      {publish.error && <Alert severity="error" sx={{ mb: 3 }}>{publish.error.message}</Alert>}

      {error ? (
        <Alert severity="error">{error.message}</Alert>
      ) : !auctions ? (
        <Stack spacing={2}>
          {[0, 1, 2].map((i) => (
            <Skeleton key={i} variant="rounded" height={96} />
          ))}
        </Stack>
      ) : auctions.length === 0 ? (
        <EmptyState icon={<StorefrontRounded />} title={emptyTitle} description={emptyDescription} />
      ) : (
        <Stack spacing={4}>
          {groupByStatus(auctions).map((group) => (
            <Stack key={group.status} spacing={2} component="section">
              <Typography variant="h6" component="h2">
                {group.title} ({group.auctions.length})
              </Typography>
              {group.auctions.map((auction) => (
                <AuctionRow
                  key={auction.id}
                  auction={auction}
                  showSeller={showSeller}
                  canManage={auction.seller.id === viewerId}
                  publishing={publish.isPending && publish.variables === auction.id}
                  onPublish={() => publish.mutate(auction.id)}
                />
              ))}
            </Stack>
          ))}
        </Stack>
      )}
    </Container>
  )
}

interface AuctionRowProps {
  auction: Auction
  showSeller: boolean
  canManage: boolean
  publishing: boolean
  onPublish: () => void
}

function AuctionRow({ auction, showSeller, canManage, publishing, onPublish }: AuctionRowProps) {
  const ended = auction.status === 'COMPLETED'
  return (
    <Card
      variant="outlined"
      sx={ended && auction.leadingBidder ? { borderLeft: 4, borderLeftColor: 'success.main' } : undefined}
    >
      <CardContent sx={{ p: 2.5 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ justifyContent: 'space-between', alignItems: { sm: 'center' } }}>
          <Box sx={{ minWidth: 0 }}>
            <Stack direction="row" spacing={1} sx={{ alignItems: 'center', mb: 0.5 }}>
              <Link component={RouterLink} to={`/auctions/${auction.id}`} underline="hover" color="inherit" variant="h6" noWrap>
                {auction.title}
              </Link>
              {auction.leadingBidder && auction.status === 'ACTIVE' && <Chip size="small" color="primary" label="Has bids" />}
            </Stack>
            {showSeller && (
              <Typography variant="body2" sx={{ mb: 0.25 }}>
                by <strong>{auction.seller.displayName}</strong>
              </Typography>
            )}
            <Typography variant="body2" color="text.secondary">
              {formatDateTime(auction.startTime)} to {formatDateTime(auction.endTime)} · {priceLabel(auction)}{' '}
              <strong>{formatPrice(auction.currentPrice)}</strong>
            </Typography>
          </Box>
          {ended && <WinnerChip auction={auction} />}
          {auction.status === 'DRAFT' && canManage && (
            <Stack direction="row" spacing={1} sx={{ flexShrink: 0 }}>
              <Button color="inherit" startIcon={<EditRounded />} component={RouterLink} to={`/auctions/${auction.id}/edit`}>
                Edit
              </Button>
              <Button variant="contained" startIcon={<RocketLaunchRounded />} loading={publishing} onClick={onPublish}>
                Publish
              </Button>
            </Stack>
          )}
        </Stack>
      </CardContent>
    </Card>
  )
}
