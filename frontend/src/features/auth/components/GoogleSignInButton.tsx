import Box from '@mui/material/Box'
import Divider from '@mui/material/Divider'
import { useEffect, useRef } from 'react'

const GIS_SCRIPT = 'https://accounts.google.com/gsi/client'

/** Not a secret: Google shows it to every visitor. Set it in frontend/.env.local (not committed). */
const clientId = import.meta.env.VITE_GOOGLE_CLIENT_ID as string | undefined

let scriptLoading: Promise<void> | null = null

function loadGoogleScript(): Promise<void> {
  scriptLoading ??= new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = GIS_SCRIPT
    script.async = true
    script.onload = () => resolve()
    script.onerror = () => {
      scriptLoading = null
      reject(new Error('Could not load Google sign-in'))
    }
    document.head.appendChild(script)
  })
  return scriptLoading
}

/**
 * Google draws its own button, in its own iframe, and hands us an ID token when the user picks an account.
 * We never see their Google password. Renders nothing when no client ID is configured.
 */
export function GoogleSignInButton({ onCredential }: { onCredential: (idToken: string) => void }) {
  const container = useRef<HTMLDivElement>(null)
  const callback = useRef(onCredential)

  useEffect(() => {
    callback.current = onCredential
  }, [onCredential])

  useEffect(() => {
    if (!clientId) return
    let cancelled = false
    loadGoogleScript()
      .then(() => {
        const google = window.google
        if (cancelled || !google || !container.current) return
        google.accounts.id.initialize({ client_id: clientId, callback: (response) => callback.current(response.credential) })
        google.accounts.id.renderButton(container.current, { theme: 'outline', size: 'large', text: 'continue_with', width: 320 })
      })
      .catch(() => undefined)
    return () => {
      cancelled = true
    }
  }, [])

  if (!clientId) return null
  return (
    <>
      <Divider>or</Divider>
      <Box ref={container} sx={{ display: 'flex', justifyContent: 'center', minHeight: 44 }} />
    </>
  )
}
