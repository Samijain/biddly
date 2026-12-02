# Authentication and authorization in Biddly

How Biddly knows **who you are** (authentication) and **what you may do** (authorization), end to end.
This describes the code as it is, not the plan. Update it whenever a challenge changes the flow (see [Keeping this file up to date](#keeping-this-file-up-to-date)).

**Current state (Challenge 11e done, 2026-12-01; all of Challenge 11 is done):**
- People can register, sign in with a password **or with Google**, stay signed in and sign out.
- **Deny by default:** without a valid access token, only browsing (`GET` auctions, bids, categories), the auth endpoints and the health check work. Every other request gets `401`.
- The seller and the bidder are the signed-in user (the token's `sub`), never ids from the request body.
- Only an auction's seller may edit, publish or cancel it (`403 NOT_AUCTION_OWNER`). "My bids" lists only your own bids.
- **Sign in with Google** checks Google's RS256 ID token and finds the account by Google's `sub`. It never takes over a password account with the same email (`409 ACCOUNT_EXISTS`). See [section 4.1](#41-sign-in-with-google-challenge-11d).
- **Roles are enforced:** `/api/v1/admin/**` needs the `ADMIN` role, read from the token's `role` claim. The first admin comes from `BIDDLY_BOOTSTRAP_ADMIN_EMAIL`.
- **Only approved sellers create auctions (R32):** users ask, an admin approves or rejects, and `createAuction` refuses everyone else with `403 SELLER_NOT_APPROVED`. See [section 12.1](#121-seller-status-r32-challenge-11e).

For the *why* behind these ideas, read the [authentication primer](learning/authentication-primer.md) first.

---

## 1. At a glance

| What | Algorithm | Where | Stored as |
|---|---|---|---|
| Password | **BCrypt**, cost 10 (2^10 = 1,024 rounds of key setup), random 16-byte **salt** per hash | `SecurityConfig.passwordEncoder`, `AuthService` | `users.password_hash`, 60 characters, e.g. `$2a$10$...` |
| Access token | **JWT** signed with **HS256** (HMAC with SHA-256), 15 minutes | `JwtService`, `JwtConfig` | Nowhere on the server. The browser keeps it **in memory** |
| Signing key | A shared secret of at least 32 bytes (256 bits) | `JWT_SECRET` environment variable | Never in Git (dev and test use public dev-only keys) |
| Refresh token | 32 bytes from **`SecureRandom`**, encoded as **Base64url** (43 characters), 14 days | `SessionService.newRawToken` | Browser: `HttpOnly` cookie `biddly_refresh`. Server: only its **SHA-256** hash (64 hex characters) in `refresh_tokens.token_hash` |
| Token check on each request | Spring Security **OAuth 2 resource server**: Nimbus JOSE + JWT checks the signature, expiry and issuer | `SecurityConfig`, `JwtConfig.jwtDecoder` | - |
| Google ID token (11d) | JWT signed by Google with **RS256** (RSA, asymmetric). Checked with Google's **public** keys from its JWKS URL, fetched once and cached | `GoogleConfig`, `GoogleTokenVerifier` | Nowhere: used once at sign-in. Only Google's account ID (`sub`) is kept, in `users.google_subject` |

There's **no salt for refresh tokens** on purpose: they are already 256 random bits, and the same hash every time is what lets the server find a row by its hash (see [section 8](#8-why-bcrypt-for-passwords-but-sha-256-for-refresh-tokens)).

---

## 2. The big picture

```mermaid
flowchart LR
    subgraph Browser
        UI["React app<br/>SignInPage, AppLayout"]
        MEM["Memory<br/>lib/accessToken.ts<br/>access token"]
        JAR["Cookie jar<br/>biddly_refresh<br/>HttpOnly, SameSite=Strict"]
        SES["features/auth/session.ts<br/>signIn, refreshSession, signOut"]
    end

    subgraph Backend["Spring Boot :8081"]
        FC["Security filter chain<br/>BearerTokenAuthenticationFilter"]
        AC["AuthController<br/>/api/v1/auth/*"]
        AS["AuthService<br/>register, login"]
        SS["SessionService<br/>issue, refresh, logout"]
        JS["JwtService<br/>HS256 signing"]
        PE["PasswordEncoder<br/>BCrypt"]
    end

    subgraph DB["PostgreSQL"]
        U[("users<br/>password_hash, role, status")]
        RT[("refresh_tokens<br/>token_hash, expires_at, revoked_at")]
    end

    UI --> SES
    SES -- "reads/writes" --> MEM
    SES -- "fetch via Vite proxy :5180" --> FC
    JAR -. "sent automatically, only to /api/v1/auth" .-> FC
    FC --> AC
    AC --> AS
    AC --> SS
    AS --> PE
    AS --> U
    SS --> JS
    SS --> RT
```

Two tokens with two different jobs:

| | Access token | Refresh token |
|---|---|---|
| Proves | "I am user 7, role USER", for 15 minutes | "I may get a new access token", for 14 days |
| Format | JWT: readable by anyone, tamper-proof | Random string: means nothing by itself |
| Checked by | The signature, with the key. **No database** | A lookup of its hash in `refresh_tokens` |
| Sent | By our JavaScript, as `Authorization: Bearer ...` | By the browser, automatically, as a cookie |
| Stolen by an injected script? | Possible while the script runs, but it dies within 15 minutes | No: `HttpOnly` hides it from JavaScript |
| Can be cancelled early? | No, it's valid until it expires | Yes: set `revoked_at` |

---

## 3. Registration (Challenge 11a)

```mermaid
sequenceDiagram
    autonumber
    actor P as Priya
    participant FE as RegisterPage
    participant API as AuthController
    participant AS as AuthService
    participant BC as BCrypt
    participant DB as users

    P->>FE: name, email, password
    FE->>FE: zod checks: 8+ characters, max 72 bytes, passwords match
    FE->>API: POST /api/v1/auth/register
    API->>API: Bean Validation on RegisterRequest
    API->>AS: register(request)
    AS->>AS: trim name, lower-case email with Locale.ROOT
    AS->>AS: password over 72 UTF-8 bytes? then 422 PASSWORD_TOO_LONG
    AS->>DB: existsByEmailIgnoreCase?
    alt email taken
        AS-->>FE: 409 EMAIL_TAKEN
    else new email
        AS->>BC: encode(password)
        BC-->>AS: $2a$10$ + 22-char salt + 31-char hash
        AS->>DB: INSERT user, role USER
        alt unique index uq_users_email_lower refuses (lost race)
            AS-->>FE: 409 EMAIL_TAKEN
        else saved
            AS-->>FE: 201 AccountResponse, no password or hash
        end
    end
```

**What a BCrypt hash looks like:**

`$2a$10$fHxZO5tDTUbETKIiPv32k.kJuPKJCSjaDr4kxvIU95zgTlpiSnzci` (the dev seed's `biddly-demo`) splits into:

| Part | Value | Meaning |
|---|---|---|
| Version | `$2a$` | The BCrypt variant |
| Cost | `10$` | 2^10 = 1,024 rounds; each +1 doubles the time |
| Salt | `fHxZO5tDTUbETKIiPv32k.` | 22 characters = 16 random bytes, new for every `encode` |
| Hash | `kJuPKJCSjaDr4kxvIU95zgTlpiSnzci` | 31 characters, the result |

The salt is random and stored **inside** the hash, so:
- the same password gives a different hash each time;
- `matches(raw, hash)` reads the salt back out, hashes `raw` with it and compares;
- `encode(raw).equals(hash)` is **always false**. Never compare that way.

BCrypt only uses the first **72 bytes**. Spring Security 7's `encode` throws for longer input (a 500), so the service checks the bytes first (R28). `matches` just returns `false`.

---

## 4. Sign-in (Challenge 11b)

```mermaid
sequenceDiagram
    autonumber
    actor P as Priya
    participant FE as session.ts
    participant API as AuthController
    participant AS as AuthService
    participant SS as SessionService
    participant DB as PostgreSQL

    P->>FE: email, password on /sign-in
    FE->>API: POST /api/v1/auth/login, no Authorization header
    API->>AS: login(request)
    AS->>DB: findByEmailIgnoreCase
    alt no such user
        AS-->>FE: 401 INVALID_CREDENTIALS "Wrong email or password."
    else user found
        AS->>AS: BCrypt matches(password, password_hash)
        alt no match, or no password (Google-only account)
            AS-->>FE: the same 401
        else status SUSPENDED
            AS-->>FE: 403 ACCOUNT_SUSPENDED
        else ok
            AS->>SS: issue(user)
            SS->>SS: 32 bytes SecureRandom, Base64url = raw refresh token
            SS->>DB: INSERT refresh_tokens with SHA-256(raw), expires in 14 days
            SS->>SS: sign JWT with HS256, expires in 15 minutes
            SS-->>API: IssuedSession
            API-->>FE: 200 body: accessToken, expiresAt, account<br/>Set-Cookie: biddly_refresh=raw
            FE->>FE: keep accessToken in memory, schedule a refresh at expiry minus 60 s
        end
    end
```

**Why the order matters:**
- The password is checked **before** the suspension. Otherwise "403 suspended" would confirm to someone with a *wrong* password that the account exists.
- The unknown-email, wrong-password and no-password cases share one 401 so nobody can tell which part was wrong (R28). Their *timing* still differs (see [section 10](#10-known-trade-offs)).

**The cookie:**

```text
Set-Cookie: biddly_refresh=<43 characters>; Path=/api/v1/auth; Max-Age=1209600; HttpOnly; SameSite=Strict; Secure
```

| Attribute | Effect |
|---|---|
| `HttpOnly` | JavaScript can't read it (`document.cookie` doesn't show it), so an injected script can't copy it |
| `SameSite=Strict` | The browser sends it only on requests that start on Biddly's own site. A form on `evil.com` arrives without it (stops CSRF) |
| `Path=/api/v1/auth` | Sent only to the auth endpoints, not with every auction request |
| `Max-Age=1209600` | 14 days, matching the server's `REFRESH_TOKEN_LIFETIME` |
| `Secure` | HTTPS only. Off in dev (`COOKIE_SECURE`), because dev runs on plain `http://localhost` |

### 4.1 Sign in with Google (Challenge 11d)

Google proves who the user is; Biddly checks Google's proof and then issues **its own** session, through the same `SessionService.issue` as a password sign-in. From then on nothing knows or cares how you signed in.

```mermaid
sequenceDiagram
    autonumber
    actor P as Priya
    participant GB as GoogleSignInButton
    participant G as Google
    participant API as AuthController
    participant GS as GoogleSignInService
    participant V as GoogleTokenVerifier
    participant DB as users

    P->>GB: Continue with Google
    GB->>G: Google's popup: pick an account (Google's page, Google's password)
    G-->>GB: ID token: JWT signed by Google with RS256
    GB->>API: POST /api/v1/auth/google { idToken }, no Authorization header
    API->>GS: signIn(idToken)
    GS->>V: verify(idToken)
    V->>G: GET the JWKS public keys (first time only, then cached)
    V->>V: signature with the key named by the header's kid, exp (60 s skew)
    V->>V: iss is accounts.google.com, aud contains our client ID, email_verified is true
    alt any check fails
        V-->>P: 401 INVALID_GOOGLE_TOKEN
    end
    V-->>GS: GoogleIdentity(sub, email, name)
    GS->>DB: findByGoogleSubject(sub)
    alt found and SUSPENDED
        GS-->>P: 403 ACCOUNT_SUSPENDED
    else found
        Note over GS: the same account, even if the Google email changed
    else not found, but the email has an account
        GS-->>P: 409 ACCOUNT_EXISTS, sign in with your password (R31)
    else not found at all
        GS->>DB: INSERT user: Google name, lower-case email, no password, google_subject = sub
    end
    GS->>GS: SessionService.issue(user)
    API-->>P: 200 accessToken + Set-Cookie biddly_refresh, as after /login
```

**Each check and what it stops (R30):**

| Check | Without it |
|---|---|
| Signature with Google's public key | Anyone could write `{"sub": "...", "email": "you@gmail.com"}` and sign it themselves |
| `exp` | A token copied from a log or a proxy would work forever |
| `iss` is `https://accounts.google.com` or `accounts.google.com` | Another identity provider's tokens might be accepted |
| `aud` contains **our** client ID | A real Google token that a user gave to *another* website could be replayed here to sign in as them |
| `email_verified` is `true` | Someone could make a Google account with an email they don't own |
| Find by `sub`, not by email | Emails change and get reused; `sub` never changes |

**RS256 vs our HS256:**
- Google signs with a **private** key that never leaves Google, and publishes the matching **public** keys at `https://www.googleapis.com/oauth2/v3/certs`.
- Anyone can verify, nobody else can sign. That's what lets millions of websites check Google's tokens.
- Google **rotates** the keys. The token header's `kid` says which key signed it, and Nimbus fetches the key set again when it sees an unknown `kid`. Copying one public key into our config would break at the next rotation.

**Why `409 ACCOUNT_EXISTS` and not "link the accounts" (R31, account pre-hijacking):**
1. Biddly doesn't verify emails at registration, so an attacker can register `priya@gmail.com` with **their** password before Priya ever visits.
2. If a Google sign-in for `priya@gmail.com` simply linked to that account, Priya would sign in happily, and the attacker would still have a working password to the same account.
3. So a Google sign-in never signs in to an account it didn't create. Linking from a profile page, after a password sign-in, can come later.

**No client secret:** the browser gets the ID token straight from Google's button, and the server only verifies it. The OAuth "authorization code" flow, which swaps a code for tokens on the server, would need one. The **client ID** isn't secret (every visitor's browser sees it), but it comes from the environment (`GOOGLE_CLIENT_ID`, `VITE_GOOGLE_CLIENT_ID`) so each environment can have its own.

**The Google decoder is not a `JwtDecoder` bean.** The resource server uses the only `JwtDecoder` bean to check Biddly's access tokens on every request. A Google ID token sent as `Authorization: Bearer` must never count as a Biddly session, so the Google decoder lives inside `GoogleTokenVerifier` only.

---

## 5. Anatomy of the access token (JWT)

A JWT is three Base64url parts joined by dots: `header.payload.signature`.

```text
eyJ0eXAiOiJKV1QiLCJhbGciOiJIUzI1NiJ9 . eyJpc3MiOiJiaWRkbHkiLCJzdWIiOiI3Ii... . 3q2-7w...
```

| Part | Decoded | Notes |
|---|---|---|
| Header | `{"typ": "JWT", "alg": "HS256"}` | Which algorithm to verify with. The decoder accepts **only** HS256 |
| Payload | `{"iss": "biddly", "sub": "7", "iat": 1764000000, "exp": 1764000900, "name": "Priya Shah", "role": "USER"}` | Anyone can read this, so never put secrets here. `sub` is the user id |
| Signature | `HMAC-SHA256(base64url(header) + "." + base64url(payload), JWT_SECRET)` | Changing a single character of the payload makes the signature wrong |

**Signed, not encrypted.** Paste a token into <https://jwt.io>: you can read every claim without the key. What you can't do without the key is *change* a claim and still have a valid signature. `AuthSessionIntegrationTest.refusesAnAccessTokenWhosePayloadWasEdited` proves it.

**HS256 is symmetric:** the same secret signs and verifies. So:
- every backend copy behind a load balancer needs the **same** `JWT_SECRET`;
- anything that can verify tokens can also create them.

Google's ID tokens (Challenge 11d) use **RS256** instead, which is asymmetric: Google signs with a private key, and we verify with Google's public keys.

---

## 6. Every request with an access token

Every request goes through the same filter chain. The URL rules in `SecurityConfig` decide which requests need a token:

| Without a token | Rule |
|---|---|
| `GET /api/v1/auctions/**`, `GET /api/v1/categories/**` | Public: browsing, including the bid history. A token is optional here: the seller sends one to see their own draft (R33) |
| `/api/v1/auth/**` except `/me` | Public: register, login, refresh, logout use the cookie or nothing |
| `/actuator/health/**`, `/actuator/info`, `/error` | Public |
| `/api/v1/admin/**` | Signed in **and** `ROLE_ADMIN` (`hasRole("ADMIN")`), otherwise `401` or `403 FORBIDDEN` |
| **Anything else** (create, edit, publish, cancel, bid, `/me`, `/me/bids`, `/me/auctions`, and any endpoint added later) | `401`: `anyRequest().authenticated()` |

```mermaid
flowchart TD
    R["Request arrives"] --> CO{"CORS preflight OPTIONS?"}
    CO -- yes --> CA["CorsFilter answers, no token needed"]
    CO -- no --> H{"Authorization: Bearer header?"}
    H -- no --> P{"Public URL?<br/>see the table above"}
    P -- yes --> C["Controller runs, anonymous"]
    P -- no --> E401["401 UNAUTHENTICATED<br/>JsonSecurityErrors, controller never runs"]
    H -- yes --> D["NimbusJwtDecoder"]
    D --> S{"HS256 signature valid with JWT_SECRET?"}
    S -- no --> B401["401 INVALID_ACCESS_TOKEN<br/>WWW-Authenticate: Bearer error=invalid_token"]
    S -- yes --> X{"exp in the future?<br/>60 s clock skew allowed"}
    X -- no --> B401
    X -- yes --> I{"iss equals biddly?"}
    I -- no --> B401
    I -- yes --> SC["Authentication stored in SecurityContext"]
    SC --> C2["Controller runs<br/>@AuthenticationPrincipal Jwt gives sub = user id"]
```

**No database lookup** happens for the token itself: this is the "stateless" part. `/me` then loads the user by id, only to return the account details.

**From the token to a role.** Spring's default converter only reads the `scope` claim, which our tokens don't have. `SecurityConfig.roleFromToken()` uses a `JwtGrantedAuthoritiesConverter` that reads `role` instead, and adds the `ROLE_` prefix:

| Token claim | Authority | Passes `hasRole("ADMIN")`? |
|---|---|---|
| `"role": "USER"` | `ROLE_USER` | No: `403 FORBIDDEN` |
| `"role": "ADMIN"` | `ROLE_ADMIN` | Yes |

Because the role is read from the token, a new admin needs a **new access token**: after the next refresh (at most 15 minutes), or after signing in again. The test `aNewAdminNeedsANewToken` shows it.

**Gotcha:**
- The filter checks a Bearer header on **every** endpoint, even open ones. An expired token sent to `/refresh` would get a 401 before `refresh` ever ran.
- That's why the frontend sends auth requests with `anonymous: true` (`lib/http.ts`), so no `Authorization` header goes with them.

**The filter's 401s and 403s use our `ApiError` JSON shape** through `configuration/JsonSecurityErrors`, which is both the `AuthenticationEntryPoint` (401) and the `AccessDeniedHandler` (403). `GlobalExceptionHandler` can't do it: the filter refuses the request before any controller runs.

| Situation | Status | `code` |
|---|---|---|
| No token on a protected URL | `401` | `UNAUTHENTICATED` |
| Bad signature, expired, wrong issuer, not a JWT | `401` | `INVALID_ACCESS_TOKEN` |
| A URL rule refuses a signed-in user (the admin endpoints, for a `USER`) | `403` | `FORBIDDEN` |

### 6.1 Who is calling: the seller and the bidder come from the token

```mermaid
sequenceDiagram
    participant B as Browser
    participant F as Filter chain
    participant C as AuctionController / BidController
    participant S as Service

    B->>F: POST /api/v1/auctions/5/bids, Bearer token, body {"amount": 1200}
    F->>F: verify the token, put the Jwt in the SecurityContext
    F->>C: @AuthenticationPrincipal Jwt jwt
    C->>S: placeBid(5, request, CurrentUser.id(jwt), key)
    Note over S: sub from the signed token is the bidder.<br/>A bidderId in the body is ignored: the DTO has no such field.
```

- `auth/CurrentUser.id(jwt)` is `Long.valueOf(jwt.getSubject())`. The `sub` claim can't be changed without breaking the signature.
- `createAuction(request, sellerId)`, `updateAuction(id, request, userId)`, `publishAuction(id, userId)`, `cancelAuction(id, userId)` and `placeBid(auctionId, request, bidderId, key)` all get the caller this way.
- **Ownership (R1):** update, publish and cancel compare the auction's seller id with `userId`. Someone else gets `403 NOT_AUCTION_OWNER`, checked after the `404` and before every `422` rule, so a stranger learns nothing about the auction's state.
- **Private drafts (R33):** `GET /api/v1/auctions/{id}` is public, so `@AuthenticationPrincipal Jwt` is `null` for a visitor. The controller passes `jwt == null ? null : CurrentUser.id(jwt)` to `getById(id, viewerId)`, which answers `404` for a draft unless the viewer is its seller.
- **Why not in `SecurityConfig`?** A URL rule only sees the path and the token. Whether auction 5 belongs to user 7 needs the database, so it belongs in the service.

---

## 7. Refresh: rotation and reuse detection

### 7.1 A normal refresh

```mermaid
sequenceDiagram
    autonumber
    participant FE as session.ts
    participant API as AuthController
    participant SS as SessionService
    participant DB as refresh_tokens

    Note over FE: page load, or 60 s before the access token expires
    FE->>API: POST /api/v1/auth/refresh, cookie biddly_refresh=A
    API->>SS: refresh(A)
    SS->>SS: null? then 401 INVALID_REFRESH_TOKEN
    SS->>DB: SELECT ... WHERE token_hash = SHA-256(A) FOR UPDATE
    Note over DB: row lock: a second refresh with A waits here
    alt not found
        SS-->>FE: 401 INVALID_REFRESH_TOKEN
    else revoked already: reuse, maybe stolen
        SS->>DB: UPDATE every active token of this user SET revoked_at = now
        SS-->>FE: 401 INVALID_REFRESH_TOKEN, revocations committed (noRollbackFor)
    else expired
        SS-->>FE: 401 INVALID_REFRESH_TOKEN
    else valid
        SS->>DB: A.revoked_at = now
        SS->>DB: INSERT new token B
        SS-->>API: new session
        API-->>FE: 200 new accessToken, Set-Cookie biddly_refresh=B
    end
```

### 7.2 The life of one refresh-token row

```mermaid
stateDiagram-v2
    [*] --> Active: issue() at sign-in or rotation
    Active --> Revoked: refresh() rotates it
    Active --> Revoked: logout()
    Active --> Revoked: reuse detected on another token of the same user
    Active --> Expired: 14 days pass
    Revoked --> [*]: presenting it again = reuse alarm
    Expired --> [*]: presenting it = plain 401
```

A session leaves a **chain** of rows behind it: A (revoked), B (revoked), C (active), and so on. The rows are kept: they're what lets the server recognise an old token coming back.

### 7.3 Why reuse ends every session

A thief who copied token **A** and refreshes first gets **B**. When Priya later presents **A**, the server can't tell which of the two is the thief, so it ends both:

```mermaid
sequenceDiagram
    autonumber
    actor T as Thief
    actor P as Priya
    participant S as Server

    Note over T,P: both hold refresh token A
    T->>S: refresh with A
    S-->>T: 200, new token B (A revoked)
    P->>S: refresh with A
    Note over S: A is already revoked: reuse
    S->>S: revoke all of Priya's tokens, including B
    S-->>P: 401, sign in again
    T->>S: refresh with B
    S-->>T: 401, the thief is out
    P->>S: sign in with the password
    S-->>P: 200, a fresh session only Priya has
```

**`@Transactional(noRollbackFor = UnauthorizedException.class)`:**
- Without it, the 401 thrown after the revocations would roll them back, and **B** would keep working.
- Spring's default is to roll back on any unchecked exception (`RuntimeException`).

**Revoked is checked before expired**, so an old stolen token that's also expired still sets off the alarm.

---

## 8. Why BCrypt for passwords but SHA-256 for refresh tokens

| | Password | Refresh token |
|---|---|---|
| Chosen by | A human: guessable (`priya123`) | `SecureRandom`: 2^256 possibilities |
| Attack on a leaked hash | Try billions of likely passwords | Brute force: about 10^57 years at a trillion guesses per second |
| Hash | BCrypt, **slow on purpose** (about 100 ms), salted | SHA-256, fast, no salt |
| Found by | Email, then `matches` on one hash | `WHERE token_hash = SHA-256(raw)`, which only works because SHA-256 gives the same output every time |

The rule:
- **Low-entropy secrets** (chosen by people): use a slow, salted hash.
- **High-entropy secrets** (generated by machines): a fast hash is enough, and it's searchable.

---

## 9. In the browser

### 9.1 Page load, staying signed in, and the single-flight refresh

```mermaid
sequenceDiagram
    autonumber
    participant App as App.tsx
    participant S as session.ts
    participant API as Backend

    App->>S: restoreSession() on mount (StrictMode calls it twice)
    S->>S: refreshInFlight already set? reuse that promise
    S->>API: one POST /refresh, the cookie goes by itself
    alt 200
        API-->>S: accessToken, account
        S->>S: status signedIn, token in memory, timer = expiresAt - 60 s
    else 401, no or bad cookie
        S->>S: status signedOut
    end
    Note over S: when the timer fires, refreshSession() again
```

**Why only one refresh may run at a time:**
- Every refresh rotates the cookie. Two refreshes with the same cookie look exactly like theft (section 7.3).
- React's StrictMode runs effects twice in development, so without the single-flight check every page load would sign you out.

### 9.2 Where each piece lives in the browser

| Piece | Where | Survives a reload? | Readable by page JavaScript? |
|---|---|---|---|
| Access token | `lib/accessToken.ts` (a module variable) | No, so a reload refreshes | Yes, it must be, to set the header |
| Refresh token | Cookie jar | Yes, 14 days | **No** (`HttpOnly`) |
| Account details | `session.ts` state, read with `useAuth()` | No | Yes |
| Nothing | `localStorage` / `sessionStorage` | - | - |

`lib/http.ts` adds `Authorization: Bearer <token>` to every request **except** those marked `anonymous` (register, login, refresh and logout).

### 9.3 When the server refuses the token

The timer normally refreshes before the token expires. But a laptop that slept for an hour wakes up with an expired token, and the first request gets `401`. `lib/http.ts` then refreshes once and sends the same request again:

```mermaid
sequenceDiagram
    participant H as http.ts
    participant S as session.ts
    participant API as Backend

    H->>API: POST /auctions/5/bids, old token, Idempotency-Key k-1
    API-->>H: 401 INVALID_ACCESS_TOKEN
    H->>S: renewAccessToken(), single-flight refreshSession()
    S->>API: POST /auth/refresh, the cookie goes by itself
    alt refresh works
        API-->>S: new access token
        H->>API: the same request again, new token, same Idempotency-Key k-1
        API-->>H: 201, or the bid already placed with k-1
    else refresh fails
        S->>S: status signedOut
        H-->>H: throw the original 401
    end
```

- **Only once:** a second 401 is thrown as it is, so a broken session can't loop.
- **Only if a token was sent:** a signed-out user's 401 means "sign in first", not "refresh".
- **Bids are safe to retry** because the retry carries the same `Idempotency-Key` (R23).
- `session.ts` registers the renewer through `lib/accessToken.ts`, because `session.ts` already imports `http.ts` and they can't import each other.

### 9.4 Protected pages

`features/auth/components/RequireAuth.tsx` wraps `/auctions/new`, `/auctions/:id/edit`, `/me/bids`, `/me/auctions`, `/become-a-seller` and `/admin/seller-requests` (US-31):
- while the session is being restored: a spinner, so a signed-in user isn't bounced to sign-in;
- signed out: redirect to `/sign-in` with `state.from`, and the sign-in page goes back there afterwards;
- signed in: the page.

`features/auth/components/RedirectIfSignedIn.tsx` is the opposite, for `/sign-in` and `/register`: a signed-in user who opens them, by typing the URL or with the back button, goes to `state.from` or `/auctions`. That's the same target the sign-in page picks after signing in, so the two redirects agree. While the session is being restored it shows the spinner, so the form doesn't flash.

The bid panel says **Sign in to bid** when signed out, and seller buttons show only for the seller. All of this is for a nicer UI, not security: the API refuses the same requests without a token, and (after 11c) from the wrong user.

### 9.5 Sign-out

```mermaid
sequenceDiagram
    participant FE as session.ts
    participant API as AuthController
    participant SS as SessionService

    FE->>API: POST /api/v1/auth/logout, the cookie goes by itself
    API->>SS: logout(raw)
    SS->>SS: null: nothing to do. Unknown: nothing to do. Found: revoke(now)
    API-->>FE: 204, Set-Cookie biddly_refresh=, Max-Age=0
    FE->>FE: forget the access token, status signedOut, even if the request failed
```

Sign-out **never fails**: with no valid session there is nothing to end.

**The already-issued access token still works until it expires**, at most 15 minutes. That's the price of stateless tokens; the frontend simply forgets it.

---

## 10. Known trade-offs

These are accepted for now and also recorded in [business-rules.md](business-rules.md).

| Trade-off | Why it's accepted | The fix, when it's worth it |
|---|---|---|
| Sign-up says `EMAIL_TAKEN`, revealing which emails have accounts | Biddly can't send email yet | Email verification: sign-up always says "check your inbox" |
| Sign-in **timing**: an unknown email answers in about 1 ms, a wrong password in about 100 ms | Sign-up already leaks the same thing | Run `matches` against a dummy hash when no user is found |
| Two **tabs** refreshing at the same moment look like theft, and both are signed out | Rare (it can happen after a laptop wakes up) | A short grace period after rotation, or tabs taking turns with the Web Locks API |
| An access token can't be cancelled before it expires | Short lifetime (15 minutes) | A deny list, at the cost of a lookup on every request |
| Publishing, editing or bidding on someone else's draft answers `403` or `422`, not `404`, so it shows an unpublished auction has that id | Its contents stay hidden (R33); only the id is revealed | Answer `404` for "not yours and still a draft" in those methods too |
| Production must set `SPRING_PROFILES_ACTIVE` | `spring.profiles.default: dev` is convenient locally | Without a profile the dev key would sign tokens, so the deployment must set one |
| A removed admin keeps admin access for up to 15 minutes | The role is in the access token, and demoting isn't even possible yet | Read the role from the database for admin endpoints, or end the user's sessions when the role changes |

---

## 11. Threats and what stops them

| Threat | Defence in Biddly |
|---|---|
| Database leak reveals passwords | Only BCrypt hashes, salted, cost 10 |
| Database leak reveals sessions | Only SHA-256 hashes of refresh tokens, so a stolen hash can't be used as a cookie |
| Injected script (XSS) steals a long-lived token | The refresh token is `HttpOnly`. The access token lives in memory only and dies within 15 minutes |
| Another site makes the browser call Biddly (CSRF) | `SameSite=Strict` on the cookie; every other endpoint uses a header that browsers never add by themselves |
| A user edits their JWT to become someone else | The HS256 signature fails, so 401 |
| A client says "I am user 1" in the request body | There's no `sellerId` or `bidderId` field; the id comes from the token's `sub` |
| Changing someone else's auction by its id (IDOR) | The service compares the auction's seller with the caller, `403 NOT_AUCTION_OWNER` |
| A new endpoint forgotten in the security rules | Deny by default: `anyRequest().authenticated()` |
| An old token is replayed after rotation | Reuse detection ends every session of that user |
| Guessing which emails have accounts at sign-in | One message for every failure (but see the timing trade-off) |
| Passwords in logs | `RegisterRequest` and `LoginRequest` hide the password in `toString()`; `IssuedSession` hides its tokens |
| Signing key leaked through Git | `JWT_SECRET` comes from the environment; production has no default, and keys shorter than 32 bytes stop the app starting |
| A forged or replayed Google token (11d) | Google's RS256 signature, `exp`, `iss`, and `aud` = our client ID; one vague `401 INVALID_GOOGLE_TOKEN` |
| Account pre-hijacking: someone registers your email with their password before you use Google (11d) | Google sign-in never signs in to an account with that email: `409 ACCOUNT_EXISTS` (R31) |
| A Google ID token used as a Biddly access token | The resource server's decoder accepts only HS256 with `JWT_SECRET` and issuer `biddly`; the Google decoder is not a bean |
| A user calls the admin endpoints directly, skipping the hidden UI (11e) | `hasRole("ADMIN")` on `/api/v1/admin/**`; the UI hides the link only for tidiness |
| An unapproved user posts to `/api/v1/auctions` directly (11e) | `createAuction` reads the seller status from the database: `403 SELLER_NOT_APPROVED` (R32) |
| Reading someone else's unpublished draft by guessing ids or `?status=DRAFT` | `404` for a draft unless you're its seller (R33); the public list refuses `DRAFT` and `CANCELLED` with `400 STATUS_NOT_PUBLIC` (R34) |
| A seeded admin with a known password | There is none: `AdminBootstrap` promotes an account its owner already created, by the email in `BIDDLY_BOOTSTRAP_ADMIN_EMAIL` |

---

## 12. Authorization: what each user may do

| Rule | Today | Comes in |
|---|---|---|
| Must be signed in to see your account | ✅ `/api/v1/auth/me` needs a valid token | 11b |
| Must be signed in to create, edit, publish or cancel auctions, or to bid (R29) | ✅ Deny by default; the seller and the bidder come from the token | 11c |
| Only the owner may edit, publish or cancel an auction (R1) | ✅ `403 NOT_AUCTION_OWNER` from `AuctionService` | 11c |
| "My bids" shows only your own bids (US-24) | ✅ `GET /api/v1/me/bids`, one JPQL query filtered by the token's user | 11c |
| Can't bid on your own auction (R3) | ✅ `Auction.acceptBid`, now with the real signed-in bidder | Challenge 7 |
| Roles `USER` and `ADMIN` | ✅ `users.role`, in the JWT's `role` claim, mapped to `ROLE_USER` or `ROLE_ADMIN` (see section 6) | 11e |
| Only admins see and decide seller requests (US-43) | ✅ `hasRole("ADMIN")` on `/api/v1/admin/**` | 11e |
| Asking to sell, approving and rejecting (R32, US-33) | ✅ Guard clauses on `User`; a wrong move is `422` | 11e |
| Only approved sellers create auctions (R32) | ✅ `createAuction` checks first: `403 SELLER_NOT_APPROVED` | 11e |
| A suspended account can't sign in | ✅ `403 ACCOUNT_SUSPENDED` | 11b |
| Only the seller sees a draft (R33) | ✅ `getById` answers `404` to anyone else; the public list never shows drafts (R34) | 2026-12-01 |
| Admins see every auction, drafts included (R35) | ✅ `GET /api/v1/admin/auctions` behind `hasRole("ADMIN")`; `getById` lets `CurrentUser.isAdmin(jwt)` through. Seeing only: R1 still blocks managing others' auctions | 2026-12-02 |
| "My auctions" shows only your own auctions (US-15) | ✅ `GET /api/v1/me/auctions`, filtered by the token's user | 2026-12-01 |

**Authentication vs authorization:**
- **401 Unauthorized** really means "*unauthenticated*": we don't know who you are.
- **403 Forbidden** means "we know who you are, and you may not do this".

### 12.1 Seller status (R32, Challenge 11e)

Bidding needs only an account. Selling needs an admin's approval. The status is a column, `users.seller_status`:

```mermaid
stateDiagram-v2
    [*] --> NONE: account created
    NONE --> PENDING: user asks
    REJECTED --> PENDING: user asks again
    PENDING --> APPROVED: admin approves
    PENDING --> REJECTED: admin rejects
```

| Check | Where | Read from | Refusal |
|---|---|---|---|
| Is this an admin? | `SecurityConfig`, URL rule | The **token** (`role` claim) | `403 FORBIDDEN`, before the controller |
| Is this their auction? (R1) | `AuctionService` | The database (the auction's seller) | `403 NOT_AUCTION_OWNER` |
| Is this an approved seller? (R32) | `AuctionService.createAuction` | The **database** (`seller_status`) | `403 SELLER_NOT_APPROVED` |
| Is this move allowed? | `User` methods | The entity | `422` (`SELLER_REQUEST_ALREADY_PENDING`, `ALREADY_A_SELLER`, `SELLER_REQUEST_NOT_PENDING`) |

The seller status is **not** in the token, so an approval takes effect on the very next request. The frontend's copy of the account can still be old, so `/become-a-seller` loads `/auth/me` and passes it to `session.updateAccount`.

**The first admin:** `AdminBootstrap` runs at startup. If `BIDDLY_BOOTSTRAP_ADMIN_EMAIL` is set and an account has that email, it becomes `ADMIN`, and with that an approved seller: `User.makeAdmin()` sets both, so admins sell without asking. Migration V8 approved the admins that existed before. The person signs up first, with their own password or Google, so no admin password exists anywhere. Removing the variable demotes no one.

---

## 13. Where the code is

| Concern | Backend | Frontend |
|---|---|---|
| Security rules, BCrypt bean | `configuration/SecurityConfig.java` | - |
| JSON 401 and 403 from the filter | `configuration/JsonSecurityErrors.java` | - |
| CORS (also for preflights) | `configuration/CorsConfig.java` | - |
| The caller's id | `auth/CurrentUser.java` | - |
| Ownership (R1), "My bids" | `auction/AuctionService.java`, `bid/BidService.java`, `bid/MyBidsController.java` | `pages/MyBidsPage.tsx` |
| Private drafts (R33), "My auctions", public statuses (R34), "All auctions" (R35) | `auction/AuctionService.java` (`getById`, `listMine`, `listAll`, `PUBLIC_STATUSES`), `auction/MyAuctionsController.java`, `auction/AdminAuctionController.java`, `isAdmin` in `auth/CurrentUser.java` | `features/auctions/components/AuctionOverview.tsx`, `pages/MyAuctionsPage.tsx`, `pages/AllAuctionsPage.tsx`, `pages/AuctionsPage.tsx` |
| Protected pages | - | `features/auth/components/RequireAuth.tsx`, `app/router.tsx` |
| Roles from the token, admin URL rule (11e) | `roleFromToken()` in `configuration/SecurityConfig.java` | `navItemsFor` in `components/layout/AppLayout.tsx` |
| Seller approval (11e) | `user/User.java`, `seller/SellerService.java`, `seller/SellerRequestController.java`, `seller/AdminSellerRequestController.java`, the check in `auction/AuctionService.createAuction` | `features/seller/`, `pages/BecomeSellerPage.tsx`, `pages/AdminSellerRequestsPage.tsx`, `updateAccount` in `features/auth/session.ts` |
| The first admin | `user/AdminBootstrap.java` | - |
| JWT key, encoder and decoder | `configuration/JwtConfig.java` | - |
| Creating access tokens | `auth/JwtService.java` | - |
| Register and sign-in rules | `auth/AuthService.java` | `pages/RegisterPage.tsx`, `pages/SignInPage.tsx` |
| Sessions: issue, refresh, logout | `auth/SessionService.java`, `auth/RefreshToken.java`, `auth/RefreshTokenRepository.java`, `auth/TokenHasher.java` | `features/auth/session.ts` |
| Endpoints and the cookie | `auth/AuthController.java` | `features/auth/api.ts` |
| Sign in with Google (11d) | `auth/GoogleTokenVerifier.java`, `auth/GoogleSignInService.java`, `configuration/GoogleConfig.java` | `features/auth/components/GoogleSignInButton.tsx`, `signInWithGoogle` in `features/auth/session.ts` |
| Sending the token, refresh-and-retry on 401 | - | `lib/http.ts`, `lib/accessToken.ts` |
| Test tokens | `test/.../auth/AccessTokens.java`; fake Google tokens: `test/.../auth/GoogleTestTokens.java` | - |
| Who is signed in | `@AuthenticationPrincipal Jwt` | `useAuth()` in `features/auth/hooks.ts` |
| Tables | `V4__add_user_role.sql`, `V5__create_refresh_tokens.sql`, `V6__add_google_subject.sql`, `V7__add_seller_status.sql` | - |
| Settings | `application.yml`: `biddly.auth.jwt.secret` (`JWT_SECRET`), `biddly.auth.cookie-secure` (`COOKIE_SECURE`), `biddly.auth.google.client-id` (`GOOGLE_CLIENT_ID`, in dev also from `backend/.env.local`), `biddly.admin.bootstrap-email` (`BIDDLY_BOOTSTRAP_ADMIN_EMAIL`) | `vite.config.ts` proxy; `VITE_GOOGLE_CLIENT_ID` in `frontend/.env.local` |

---

## Keeping this file up to date

When a challenge changes authentication or authorization, update this file in the same change:

- **Later:** if roles can ever be removed, revisit the "removed admin" trade-off in section 10.

Then change the "Current state" line at the top.

| Date | Change |
|---|---|
| 2026-11-24 | First version: registration (11a) and sign-in, tokens and sign-out (11b) |
| 2026-11-24 | 11c set up: deny by default, JSON 401/403, identity from `sub`, refresh-and-retry, protected pages |
| 2026-11-24 | 11c done: ownership (R1) and "My bids" |
| 2026-11-24 | 11d set up: section 4.1 (Sign in with Google), RS256 in section 1, Google threats in section 11 |
| 2026-11-25 | 11d done: Google ID token checks (R30) and the account rules (R31) |
| 2026-11-25 | 11e set up: roles from the token, the admin URL rule, `AdminBootstrap`, section 12.1 (seller status) |
| 2026-12-01 | 11e done: seller approval (R32, US-33, US-43) |
| 2026-12-01 | Admins are approved sellers by default (`makeAdmin`, V8) |
| 2026-12-01 | Drafts are private to their seller (R33), the public list allows only public statuses (R34), and `GET /api/v1/me/auctions` |
| 2026-12-02 | Admins see every auction (R35): `GET /api/v1/admin/auctions`, drafts on the details page |
| 2026-12-02 | `backend/.env.local` for the Google client ID in dev; `RedirectIfSignedIn` on the sign-in and register pages (section 9.4) |
