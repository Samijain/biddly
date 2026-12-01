import type { Account, TokenResponse } from './types'

const account: Account = {
  id: 7,
  displayName: 'Priya Shah',
  email: 'priya@example.com',
  role: 'USER',
  sellerStatus: 'NONE',
  createdAt: '2026-11-23T10:00:00Z',
}
const credentials = { email: 'priya@example.com', password: 'correct-horse-42' }

function jsonResponse(status: number, body?: unknown): Response {
  return new Response(body === undefined ? null : JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

/** A new one per call: a Response body can only be read once, and the expiry has to move with the clock. */
function signedIn(): Response {
  const tokens: TokenResponse = { accessToken: 'access-1', tokenType: 'Bearer', expiresAt: new Date(Date.now() + 15 * 60_000).toISOString(), account }
  return jsonResponse(200, tokens)
}

function unauthorized(code: string): Response {
  return jsonResponse(401, { code, message: 'No', timestamp: '', fieldErrors: {} })
}

/** session.ts keeps module state, so every test imports a fresh copy. */
async function freshModules() {
  vi.resetModules()
  const session = await import('./session')
  const { http } = await import('../../lib/http')
  return { session, http }
}

function headersOf(call: unknown[] | undefined): Record<string, string> {
  return ((call?.[1] as RequestInit | undefined)?.headers ?? {}) as Record<string, string>
}

describe('session', () => {
  const fetchMock = vi.fn<typeof fetch>()

  beforeEach(() => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('signs in, then sends the access token with later requests', async () => {
    const { session, http } = await freshModules()
    fetchMock.mockResolvedValueOnce(signedIn()).mockResolvedValueOnce(jsonResponse(200, []))

    await session.signIn(credentials)
    await http('/api/v1/auctions')

    expect(session.getAuthState()).toEqual({ status: 'signedIn', account })
    expect(headersOf(fetchMock.mock.calls[1])['Authorization']).toBe('Bearer access-1')
  })

  it('signs in with a Google ID token and starts the same session', async () => {
    const { session, http } = await freshModules()
    fetchMock.mockResolvedValueOnce(signedIn()).mockResolvedValueOnce(jsonResponse(200, []))

    await session.signInWithGoogle('google-id-token')
    await http('/api/v1/auctions')

    const [url, init] = fetchMock.mock.calls[0] ?? []
    expect(url).toBe('/api/v1/auth/google')
    expect(init?.body).toBe('{"idToken":"google-id-token"}')
    expect(session.getAuthState()).toEqual({ status: 'signedIn', account })
    expect(headersOf(fetchMock.mock.calls[1])['Authorization']).toBe('Bearer access-1')
  })

  it('refreshes only once when asked twice at the same moment', async () => {
    const { session } = await freshModules()
    fetchMock.mockImplementation(async () => signedIn())

    await Promise.all([session.restoreSession(), session.restoreSession(), session.refreshSession()])

    expect(fetchMock).toHaveBeenCalledTimes(1)
    expect(session.getAuthState().status).toBe('signedIn')
  })

  it('never sends the access token to the auth endpoints', async () => {
    const { session } = await freshModules()
    fetchMock.mockImplementation(async () => signedIn())

    await session.signIn(credentials)
    await session.refreshSession()

    expect(headersOf(fetchMock.mock.calls[1])['Authorization']).toBeUndefined()
  })

  it('ends up signed out when there is no session to restore', async () => {
    const { session, http } = await freshModules()
    fetchMock.mockResolvedValueOnce(unauthorized('INVALID_REFRESH_TOKEN')).mockResolvedValueOnce(jsonResponse(200, []))

    await session.restoreSession()
    await http('/api/v1/auctions')

    expect(session.getAuthState()).toEqual({ status: 'signedOut', account: null })
    expect(headersOf(fetchMock.mock.calls[1])['Authorization']).toBeUndefined()
  })

  it('refreshes by itself a minute before the access token expires', async () => {
    const { session } = await freshModules()
    fetchMock.mockImplementation(async () => signedIn())
    await session.signIn(credentials)

    await vi.advanceTimersByTimeAsync(14 * 60_000)

    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual(['/api/v1/auth/login', '/api/v1/auth/refresh'])
  })

  it('renews a refused access token and sends the request again, once', async () => {
    const { session, http } = await freshModules()
    fetchMock
      .mockResolvedValueOnce(signedIn())
      .mockResolvedValueOnce(unauthorized('INVALID_ACCESS_TOKEN'))
      .mockResolvedValueOnce(signedIn())
      .mockResolvedValueOnce(jsonResponse(201, { id: 1 }))
    await session.signIn(credentials)

    const bid = await http('/api/v1/auctions/5/bids', { method: 'POST', body: '{"amount":100}', headers: { 'Idempotency-Key': 'k-1' } })

    expect(bid).toEqual({ id: 1 })
    expect(fetchMock.mock.calls.map((call) => call[0])).toEqual([
      '/api/v1/auth/login',
      '/api/v1/auctions/5/bids',
      '/api/v1/auth/refresh',
      '/api/v1/auctions/5/bids',
    ])
    expect(headersOf(fetchMock.mock.calls[3])['Idempotency-Key']).toBe('k-1')
  })

  it('gives up when the retry is refused too', async () => {
    const { session, http } = await freshModules()
    fetchMock
      .mockResolvedValueOnce(signedIn())
      .mockResolvedValueOnce(unauthorized('INVALID_ACCESS_TOKEN'))
      .mockResolvedValueOnce(signedIn())
      .mockResolvedValueOnce(unauthorized('INVALID_ACCESS_TOKEN'))
    await session.signIn(credentials)

    await expect(http('/api/v1/me/bids')).rejects.toMatchObject({ status: 401 })
    expect(fetchMock).toHaveBeenCalledTimes(4)
  })

  it('signs out when the session cannot be renewed', async () => {
    const { session, http } = await freshModules()
    fetchMock
      .mockResolvedValueOnce(signedIn())
      .mockResolvedValueOnce(unauthorized('INVALID_ACCESS_TOKEN'))
      .mockResolvedValueOnce(unauthorized('INVALID_REFRESH_TOKEN'))
    await session.signIn(credentials)

    await expect(http('/api/v1/me/bids')).rejects.toMatchObject({ code: 'INVALID_ACCESS_TOKEN' })
    expect(session.getAuthState().status).toBe('signedOut')
    expect(fetchMock).toHaveBeenCalledTimes(3)
  })

  it('does not try to renew when no token was sent', async () => {
    const { http } = await freshModules()
    fetchMock.mockResolvedValueOnce(unauthorized('UNAUTHENTICATED'))

    await expect(http('/api/v1/me/bids')).rejects.toMatchObject({ code: 'UNAUTHENTICATED' })
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('takes a fresher copy of the signed-in account, but not someone else’s', async () => {
    const { session } = await freshModules()
    fetchMock.mockResolvedValueOnce(signedIn())
    await session.signIn(credentials)

    session.updateAccount({ ...account, sellerStatus: 'APPROVED' })
    session.updateAccount({ ...account, id: 99, displayName: 'Someone else' })

    expect(session.getAuthState().account).toEqual({ ...account, sellerStatus: 'APPROVED' })
  })

  it('signs out locally even if the server cannot be reached', async () => {
    const { session } = await freshModules()
    fetchMock.mockResolvedValueOnce(signedIn()).mockRejectedValueOnce(new TypeError('Failed to fetch'))
    await session.signIn(credentials)

    await session.signOut().catch(() => undefined)

    expect(session.getAuthState().status).toBe('signedOut')
  })
})
