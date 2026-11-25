import Box from '@mui/material/Box'
import CircularProgress from '@mui/material/CircularProgress'
import { Navigate, Outlet, useLocation } from 'react-router'

import { useAuth } from '../hooks'

/**
 * Pages that only make sense signed in (US-31). Signed-out visitors go to sign-in and come back here afterwards.
 * This is about where people land, not security: the API refuses the same requests without a token anyway.
 */
export function RequireAuth() {
  const { status } = useAuth()
  const location = useLocation()

  // The session is still being restored from the refresh cookie; redirecting now would bounce signed-in users.
  if (status === 'loading') {
    return (
      <Box sx={{ display: 'grid', placeItems: 'center', py: 12 }}>
        <CircularProgress aria-label="Loading" />
      </Box>
    )
  }
  if (status === 'signedOut') {
    return <Navigate to="/sign-in" replace state={{ from: location.pathname + location.search }} />
  }
  return <Outlet />
}
