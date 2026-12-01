import InboxRounded from '@mui/icons-material/InboxRounded'
import Alert from '@mui/material/Alert'
import Box from '@mui/material/Box'
import Button from '@mui/material/Button'
import Card from '@mui/material/Card'
import CardContent from '@mui/material/CardContent'
import Container from '@mui/material/Container'
import Skeleton from '@mui/material/Skeleton'
import Stack from '@mui/material/Stack'
import Typography from '@mui/material/Typography'

import { EmptyState } from '../components/EmptyState'
import { useAuth } from '../features/auth/hooks'
import { useDecideSellerRequest, useSellerRequests } from '../features/seller/hooks'
import type { SellerRequest } from '../features/seller/types'
import { formatDateTime } from '../lib/format'
import { ApiError } from '../lib/http'

/** Hidden from non-admins for tidiness only; the server's hasRole("ADMIN") is what actually protects it. */
export function AdminSellerRequestsPage() {
  const { account } = useAuth()

  return (
    <Container maxWidth="md" sx={{ py: { xs: 4, md: 6 } }}>
      <Stack spacing={1} sx={{ mb: 4 }}>
        <Typography variant="h3" component="h1">
          Seller requests
        </Typography>
        <Typography color="text.secondary">People waiting to sell, oldest request first.</Typography>
      </Stack>
      {account?.role === 'ADMIN' ? <RequestQueue /> : <Alert severity="warning">This page is for admins.</Alert>}
    </Container>
  )
}

function RequestQueue() {
  const { data: requests, error } = useSellerRequests()
  const decide = useDecideSellerRequest()

  if (error) return <Alert severity="error">{error.message}</Alert>
  if (!requests) {
    return (
      <Stack spacing={2}>
        {[0, 1, 2].map((i) => (
          <Skeleton key={i} variant="rounded" height={88} />
        ))}
      </Stack>
    )
  }
  return (
    <Stack spacing={2}>
      {decide.error && <DecisionError error={decide.error} />}
      {requests.length === 0 ? (
        <EmptyState icon={<InboxRounded />} title="No requests waiting" description="New seller requests show up here." />
      ) : (
        requests.map((request) => (
          <RequestRow
            key={request.userId}
            request={request}
            busy={decide.isPending && decide.variables?.userId === request.userId}
            onDecide={(decision) => decide.mutate({ userId: request.userId, decision })}
          />
        ))
      )}
    </Stack>
  )
}

function RequestRow({
  request,
  busy,
  onDecide,
}: {
  request: SellerRequest
  busy: boolean
  onDecide: (decision: 'approve' | 'reject') => void
}) {
  return (
    <Card variant="outlined">
      <CardContent sx={{ p: 2.5 }}>
        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} sx={{ justifyContent: 'space-between', alignItems: { sm: 'center' } }}>
          <Box>
            <Typography variant="h6" component="h2">
              {request.displayName}
            </Typography>
            <Typography variant="body2" color="text.secondary">
              {request.email}
              {request.requestedAt && ` · asked ${formatDateTime(request.requestedAt)}`}
            </Typography>
          </Box>
          <Stack direction="row" spacing={1} sx={{ flexShrink: 0 }}>
            <Button color="inherit" disabled={busy} onClick={() => onDecide('reject')}>
              Reject
            </Button>
            <Button variant="contained" loading={busy} onClick={() => onDecide('approve')}>
              Approve
            </Button>
          </Stack>
        </Stack>
      </CardContent>
    </Card>
  )
}

function DecisionError({ error }: { error: Error }) {
  if (error instanceof ApiError && error.code === 'NOT_IMPLEMENTED') {
    return <Alert severity="info">The server can't approve or reject yet. It's one of your backend challenges!</Alert>
  }
  return <Alert severity="error">{error.message}</Alert>
}
