import GavelRounded from '@mui/icons-material/GavelRounded'
import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Card from '@mui/material/Card'
import CardActionArea from '@mui/material/CardActionArea'
import CardContent from '@mui/material/CardContent'
import Chip from '@mui/material/Chip'
import Container from '@mui/material/Container'
import Skeleton from '@mui/material/Skeleton'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'
import { Link as RouterLink } from 'react-router'

import { EmptyState } from '../components/EmptyState'
import { useAuth } from '../features/auth/hooks'
import { useMyBids } from '../features/bids/hooks'
import { myBidOutcome } from '../features/bids/myBidOutcome'
import type { MyBid } from '../features/bids/types'
import { formatDateTime, formatPrice } from '../lib/format'
import { ApiError } from '../lib/http'

/** Only reached through RequireAuth, so there is always an account. */
export function MyBidsPage() {
  const { account } = useAuth()
  const { data: bids, isLoading, error } = useMyBids(account!.id)

  return (
    <Container maxWidth="md" sx={{ py: { xs: 4, md: 6 } }}>
      <Stack spacing={1} sx={{ mb: 4 }}>
        <Typography variant="h3" component="h1">
          My bids
        </Typography>
        <Typography color="text.secondary">Every auction you've bid on, most recent first.</Typography>
      </Stack>

      {error ? (
        <MyBidsError error={error} />
      ) : isLoading || !bids ? (
        <Stack spacing={2}>
          {[0, 1, 2].map((i) => (
            <Skeleton key={i} variant="rounded" height={96} />
          ))}
        </Stack>
      ) : bids.length === 0 ? (
        <EmptyState
          icon={<GavelRounded />}
          title="No bids yet"
          description="When you bid on an auction it shows up here, so you can see whether you're still leading."
          action={
            <Button variant="contained" component={RouterLink} to="/auctions">
              Browse live auctions
            </Button>
          }
        />
      ) : (
        <Stack spacing={2}>
          {bids.map((bid) => (
            <MyBidRow key={bid.auctionId} bid={bid} />
          ))}
        </Stack>
      )}
    </Container>
  )
}

function MyBidRow({ bid }: { bid: MyBid }) {
  const outcome = myBidOutcome(bid)
  return (
    <Card variant="outlined">
      <CardActionArea component={RouterLink} to={`/auctions/${bid.auctionId}`}>
        <CardContent sx={{ p: 2.5 }}>
          <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ justifyContent: 'space-between' }}>
            <Box>
              <Stack direction="row" spacing={1} sx={{ alignItems: 'center', mb: 0.5 }}>
                <Typography variant="h6" component="h2">
                  {bid.title}
                </Typography>
                <Chip size="small" color={outcome.color} label={outcome.label} />
              </Stack>
              <Typography variant="body2" color="text.secondary">
                {bid.status === 'ACTIVE' ? 'Closes' : 'Closed'} {formatDateTime(bid.endTime)} · your last bid{' '}
                {formatDateTime(bid.myLastBidAt)}
              </Typography>
            </Box>
            <Stack spacing={0.5} sx={{ textAlign: { sm: 'right' }, flexShrink: 0 }}>
              <Typography variant="body2" color="text.secondary">
                Your highest: <strong>{formatPrice(bid.myHighestBid)}</strong>
              </Typography>
              <Typography variant="body2" color="text.secondary">
                {bid.status === 'COMPLETED' ? 'Final price' : 'Current'}: <strong>{formatPrice(bid.currentPrice)}</strong>
              </Typography>
            </Stack>
          </Stack>
        </CardContent>
      </CardActionArea>
    </Card>
  )
}

function MyBidsError({ error }: { error: Error }) {
  if (error instanceof ApiError && error.code === 'NOT_IMPLEMENTED') {
    return <Alert severity="info">The server can't list your bids yet. It's one of your backend challenges!</Alert>
  }
  return <Alert severity="error">{error.message}</Alert>
}
