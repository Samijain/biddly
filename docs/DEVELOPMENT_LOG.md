# Development log

A chronological record of **what** was added to Biddly, **when**, **how** (the exact commands), and **why**.
Add a new entry at the bottom for every working session. Short summaries go in [CHANGELOG.md](../CHANGELOG.md).

---

## Session 1 - 2026-10-13 - Milestone 0: project foundation

### Goal

Create a monorepo that a new developer can clone and run, with one working read-only slice:
**PostgreSQL → Spring Boot → REST → React → auction card on screen.**

### Decisions made

| Decision | Choice | Why |
|---|---|---|
| Architecture | Modular monolith | One deployable and one database transaction for bids. Modules are split by business capability so they can be extracted later. |
| Java package | `com.biddly` | Short and product-named. |
| Currency | INR (₹), `en-IN` formatting | Target market. Money is `NUMERIC(12,2)` / `BigDecimal`, never floating point. |
| IDs | `BIGINT GENERATED ALWAYS AS IDENTITY` | The SQL-standard way to auto-number in PostgreSQL (better than the older `SERIAL`). |
| Timestamps | `TIMESTAMPTZ` + `java.time.Instant`, stored in UTC | The browser converts to local time for display only. |
| Schema changes | Flyway migrations, `ddl-auto: validate` | Every schema change is a versioned, reviewed SQL file. Hibernate only *checks* the schema and never changes it. |
| Seed data | Repeatable migration in `db/seed`, `dev` profile only | Production never gets fake users. |
| Auth | Deferred to Milestone 5 | Following the roadmap: build the core flow first. `sellerId` is temporarily in the request body. |
| Real-time | Polling (5-10 s) for now | Simplest correct version; WebSocket arrives in Milestone 7. |
| Cloud provider | Undecided | Not needed until Milestone 12. |
| Ports | Backend 8081, frontend 5180 | 8080 and 5173 were already used by another app on the dev machine. |

### Step-by-step

#### 1. Checked the toolchain

Found Java 21 (Corretto), Maven 3.9, Node 24, Docker Desktop with kubectl, and Minikube. `psql` is not installed and isn't needed, because PostgreSQL runs in Docker.

#### 2. Generated the backend with Spring Initializr

```powershell
Invoke-WebRequest "https://start.spring.io/starter.zip?type=maven-project&language=java&bootVersion=4.1.1&groupId=com.biddly&artifactId=backend&name=biddly-backend&packageName=com.biddly&javaVersion=21&dependencies=web,data-jpa,postgresql,validation,flyway,actuator,testcontainers,devtools" -OutFile backend.zip
```

> **Spring Boot 4 note:** starters are now split per technology, for example `spring-boot-starter-webmvc`, `spring-boot-starter-flyway` and matching `*-test` starters. Flyway auto-configuration only activates when `spring-boot-starter-flyway` is present.

Security and Redis were deliberately **not** added yet. Adding Spring Security now would lock every endpoint, and you will learn more by adding it yourself in Milestone 5 and seeing what changes.

#### 3. Designed the first schema (`V1__create_users_categories_auctions.sql`)

- Tables `users`, `categories` and `auctions`, with foreign keys.
- `CHECK` constraints make bad data impossible even if application code has a bug: positive prices, `current_price >= starting_price`, `end_time > start_time`, and a valid status.
- A unique index on `lower(email)` makes emails case-insensitively unique.
- Indexes: `(status, end_time)` for "active auctions ending soon", `(category_id, status)` and `seller_id`.
- A `version` column for optimistic locking, used in Milestone 6.
- Deviation from the roadmap: one `cover_image_url` column instead of an `auction_images` table, for now. A gallery comes with image upload.

#### 4. Built the backend read path

- `Auction` entity, `AuctionRepository` with `@EntityGraph` (avoids N+1 queries), `AuctionService`, `AuctionMapper`, `AuctionController`.
- DTOs are Java `record`s. Entities are never returned from controllers.
- `PageResponse<T>` gives a stable pagination contract.
- `GlobalExceptionHandler` maps exceptions to one `ApiError` shape: 400 validation, 404 not found, 422 business rule, 501 not implemented, 500 unexpected.
- A `Clock` bean, so business rules involving "now" can be tested with frozen time.
- `POST /api/v1/auctions` validates the request with Bean Validation, then calls the service stub, which is **Challenge 2**.

#### 5. Backend tests

- `AuctionApiIntegrationTest`: boots the whole app against a real PostgreSQL started by **Testcontainers**, then checks list, details and the 404 error body.
- `AuctionServiceTest`: Mockito unit tests that describe Challenge 2. They are `@Disabled` until you implement it.
- Result: `Tests run: 8, Failures: 0, Errors: 0, Skipped: 4`.

#### 6. Generated the frontend

```powershell
npm create vite@latest frontend -- --template react-ts --no-interactive
npm install @mui/material @mui/icons-material @emotion/react @emotion/styled @fontsource-variable/inter @tanstack/react-query react-router react-hook-form zod @hookform/resolvers
npm install -D vitest jsdom @testing-library/react @testing-library/jest-dom @testing-library/user-event
```

- Added `strict` and `noUncheckedIndexedAccess` to `tsconfig.app.json`. Type unions are used instead of `enum`, because the template enables `erasableSyntaxOnly`.
- The Vite dev server proxies `/api` to Spring Boot, so the browser sees one origin.

#### 7. Built the UI

- Theme (`src/app/theme.ts`): violet/coral brand colours, Inter font, rounded shapes, and light/dark colour schemes using MUI CSS variables. The toggle remembers your choice.
- Layout: sticky translucent app bar, nav, a "Sell an item" call to action, and a footer.
- Pages: Home (hero, value props, "Ending soon"), Live auctions (search, category chips, sort, skeleton loading, empty and error states), Auction details (live countdown, price panel, disabled bid box until Milestone 6), Sell an item (React Hook Form + Zod, server field errors mapped back onto inputs), and 404.
- Accessibility: semantic headings, labelled inputs, readable contrast in both themes.

#### 8. Docker Compose for PostgreSQL

`docker compose up -d` starts `postgres:17-alpine` with a health check and a named volume, so data survives restarts. pgAdmin is behind the `tools` profile.

#### 9. Verified end to end

- Flyway applied `V1` and the dev seed on first start.
- `GET /api/v1/auctions` returned 5 active auctions, sorted by soonest end time.
- Error bodies checked: `VALIDATION_FAILED` (400), `NOT_IMPLEMENTED` (501), `NOT_FOUND` (404).
- UI checked in light and dark mode.

### Problems hit and what we learned

1. **Port 8080 already in use** by another Spring Boot app. Fix: Biddly defaults to 8081 (`SERVER_PORT` overrides it).
2. **Port 5173 already in use**, so Vite silently moved to 5174. Fix: port 5180 with `strictPort: true`, so Vite fails loudly instead of moving.
3. **POST failed with `403 Invalid CORS request` while GET worked.** Browsers send an `Origin` header on POST requests even through the proxy. The running backend still allowed only the old origin. Lesson: CORS config must match the real frontend origin, and config changes need a restart.
4. **TypeScript: `theme.vars` possibly undefined.** MUI needs `import type {} from '@mui/material/themeCssVarsAugmentation'` when CSS variables are enabled.
5. **oxlint `react(purity)` warnings**: `Date.now()` during render. Fixed with a module constant and a lazy `useState` initializer.

#### 10. Published to GitHub

Repository: <https://github.com/Samijain/biddly> (public).

```powershell
gh auth login                     # added the personal account next to the work account
gh auth switch -u Samijain
git config user.name  "Samyak Jain"                                   # repo-local identity
git config user.email "60084970+Samijain@users.noreply.github.com"    # GitHub noreply address, keeps the real email private
gh repo create Samijain/biddly --public --source . --remote origin --push
git config credential.https://github.com.username Samijain           # Git Credential Manager always uses the personal account for this repo
gh auth switch -u kj185108_DFH    # CLI back to the work account
```

> Why repo-local config? The work and personal accounts live on the same machine. Global settings stay on the work identity; only this repository uses the personal one.

### Next session (as planned on 2026-10-13)

1. You: Challenges 1, 2 and 3 (see [CHALLENGES.md](CHALLENGES.md)).
2. Answer the open questions in [business-rules.md](business-rules.md#product-decisions).
3. Then: Milestone 4 completion (publish/cancel auction, OpenAPI docs) and the start of the bids table.

---

## Sessions 2-3 - 2026-10-21 to 2026-10-27 - Milestone 1: JavaScript simulator

### What you built

`exercises/01-js-auction-simulator/simulator.js`: `createIdGenerator`, `createAuction`, `placeBid`, `getHighestBid`, `closeAuction`, `getWinner`. Committed as `c9ec407` and `089d8a5`.

### Concepts learned, in the order they came up

| Concept | Where it appeared |
|---|---|
| **Closures** and factory functions | `createIdGenerator` keeps a private `counter` per generator |
| `counter++` vs `++counter` | First ID was `x-0` instead of `x-1` |
| References vs copies | `const b = a` shares one function and one counter |
| **Type coercion** | `"1000" > 0`, `true > 0` and `[5] > 0` are all `true` |
| `Number.isFinite` vs global `isFinite` | The correct way to validate a number |
| **Guard clauses** | Check every rule first, then build the result |
| **Immutability** | `placeBid` returns a new auction; a rejected bid changes nothing |
| Never rewrite user input | Don't silently raise a bid; accept it exactly or reject it with a reason |
| `reduce` on an empty array | Returns the initial value, here `undefined` |
| `?.` and `??` | `getHighestBid(a)?.bidderId ?? null` |
| One source of truth | `const minimumAmount` used in both the check and the error message |
| Truthiness pitfalls | `0 && ...` and `NaN && ...` short-circuit, so `x && x <= 0` never rejects 0 or NaN |

### Mistakes worth remembering

1. Using one rule for every bid. The first bid and later bids need different minimums.
2. "Fixing" a failing test by silently changing the stored price. That hides the problem instead of rejecting the bid.
3. The error message used a different formula than the check, which would tell users the wrong minimum.
4. A truthiness guard (`startingPrice && ...`) disabled validation for exactly the values it should reject.
5. Writing the *valid* condition inside `if (...) throw`, which rejected every good auction. Then using `Number.isFinite(x) && ...` as a gate, which skipped validation for `NaN` and `Infinity`. The fix joins every "something is wrong" check with `||` (De Morgan's law).

### Final validation check (2026-10-27)

| `startingPrice` / `minimumIncrement` | Result |
|---|---|
| `0`, `-1`, `NaN`, `"1000"`, `Infinity`, `true`, `null` | rejected |
| `1000` | accepted |

Milestone 1 complete: 11/11 tests.

---

## Session 4 - 2026-10-27 - Milestone 2 setup: TypeScript simulator

### What was added

- `exercises/02-ts-auction-simulator/` was already committed in `089d8a5`, with `package.json`, a strict `tsconfig.json`, `simulator.test.ts` (20 runtime tests) and `simulator.typecheck.ts` (compile-time tests using `@ts-expect-error`).
- This session added `types.ts` (worked `Bid` example + 8 TODOs), `README.md`, and the Challenge 4 brief in [CHALLENGES.md](CHALLENGES.md#challenge-4---typescript-domain-model-milestone-2).
- `npm install` in the exercise folder (TypeScript 6.0.3, `@types/node`). The root `.gitignore` now ignores `node_modules/` everywhere.

### How it works

- **No build step.** Node 24 strips TypeScript types and runs `.ts` files directly, so `npm test` is plain `node --test`. That's why the tsconfig sets `erasableSyntaxOnly` (no enums or parameter properties) and `allowImportingTsExtensions` (imports end in `.ts`).
- **Two judges.** `tsc` (`npm run typecheck`) checks the types and never runs anything. `node --test` runs the code and never checks types. `npm run check` runs both.
- **Compile-time tests.** Every `// @ts-expect-error` line in `simulator.typecheck.ts` *must* be a type error. If your types are too loose, the line compiles and `tsc` reports an "unused directive".

### Verified

A reference solution was written in a temporary folder outside the repo, then deleted: `tsc` passed with 0 errors and all 20 tests passed. The exercise is solvable as specified.

---

## Session 5 - 2026-10-27 - Milestone 2: TypeScript simulator completed

### What you built

`types.ts` (all 8 TODOs) and `simulator.ts`, ported from the JavaScript simulator. You did the types, the typed `BidRejectedError`, the `OpenAuction`/`ClosedAuction` signatures and `winningBid` in `closeAuction`. The tutor finished the last steps on request; they're listed below so you can study them.

### Finished by the tutor

| Change | Why |
|---|---|
| `BidRejectionCode` = `'AUCTION_CLOSED' \| 'SELF_BIDDING_NOT_ALLOWED' \| 'BID_TOO_LOW'` | Must list the codes `placeBid` actually throws. Typing `code` made the compiler find the mismatch. |
| `getHighestBid` callback checks `highest === null \|\| ...`, initial value `null` | With a `Bid \| null` accumulator, the first call really gets `null`. `\|\|` short-circuits, so `.amount` is never read on `null`. No empty-array special case needed. |
| `getWinner(auction: ClosedAuction)` reads `auction.winningBid` | Makes `getWinner(open)` a compile error. The runtime check uses `(auction as Auction).status` so TypeScript allows comparing against `'OPEN'`. |
| `isOpen(auction): auction is OpenAuction` | A type guard: narrows the type inside `if (isOpen(a))`. |
| `tryPlaceBid` returns `Result<OpenAuction, BidRejectedError>` | Catches only `BidRejectedError` (checked with `instanceof`, because `catch` gives `unknown`) and rethrows anything else, so real bugs aren't hidden. |
| `parseCreateAuctionInput(value: unknown)` | Narrows step by step (object, not null, not array), then checks each field and names the bad one in the error. |
| Explicit return types on `placeBid` and `getHighestBid` | Errors show up in the function, not at every call site. |

### Review questions (your answers, checked)

| Question | Answer |
|---|---|
| `unknown` vs `any` | `any` switches checking off, so mistakes only show up at runtime, and it spreads to everything it touches. `unknown` blocks every use until you narrow it. |
| What `as` does at runtime | Nothing; it's erased. It's a "trust me" to the compiler, not a check. If it's wrong, the bad value travels on and crashes somewhere else. That's why the runtime checks stay. |
| Throw or `Result` in React | `Result` for expected failures (bid too low): the compiler forces you to check `ok`, and the UI renders from it. Keep throwing for unexpected bugs, which error boundaries and TanStack Query's error state handle. |

Milestone 2 complete: `tsc` 0 errors, 20/20 tests.

---

## Session 6 - 2026-10-29 - Full Product Requirements Document

### Goal

Turn the short product summary into a complete PRD that a reviewer, recruiter or new teammate can read on its own.

### What changed

- `docs/product-requirements.md` was rewritten with 10 sections: document info, purpose and success metrics, personas, user stories, key features, scope, non-functional requirements, tech stack, risks and open questions, and a release plan.
- The to-do style actions (add, edit, mark done) were translated into auction actions: create a draft, edit a draft, and publish, close or cancel.
- `docs/user-stories.md` gained six stories so both docs use the same IDs: US-04 (bid history), US-13 (edit draft), US-14 (see the result), US-24 (my bids), US-25 (watchlist) and US-42 (review reported auctions).

### Why

- Each feature in the PRD is tagged with its milestone and the business rules (R1-R14) it depends on, so the PRD, roadmap and business rules can't drift apart silently.
- The six open questions in `business-rules.md` are linked from the PRD's risks section. They still need your decisions before Milestone 6.

---

## Session 7 - 2026-10-30 - AGENTS.md

### What changed

Added `AGENTS.md` at the repository root. AI coding agents (Cursor, Copilot, Codex and others) read it automatically before working in the repo.

### Why

- **Tutor mode:** agents must not solve open challenges unless asked. They give hints and reviews instead, so the learning stays with you.
- **Shared conventions:** the layering, `Clock`, `BigDecimal`, Flyway and `ApiError` rules are written down once instead of being re-explained in every chat.
- **Documentation rule:** every change must update this log and `CHANGELOG.md`.
- **No unrequested visual changes:** prompted by the earlier unrequested change to the DataGrid header style.

### Decision: minimum first bid (open question 1)

| Case | Minimum valid bid |
|---|---|
| No bids yet | `startingPrice` (a bid equal to it is accepted) |
| At least one bid | `currentPrice + minimumIncrement` |

**Why:** the starting price is the price the seller has already agreed to, so asking for more on the first bid would turn away a valid buyer. The increment exists to beat an *existing* bid. Both simulators (Challenges 1 and 4) already follow this rule and have a test for it. The Milestone 6 bidding engine must follow it too.

Updated: R5 in `business-rules.md`, the PRD bidding section and its open questions, and `AGENTS.md`.

---

## Session 8 - 2026-10-30 - Challenge 2: create an auction

### What you built

`AuctionService.createAuction`, in this order:

1. Reject a start time before "now", read from the injected `Clock` (`START_TIME_IN_PAST`, HTTP 422).
2. Reject an end time that is not after the start, using `!endTime.isAfter(startTime)` so that "equal" is rejected too (`INVALID_TIME_WINDOW`, HTTP 422).
3. Load the seller with `findById(...).orElseThrow(...)` (`ResourceNotFoundException`, HTTP 404).
4. Load the category only if `categoryId` is given (HTTP 404 if it doesn't exist).
5. Build the `Auction` (its constructor sets `DRAFT` and `currentPrice = startingPrice`), save it, and map the saved entity to an `AuctionResponse`.

The cheap time checks run before any database lookup, so invalid input never reaches `save`.

### Mistakes found in review, and what they taught

| Mistake | Lesson |
|---|---|
| `new BusinessRuleException("CODE")` without the import | The only constructor is `(code, message)`; the message is shown to the user. |
| `endTime.isBefore(startTime)` | Lets `end == start` through. "Must be after" is `!isAfter`. |
| `isBeforeOrEqual(...)` | Doesn't exist on `Instant` in Java 21: only `isBefore`, `isAfter`, `equals` and `compareTo`. |
| `!isAfter(...) \|\| isBefore(...)` | The second half is already covered by the first. |

### Tests

- `AuctionServiceTest` enabled. The tutor added `rejectsUnknownCategory` on request. It stubs the seller as existing, so the exception can only come from the category check, and it checks the message (`"Category 99"`) to prove it.
- `mvnw test`: 9/9 pass (5 unit, 3 integration, 1 context).
- End-to-end checks against the running backend: valid request returns 201 with a `DRAFT` auction; past start and end equal to start return 422; unknown seller and unknown category return 404. The test auction was deleted afterwards.

### Gotcha: DevTools and `mvnw test`

Running `mvnw test` while `spring-boot:run` is running recompiles `target/classes`. DevTools then restarts the app halfway through and it can come back with no controllers, so every endpoint returns 404. Restart the backend if that happens.

Challenge 2 complete.

---

## Session 9 - 2026-11-04 - Challenge 3: search, filter and sort

### What you built

`filterAuctions(auctions, filter)` in `frontend/src/features/auctions/filterAuctions.ts`, a pure function used by the **Live auctions** page:

1. Normalize the search once (`trim().toLowerCase()`), then keep auctions whose title or description contains it. `description` can be `null`, so it uses `?.` with `?? false`.
2. Keep only the chosen category; `categorySlug === null` means all categories, and `category` can be `null` too.
3. Sort with a `switch` over `AuctionSort`. The `default` branch assigns `filter.sort` to a `never` variable, so adding a fifth sort option without a `case` is a compile error.

### Mistakes found in review, and what they taught

| Mistake | Lesson |
|---|---|
| `NEWEST` copied from `ENDING_SOON` (`endTime`, ascending) | Copy-paste bugs hide when no test covers the branch. A `sorts by newest first` test was added. |
| `NEWEST` used `a - b` | `a - b` puts the smaller value first; for "latest first" use `b - a`, as `PRICE_HIGH` does. |
| `default: return 0` | Silently ignores unhandled options. `never` turns that into a compile error. |
| `console.log` in the filter and in `AuctionsPage` | Runs on every keystroke and every 10 s poll. Remove before committing. |

### Readability pass (done by the tutor on request)

- `const` instead of `let`; `trimmedFilter` renamed to `query`.
- The single 300-character condition split into `matchesCategory` and `matchesSearch`.
- `Date.parse(...)` instead of `new Date(...).getTime()`.
- `.toSorted(...)` instead of `.sort(...)`, so it's obvious the input is never mutated. (The earlier `.filter().sort()` was already safe, because `filter` returns a new array first.)
- Removed the "CHALLENGE 3" instructions from the code comments.

### Why the function must not mutate its input

`data.content` is TanStack Query's cached array, shared with `HomePage`. Sorting it in place would silently re-order every component reading that cache.

### Verified

`npm test`: 10/10 (7 for `filterAuctions`). `npm run typecheck` and `npm run lint` are clean.

Challenge 3 and Milestone 3 complete.

---

## Session 10 - 2026-11-04 - Challenge 5 starter: publish and cancel

### Why this challenge

A new auction is always a `DRAFT`, and nothing could change that, so created auctions never reached **Live auctions** (your auction 8 was stuck as a draft). Publishing and cancelling finish the seller side of Milestone 4 (US-11, US-12).

### What the tutor prepared

| Layer | Added |
|---|---|
| Controller | `POST /api/v1/auctions/{id}/publish` and `/cancel`, returning the updated `AuctionResponse` |
| Service (stubs) | `publishAuction(id)`, `cancelAuction(id)`: `@Transactional`, throwing `UnsupportedOperationException` (HTTP 501) |
| Entity (stubs) | `Auction.publish(Instant now)`, `Auction.cancel()` with the rules in Javadoc |
| Tests (disabled) | `AuctionTest` (6 methods, 9 cases with `@ParameterizedTest` / `@EnumSource`) and `AuctionServiceTest.PublishAndCancel` (4, `@Nested`) |
| Frontend | `publishAuction` / `cancelAuction` in `api.ts`; a shared `useAuctionAction` mutation hook that writes the response into the detail cache and invalidates every auction query; `AuctionActions` card with a cancel confirmation dialog; status chip coloured by status |
| Docs | Rules R15-R17, Challenge 5 brief and hints, README API table, roadmap, user stories |

### Design decisions

- **Rules on the entity, not the service** (a "rich domain model"). `Auction` has no `setStatus`, so the only way to change status is through methods that check the rules.
- **`now` is a parameter** of `publish`, because entities aren't Spring beans and can't have the `Clock` injected. The tests pass a fixed instant.
- **Action endpoints (`POST /{id}/publish`)** rather than `PATCH {status}`: the client asks for an action, and the server decides the resulting status (`ACTIVE` or `SCHEDULED`).
- **R10 (no cancelling once bids exist) is deferred to Milestone 6**, because bids don't exist yet.
- **Ownership checks are deferred to Milestone 5**: until sign-in exists, anyone can publish or cancel.

### Verified

- A reference solution was written temporarily, all 18 Challenge 5 test cases passed, and the stubs were restored. `mvnw clean` was run afterwards so no compiled solution was left in `target/`.
- Backend: 19 tests, 9 pass and 10 are skipped (Challenge 5). Frontend: 10/10 tests, `typecheck` and `lint` clean.

---

## Session 11 - 2026-11-05 to 2026-11-10 - Challenge 5: publish and cancel completed

### What you built

- `Auction.publish(now)` checks the rules in order and throws before changing anything: not a `DRAFT` gives `AUCTION_NOT_DRAFT`; `!endTime.isAfter(now)` gives `AUCTION_ALREADY_ENDED`; then `!startTime.isAfter(now)` decides `ACTIVE` vs `SCHEDULED`.
- `Auction.cancel()` rejects `COMPLETED` and `CANCELLED`, otherwise sets `CANCELLED`.
- `publishAuction` / `cancelAuction` load with `findById(...).orElseThrow(...)`, call the entity method and map the result. `publishAuction` reads the clock once, so the rules and the response use the same instant.

### Mistakes found in review, and what they taught

| Mistake | Lesson |
|---|---|
| `status.equals("DRAFT")` | An enum never equals a `String`, so every publish was rejected. Compare enum to enum, ideally with `==` (null-safe). |
| `endTime.isBefore(now)` and `startTime.isBefore(now)` | Both mishandle the boundary where the time equals `now`. "Not after" is `!x.isAfter(now)`. |
| `isEqual(...)` on `Instant` | Doesn't compile: `isEqual` exists on `LocalDateTime` and similar types, not on `Instant`. |
| `Instant.now()` in the service | Bypasses the injected `Clock`, so tests that freeze time can't control it. |
| Empty `""` error messages | The message reaches the API response; write a sentence for the user. |

### Review questions: key points

1. The status is stored without `save` because of **dirty checking**: `findById` inside `@Transactional` returns a *managed* entity, and Hibernate compares it with its snapshot and writes the `UPDATE` at commit. New objects still need `save`.
2. `now` is a parameter because entities aren't Spring beans (no injected `Clock`), and because tests need a fixed instant for the boundary cases.
3. `POST /{id}/publish` is a command: the server decides the resulting status. `PATCH {status}` would let the client choose any status and bypass the lifecycle rules.
4. Open design question: whether publishing a late draft should move `startTime` to `now`. You prefer moving it (bidders see an accurate start). The code currently keeps the original start time.
5. The missing rule is ownership (R1, extended to publish and cancel), added with sign-in in Milestone 5.

### Observed while testing

Auctions published before their start time stay `SCHEDULED` even after it passes, because nothing re-checks the clock. The auto-start/auto-close scheduler is part of Milestone 7.

### Verified

Backend: 22/22 tests. Frontend: 10/10 tests, `typecheck` and `lint` clean. Manual checks: publishing an ended draft returns 422 `AUCTION_ALREADY_ENDED`; an unknown ID returns 404; publishing and cancelling from the details page work.

Challenge 5 complete.

---

## Session 12 - 2026-11-11 - Challenge 6 starter: edit a draft auction

### Why this challenge

A seller could create a draft but not fix it. Your auction 8 ended on 2 November while still a draft, so it can never be published, and there was no way to correct it. Editing drafts (US-13) is the last business logic in Milestone 4.

### What the tutor prepared

| Layer | Added |
|---|---|
| DTO | `UpdateAuctionRequest`: the create fields without `sellerId` (ownership never changes) and without `status` (only publish and cancel change it) |
| Controller | `PUT /api/v1/auctions/{id}` returning the updated `AuctionResponse` |
| Service (stub) | `updateAuction(id, request)`, `@Transactional`, throwing `UnsupportedOperationException` (HTTP 501) |
| Entity (stub) | `Auction.updateDetails(...)` with the rules in Javadoc |
| Tests (disabled) | `AuctionTest.UpdateDetails` (4 methods, 7 cases, including a parameterized "not a draft" test) and `AuctionServiceTest.UpdateAuction` (6, including one that checks `save` is never called). The shared `draft(...)` helper moved to the outer test class. |
| Frontend | `AuctionForm` extracted from `CreateAuctionPage` without changing its look; `auctionForm.ts` holds the Zod schema and the form-to-request conversions; new `EditAuctionPage` (non-drafts show a "details are locked" message); **Edit** button in `AuctionActions`; `createAuction` / `updateAuction` in `api.ts`; `useAuctionAction` generalized to `useAuctionMutation<TVariables>`, which also backs `useCreateAuction` and `useUpdateAuction` |
| Docs | Rule R18, Challenge 6 brief and hints, README API table, roadmap, user stories |

### Design decisions

- **PUT, not PATCH:** the form always has every field, so the client sends the whole draft. A `null` optional field means "clear it"; a test checks this.
- **Time and category checks stay in the service** (they need the clock and the database). The status check lives on the entity, like `publish`. The brief asks you to share the create checks through private methods, not copies.
- **No optimistic-locking check yet:** the request has no `version`, so two simultaneous edits overwrite each other. This is review question 3, and the same idea comes back for bids in Milestone 6.
- **The Edit page's category select gets its starting value directly,** because MUI's select keeps its own state and React Hook Form can't set it through `register`.

### Verified

- A reference solution was written temporarily, and all 35 backend test cases passed (13 Challenge 6 cases). The stubs were restored and `mvnw clean` was run.
- With the stubs: 32 backend cases, 22 pass and 10 are skipped. `PUT /api/v1/auctions/9` returns 501. Frontend: 10/10 tests, `typecheck` and `lint` clean.
- Gotcha: `mvnw clean` or `test` while the app runs from IntelliJ or `spring-boot:run` can delete classes under the running app or the test run (`NoClassDefFoundError`). Rerunning fixed it; stopping the app first avoids it.

---

## Session 13 - 2026-11-11 to 2026-11-12 - Challenge 6: edit a draft auction completed

### What you built

- `Auction.updateDetails(...)` throws `AUCTION_NOT_EDITABLE` unless the auction is a `DRAFT`, then copies every argument (including `null`s) and resets `currentPrice` to the new `startingPrice`.
- `AuctionService.updateAuction` loads the auction or returns 404, reads the clock once, calls `validateTimeWindow(start, end, now)` and `findCategory(categoryId)`, delegates to the entity and maps the result.
- `createAuction` now uses the same two private methods, so R14 and the category lookup each live in one place.

### Mistakes found in review, and what they taught

| Mistake | Lesson |
|---|---|
| `AUCTION_NOT_EIDTABLE` | Error codes are part of the API contract; clients and tests compare them exactly. |
| `currentPrice` not reset | A field derived from another (`currentPrice` from `startingPrice`) must be updated with it. |
| Status check moved from the entity to the service | A rule in the service protects one call path; on the entity it protects every caller of a `public` method. |
| First helper took a `CreateAuctionRequest` and looked up seller and category, discarding them | Update couldn't reuse it, and create ran two extra queries. Helpers should take only the values they need and return what they find. |
| `request.categoryId()` inside the extracted helper | After an Extract Method, every variable must come from the new method's parameters. |

### Review questions: key points

1. The status check lives on the entity, so no caller can edit a live auction. The time and category checks stay in the service, because they need the `Clock` and the `CategoryRepository`.
2. With PUT the body is the whole new state, so `null` means "clear it"; a null-guard would make optional fields impossible to clear. The guard is right for PATCH, where a missing field means "leave it alone".
3. Today two tabs saving the same draft is "last write wins": the second silently overwrites the first (a lost update). `@Version` adds `AND version = ?` to the `UPDATE`, but it only catches this if the client sends back the version it loaded (in `AuctionResponse` and `UpdateAuctionRequest`), and a mismatch returns 409 Conflict. HTTP's equivalent is `ETag` / `If-Match`.
4. No `sellerId`: ownership never changes, and from Milestone 5 the seller comes from sign-in, not the client. No `status`: status changes only through publish and cancel.
5. On a live auction `currentPrice` is the highest accepted bid; resetting it would allow bids below an accepted one. R2 locks price rules after publishing.

### Verified

Backend: 35/35 tests (13 for Challenge 6, plus the Challenge 2 tests guarding the refactor). Manual checks against the running app: PUT to an unknown ID returns 404; a past start time returns 422; editing an `ACTIVE` auction returns 422.

Challenge 6 complete. All of Milestone 4's business logic is done; only the OpenAPI docs remain.

---

## Session 14 - 2026-11-12 - Challenge 7 starter: place a bid

### Why this challenge

You chose to start Milestone 6, the bidding engine, before sign-in (M5). Bidding is what Biddly is about. The roadmap advises getting one correct bidding workflow first. Until M5, a "Bid as" picker stands in for the signed-in user.

### What the tutor prepared

| Layer | Added |
|---|---|
| Database | `V2__create_bids.sql`: `bids` (insert-only, `placed_at` from the server clock), `ck_bids_amount_positive`, `idx_bids_auction_placed_at`, `idx_bids_bidder`; `auctions.leading_bidder_id` with `fk_auctions_leading_bidder` |
| Entity | `Bid` (no setters, never changed after insert, R6); `Auction.leadingBidder` (lazy, included in the entity graphs) |
| Entity (stub) | `Auction.acceptBid(bidder, amount, now)` with the rules R3-R5 in Javadoc, in a fixed order |
| Service | `BidService.listBids` (404 for an unknown auction), plus the stub `placeBid` |
| API | `GET` and `POST /api/v1/auctions/{id}/bids`; `PlaceBidRequest(bidderId, amount)` with `@DecimalMin("1.00")` and `@Digits(10, 2)`; `leadingBidder` in `AuctionResponse` |
| Tests (disabled) | `AuctionTest.AcceptBid` (7 methods, 10 cases; the self-bid test uses a *different* `User` object with the seller's id), `BidServiceTest.PlaceBid` (5), `BidApiIntegrationTest.storesAnAcceptedBidAndTheNewPrice` |
| Tests (enabled) | `BidServiceTest` history tests (2), `BidApiIntegrationTest` (empty history, unknown auction, missing amount); `AuctionApiIntegrationTest` now deletes bids before auctions |
| Frontend | `features/bids`: types, API, `useBids` (5 s polling) and `usePlaceBid` (invalidates every auction query, which includes the bid list); `BidPanel` replaces the disabled bid field on the details page; `BidHistory` below the description; `minimumNextBid` with tests |
| Docs | Challenge 7 brief, questions and hints; R3-R5 mapped; database design; README; roadmap; user stories |

### Design decisions

- **`leading_bidder_id` on `auctions`:** with only `currentPrice`, "has anyone bid?" can't be answered without a query, so the first-bid rule (R5) can't be decided on the entity. Like `current_price`, it's a denormalised copy of the top bid, kept in the same transaction.
- **The rules live on `Auction`, saving the bid lives in the service.** The auction owns its price; a `Bid` is a record of an accepted change. This is the same split as `publish` and `updateDetails`.
- **No `placedAt` in the request:** R4 is judged by the server clock, so the client can't backdate a bid.
- **Rule order:** not active, then closed, then self-bid, then too low. Tell the user the most basic problem first: there's no point saying "too low" on an auction that has ended.
- **Concurrency is left out on purpose:** two simultaneous bids can both pass today. That's Challenge 8 (`@Version` or `SELECT ... FOR UPDATE`), and review question 4 sets it up.
- **The bid list's query key sits under the auction's detail key,** so a successful bid only needs one `invalidateQueries(auctionKeys.all)`.

### Verified

- A reference solution was written temporarily and all 56 backend test cases passed (16 for Challenge 7). The stubs were restored and `mvnw clean` was run.
- With the stubs: 40 backend cases pass and 13 entries are skipped. Frontend: 12/12 tests, `tsc` and `lint` clean.
- Against the running app (V2 applied):
  - `GET .../9/bids` returns `[]`, and an unknown auction returns 404.
  - `POST .../bids` returns 501, or 400 when the amount is missing.
  - The details page shows "That's Challenge 7!" after **Place bid**.
- Auctions 9 and the seed auctions still say `ACTIVE` although their end time has passed, because nothing closes auctions until the Milestone 7 scheduler. The brief uses auction 16 for the happy path, and auction 9 to see R4 reject a bid.

---

## Session 15 - 2026-11-12 - Challenge 7: place a bid completed

### What you built

- `Auction.acceptBid(bidder, amount, now)`: four guard clauses (not active, closed, self-bid, too low), then `currentPrice = amount` and `leadingBidder = bidder`. The minimum is `currentPrice` with no leader, otherwise `currentPrice + minimumIncrement`. The `BID_TOO_LOW` message names it ("Your bid must be at least ₹69750.00").
- `BidService.placeBid`: load the auction and the bidder (404s), read `now` once, call `acceptBid`, then `bidRepository.save(new Bid(...))` and map the saved entity.

### Bugs found in review, and what each one taught

| Bug | Lesson |
|---|---|
| `status.equals("ACTIVE")`, an enum compared with a `String` (also in Challenge 5) | `equals` across types compiles and is always `false`. Compare enums with `==` or `equals(AuctionStatus.ACTIVE)` |
| `now.isAfter(endTime)`, then `endTime.isBefore(now)` | Both let a bid at exactly `endTime` through. "Before the end" is `now.isBefore(endTime)`, so reject `!now.isBefore(endTime)` |
| `bidder.getId() == seller.getId()` | `==` on `Long` compares references. It passes for ids from -128 to 127 (the `Long` cache) and silently fails above that |
| Minimum compared with `currentPrice` only; a too-low later bid fell through an `if` without throwing | A rule that rejects must `throw`. A skipped `if` is a silent no-op, and the service would have saved the bid |
| `findWithDetailsById` instead of `findById` | It worked in the app but broke the mocks. Stick to the contract the brief and tests set |
| `new Bid(...)` mapped but never saved | Loaded entities are saved by dirty checking; new ones need `repository.save`. Map the object `save` returns, because it has the generated id |
| Message `"at least+ ₹+" + currentPrice` | Stray `+` inside the string, and the wrong number (current price, not the minimum). Tests check codes, so read messages by hand |

The final refactor puts the rule in one place: compute `min`, then `if (amount.compareTo(min) < 0) throw ...`.

### Review answers (model answers)

1. **Order:** the user should see the most basic problem first, one that no change to the request can fix. Example: Asha bids ₹10 on ended auction 9, which is closed, a self-bid and too low; the answer is `AUCTION_CLOSED`. A fixed order also makes responses predictable and testable. *Your answer described each rule but not why the order matters.*
2. **Has it had a bid:** `leadingBidder == null`. `leading_bidder_id` is a foreign key to `users`. Price comparison can't work: R5 allows a first bid equal to the starting price, so after one bid `currentPrice == startingPrice` is still true, and a second bid at the same price would be accepted.
3. **No `placedAt`:** trust, not time zones. A client could backdate a bid past `endTime`, and device clocks drift. The server's clock is the only authority for R4 and for bid order. (Storing UTC and displaying local time is true, but it's a different point.)
4. **Two ₹1,050 bids at once:** both transactions read version 0 and pass the rules. The first commits (`UPDATE ... WHERE version = 0` gives version 1). The second's `UPDATE` matches zero rows, Hibernate throws an optimistic-locking exception, and that transaction rolls back, bid included. Data stays consistent, but the loser gets a **500** from the catch-all handler. *You expected a lost update; `@Version` was already on `Auction`, so it's a bad response, not bad data.* This is Challenge 8.
5. **`bidderId`:** from the authenticated principal (the JWT through Spring Security), never the request body. Otherwise anyone can bid as anyone. `sellerId` on create works the same way. Both leave the request records in Milestone 5.

### Verified

- Backend: 56/56 (16 for Challenge 7, plus every earlier test).
- Manual checks against the running app (auction 16):
  - A ₹64,999 first bid gets `BID_TOO_LOW`; ₹65,000 is accepted.
  - Meera's ₹65,400 gets `BID_TOO_LOW`; ₹65,500 is accepted.
  - Asha's bid gets `SELF_BIDDING_NOT_ALLOWED`.
  - Auction 9 gets `AUCTION_CLOSED`; `SCHEDULED` auction 10 gets `AUCTION_NOT_ACTIVE`.
  - An unknown auction or bidder returns 404; ₹0.50 returns 400.
  - A UI bid updated the price, the leader, the minimum and the history.
- Rejected bids were never stored.

Challenge 7 complete.

---

## Session 16 - 2026-11-12 - Challenge 8 starter: concurrent bids

### Why this challenge

The product requirements name concurrency as Biddly's core risk: "zero inconsistent auctions" with many simultaneous bids. Challenge 7's review answer 4 showed that `@Version` already protects the data, but the losing bidders get a 500. You chose the full version: fix the response (optimistic), then compare it with a lock (pessimistic).

### What the tutor prepared

| Layer | Added |
|---|---|
| Test | `BidConcurrencyIntegrationTest` (`RANDOM_PORT`, real HTTP through `RestClient`, 8 bidders, a `CountDownLatch` start gate). An `@Primary` test `Clock` sleeps 500 ms in `instant()`, so the race is deterministic, not luck |
| Test (enabled) | `keepsThePriceAndTheHistoryInAgreement`: bids stored = 201 responses, the price is the highest stored bid, the leader is its bidder |
| Tests (disabled) | Part 1: one 201, the rest 409 `CONCURRENT_UPDATE` or 422, no 5xx, one bid row. Part 2: one 201 and seven 422 `BID_TOO_LOW`, no 409s |
| Frontend | A `CONCURRENT_UPDATE` warning in `BidPanel`; `usePlaceBid` refreshes on `onSettled`, so a rejected bid also refreshes the price |
| Docs | Challenge 8 brief, questions and hints; rule R21; changelog |

### Design decisions

- **Make the race deterministic.** A race test that passes by luck proves nothing. Pausing the clock after the auction is loaded makes every request load version 0 before any commit. The same pause shows how a pessimistic lock queues requests: part 2's test takes about 8 × 0.5 s.
- **Test through HTTP, not the service.** The optimistic failure happens at commit, outside `placeBid`, so only a full request shows what the client receives.
- **A generic code, `CONCURRENT_UPDATE`.** The handler is global, so a draft edited in two tabs could trigger it too.
- **Both strategies, measured by the same test.** Optimistic fails fast with 409s; pessimistic waits and gives 422s because each request sees the winner's price.

### Verified

- Before any solution, with all tests enabled:
  - the invariant test passes;
  - part 1 fails with seven `500 INTERNAL_ERROR`;
  - part 2 fails with no 422s.
- A temporary reference solution showed each part's test can be passed:
  - handler only: part 1 passes, part 2 still fails;
  - plus the lock: both pass;
  - with the `BidServiceTest` stubs updated: 59/59.
- The code was then restored to the Challenge 7 commit.

---

## Session 17 - 2026-11-12 - Challenge 8: concurrent bids completed

### What you built

- **Part 1:** `@ExceptionHandler(OptimisticLockingFailureException.class)` returns 409 `CONCURRENT_UPDATE` with "Someone else updated this auction at the same moment. Refresh and try again."
- **Part 2:** `@Lock(LockModeType.PESSIMISTIC_WRITE) @Query("SELECT a FROM Auction a WHERE a.id = :id") Optional<Auction> findByIdForUpdate(Long id)`, used by `placeBid`. All five `BidServiceTest` auction stubs were moved to it.

### Bugs found in review, and what each one taught

| Bug | Lesson |
|---|---|
| `findByIdForUpdate` with no `@Query`: the app failed to start (`No property 'forUpdate' found for type 'Long'`) | Without a query, Spring Data derives one from the method name. One broken repository method stops the whole application context, so 11 unrelated tests failed |
| An empty `@Query` | The annotation holds the JPQL text. Empty means "none given", and Spring falls back to name derivation |
| `ex.getMessage()` in the 409 body | It leaked Hibernate's internals (entity class and id). Clients get a fixed message; details belong in the server log |
| `BidServiceTest` still stubbed `findById` | Mocks are tied to the exact method the code calls. An unstubbed call returns an empty `Optional`, so the result is a misleading "Auction 5 was not found" |

### Review answers (model answers)

1. **409 vs 422:**
   - With optimistic locking, all 8 requests read the same state (₹1,000, no leader, version 0) before anyone committed. All of them passed `acceptBid`, and the collision showed up only at commit (`WHERE version = 0` matched zero rows), which gives 409. No 422s, because nobody saw the winner's price.
   - With the lock, request 2's `SELECT ... FOR UPDATE` waits until request 1 commits, then reads the new price and leader. `acceptBid` correctly rejects ₹1,050, which gives 422.
   - Plain reads are not blocked; only other locking reads and writes of that row wait.
   - *Your answer named the outcomes but not the mechanism, and said other users couldn't read.*
2. **One generic handler:** it lives in a global `@RestControllerAdvice` and matches on the exception type. So it fires for any `@Version` entity on any endpoint: bids, two tabs editing a draft, a cancel racing the scheduler. A bid-specific name would mislead; `CONCURRENT_UPDATE` names the cause, and each screen words it for its context.
3. **Keep `@Version`: yes.** A locked bid always reads the latest version, so its own update can't conflict. But `@Version` still protects writers that don't lock: `updateAuction`, `cancelAuction` and the future scheduler. If a cancel collides with a bid, it gets 409 instead of overwriting the new price. If the cancel commits first, the bid then reads `CANCELLED` and gets `AUCTION_NOT_ACTIVE`.
4. **Slow work inside the lock:** it's about the transaction boundary, not the layer (`placeBid` is already in the service layer).
   - While the transaction is open it holds the row lock and a database connection, so every other bidder on that auction waits. That's 8 × 0.5 s in the test.
   - About 10 slow bids exhaust the Hikari pool, and the whole app stalls.
   - Side effects belong after commit: `@TransactionalEventListener(phase = AFTER_COMMIT)`, `@Async`, or a queue. That way nobody is emailed about a bid that rolled back.
   - *Your answer said "service layer".*
5. **The last 10 seconds:**
   - Pessimistic: many bidders on one row queue fairly, and each gets a definite answer in milliseconds. Optimistic would turn most of them into 409s and retries.
   - **Server-side retry of a 409** (for example Spring Retry `@Retryable` around the whole transaction) is acceptable for bids, with a limit and backoff. The retry re-reads fresh state and re-runs every rule, so it can't save anything wrong. It's never acceptable for draft edits, where it would silently cause the lost update `@Version` exists to prevent.
   - *Your idea of stopping bids 5 seconds early would break R4; the database needs milliseconds. The real practice behind it is anti-sniping (soft close), open question 2.*

### Verified

Backend: 59/59 after a clean build. The pessimistic race test took about 5.6 s, showing the bidders queued behind the lock.

Challenge 8 complete. Milestone 6 still needs the winner and idempotency keys; auto-closing comes with the scheduler.

---

## Session 18 - 2026-11-12 - Rule R10: no cancelling once bids exist

You spotted that R10 was still open and implemented it yourself, without a challenge brief.

- **First version:** the check sat in `AuctionService.cancelAuction`. It was correct, but any other caller of `auction.cancel()` (an admin tool, the scheduler) would skip it. It also used a code outside the `AUCTION_...` naming pattern.
- **Final version:** the check is in `Auction.cancel()`, after R17, with code `AUCTION_HAS_BIDS`. `leadingBidder != null` is a reliable "has bids" test, because only accepted bids are stored and each one sets the leader.
- **Concurrency:** a cancel racing the first bid is already safe. Cancel loads without the lock; if a bid commits a leader first, cancel's `UPDATE ... WHERE version = ?` fails, and the seller gets 409 `CONCURRENT_UPDATE` from the Challenge 8 handler. Loading with `findByIdForUpdate` would turn that into a clearer 422; optional.
- **Tutor added:** one entity test and one HTTP test, hiding **Cancel auction** in `AuctionActions` when there's a leader, and the docs.

---

## Session 19 - 2026-11-12 - Challenge 9 starter: auction scheduler

### Why this challenge

You published auction 17 to start one minute later, and it stayed `SCHEDULED`. Nothing in the app re-checks the clock: `publish` decides `SCHEDULED` or `ACTIVE` once, and no code moves an auction on after that. The same gap leaves ended auctions `ACTIVE` with no winner, which blocks US-14 (see the result), R7 and R8.

### What the tutor prepared

| Layer | Added |
|---|---|
| Config | `SchedulingConfig` (`@EnableScheduling`), properties `biddly.scheduler.enabled` and `interval-ms`; the `test` profile turns the scheduler off |
| Job | `AuctionLifecycleJob`: `@Scheduled(fixedDelay = 5 s)`, calls the service, logs only when something changed, warns once while the challenge is unimplemented, and survives errors so the next run retries |
| Repository | `findByStatusAndStartTimeLessThanEqual`, `findByStatusAndEndTimeLessThanEqual` (derived queries) |
| Stubs | `Auction.start`, `Auction.complete`, `AuctionLifecycleService.advance` |
| Tests (disabled) | `AuctionTest.Start` (3) and `Complete` (6), `AuctionLifecycleServiceTest` (5), `AuctionLifecycleIntegrationTest.movesEveryAuctionToTheRightStateInOneRun` |
| Test (enabled) | `doesNotRunTheBackgroundJobInTests` |
| Frontend | `BidPanel` explains why bidding is closed (sold, no bids, opens at, cancelled); "Final price" label on completed auctions |
| Docs | Challenge 9 brief, questions and hints; rule R22; R7, R8 and US-14 mapped |

### Design decisions

- **The job is thin; the service holds the logic; the entity holds the rules.** The job only knows "when", the service knows "which auctions", and `start`/`complete` know "is this allowed". Each is tested on its own, and the tests never wait on a timer.
- **Scheduler off in tests.** A background thread changing auctions while a test runs would make other tests flaky. Tests call `advance()` with a known clock.
- **`fixedDelay`, not `fixedRate`.** The next run starts 5 s after the previous one *ends*, so runs never overlap.
- **Start before complete, in one transaction.** An auction whose whole window passed while it was `SCHEDULED` (auctions 10, 11, 12 and 14) goes `SCHEDULED` → `ACTIVE` → `COMPLETED` in one run, because Hibernate flushes the start before the second query. Whether one transaction for all auctions is right is review question 1.
- **Late bids are not a scheduler problem.** R4 in `acceptBid` already rejects bids at or after `endTime`, so the 5 s lag only affects what the status *says*, never who wins.
- **Entity methods, not a bulk `UPDATE`.** The rules and `@Version` stay in play; the cost is loading each auction. Review question 5.

### Verified

- With the stubs: the full suite passes and all 15 Challenge 9 tests are skipped.
- A temporary reference solution with every test enabled: 81/81, including the auction that starts and completes in one run. The stubs were then restored.
- **Incident:** the running dev backend hot-reloaded the reference solution, and one real run changed 11 auctions in the dev database. Their statuses and versions were put back by hand, so the challenge can still be seen working live. Lesson: stop the dev backend before checking a reference solution once a scheduled job exists.
- Frontend: type check, lint and 12/12 tests pass.

---

## Session 20 - 2026-11-13 - Challenge 9: auction scheduler completed

### How the code evolved

- **First version:** both `while (i > 0)` loops in `advance()` never decreased `i`. It would not have hung: the second `start()` on the same auction throws `AUCTION_NOT_SCHEDULED`, so every run would have rolled back and logged an error every 5 seconds. Fixed with `i--` before the dev backend reloaded it.
- **Review fixes:**
  - The `END_TIME_NOT_REACHED` message no longer says "start time".
  - The error messages no longer say "not yet …", which was wrong for a `COMPLETED` auction.
  - `draftAuctions` is renamed `dueToStart` (they're scheduled, not drafts).
  - The loops are now plain `for` loops with no counter to forget.
  - `complete` compares the enum with `!=`.
- **Final:** guard clauses, then one assignment, in `start` and `complete`. `advance()` reads `now` once, starts, then completes, and returns both sizes.

### Verified

- 81/81 backend tests, all Challenge 9 tests enabled.
- **Live:** after the reload, one run logged "started 5, completed 10":
  - auction 18 became `ACTIVE`;
  - auctions 10, 11, 12 and 14 went `SCHEDULED` → `COMPLETED` in one run;
  - auctions 1, 2, 4, 5, 6 and 9 completed without a winner;
  - auction 16 stays live with Rohan leading.

### Review answers

1. **One transaction for all auctions:** *you said* one failure rolls back the rest. Correct. *Missed:* the failing auction comes back every run, so no auction ever closes (a "poison pill"). One transaction per auction isolates failures. It costs one commit per auction, allows a run where only some auctions move, and needs a separate bean or `TransactionTemplate`, because `@Transactional` on a `this.` call is skipped.
2. **A bid racing the job:** *you said* the job wins and the bidder sees the optimistic-lock message. Reversed: whoever commits first wins, and only the job can get the optimistic-lock failure.
   - **Bid first:** the bid succeeds with 201, the job's `UPDATE ... WHERE version = ?` fails, its run rolls back, and the next run completes the auction with the new winner.
   - **Job first:** the bid's `SELECT ... FOR UPDATE` reads `COMPLETED`, and the bidder gets 422 `AUCTION_NOT_ACTIVE`.
3. **A bid 3 s after the end:** *you said* no, because the job marks it completed in time. "No" is right, the reason isn't. The status can lag by up to 5 s; R4 in `acceptBid` (`!endTime.isAfter(now)`) rejects the bid against the server clock. The lag only affects what is shown.
4. **Two backend copies:** *you said* nothing goes wrong because of locking. Not quite: the job doesn't take the row lock.
   - **What happens:** both copies complete the same auctions. One commits; the other's run fails on `@Version` and rolls back. The data stays correct, but work is wasted and errors are logged.
   - **The real risk:** side effects like "You won!" emails, which `@Version` can't undo, get sent twice.
   - **Fixes:** run the job on one copy only (`SCHEDULER_ENABLED=false` elsewhere), use ShedLock or a PostgreSQL advisory lock, or load the auctions with `FOR UPDATE SKIP LOCKED`.
5. **A bulk `UPDATE`:** *you said* auctions ending mid-query would be a problem. They aren't: the statement is atomic with one `now()`, and the next run catches them. A bulk update would lose:
   - the entity guard clauses (rules duplicated in SQL);
   - the `@Version` check and bump. A racing cancel could overwrite `COMPLETED`, a lost update;
   - `updated_at`;
   - in sync in-memory entities;
   - the app's `Clock` (`now()` is the database's clock);
   - the list of winners needed for notifications.

Challenge 9 complete. Milestone 6 still needs idempotency keys. Milestone 7 still needs live updates (WebSocket) and notifications; the scheduler is ready to trigger the "You won" notification.

---

## Session 21 - 2026-11-13 - Challenge 10 starter: idempotent bids

### Why this challenge

The last missing piece of Milestone 6. A bid whose answer is lost (timeout, flaky network) gets retried, and today the retry is judged as a new bid. The bidder sees `BID_TOO_LOW` for a bid that actually won, or places a second bid by accident. You picked this over sign-in and the API docs.

### What the tutor prepared

| Layer | Added |
|---|---|
| Database | `V3`: `bids.idempotency_key UUID`, partial unique index on `(bidder_id, idempotency_key)` |
| Entity / repository | `Bid` constructor with the key; `findByBidderIdAndIdempotencyKey` |
| API | Optional `Idempotency-Key` header on `POST .../bids`; `placeBid` gets a third parameter. A malformed key is 400 `INVALID_PARAMETER` (this also fixes non-numeric path ids, which were 500s) |
| Tests (disabled) | `BidServiceTest.Idempotency` (4), `BidIdempotencyIntegrationTest` (3, including six copies of one request at once) |
| Tests (enabled guards) | no key means no lookup; keyless bids stay separate; different keys are different bids; two bidders may share a key |
| Frontend | `nextAttempt`: a UUID per attempt, reused when the same bidder and amount are sent again, reset after a success. 3 tests |
| Docs | Challenge 10 brief, questions and hints; rule R23 |

### Design decisions

- **The key lives on the bid row, not in its own table.** Only accepted bids are stored (R20), and only an accepted bid needs replaying. A rejected request leaves nothing behind, so its retry is judged again (review question 2). A separate table, or Redis with a TTL, can come later if keys must expire or cover other endpoints.
- **Unique per bidder.** A key only means something to the client that made it. Scoping it to the bidder means one user can't block or probe another's key (question 3).
- **Replay the original answer.** A repeat gets the same 201 and the same bid, like Stripe. The client can't tell a replay from the first answer, which is the point.
- **Header optional for now.** curl and the existing tests still work. Whether to require it is question 5.
- **A race test decides where the lookup goes.** The slow clock makes six copies arrive together, so a lookup in the wrong place fails every time instead of now and then.

### Verified

- With the starter: 93 backend tests run, 7 skipped, 0 failures. Frontend type check and lint clean, 15/15 tests.
- **A temporary wrong solution** (lookup before the lock) passed every test except the race test, which got 422 `BID_TOO_LOW` for the copies. So the test catches exactly that mistake.
- **A temporary correct solution:** 93/93. The original code was then restored.

---

## Session 22 - 2026-11-13 - Challenge 10: idempotent bids completed

### How the code evolved

1. **`Optional`:** the first draft assigned the repository's `Optional<Bid>` to a `Bid`. It became `isPresent()` and `get()`.
2. **First run, 8 failures:**
   - a lookup even with a `null` key;
   - the key never stored (4-argument constructor);
   - `equals` on `BigDecimal` (`1000` ≠ `1000.00`);
   - an always-true key comparison instead of an auction check;
   - a found-but-different bid falling through.
3. **Second run, 5 failures.** The race test already passed, which confirmed the lookup was placed after the lock. The fall-through now hit the unique index, which turned it into a **500**: the safety net working, but with the wrong answer for the bidder.
4. **Third draft:**
   - a missing semicolon;
   - `Long == Long` for the auction ids, the same bug as Challenge 7. It would have passed the tests (small ids are cached) and failed in production above id 127.
5. **Final:** after the lock, if there is a key, find the earlier bid. Same auction (`compareTo`) and amount (`compareTo`): replay it. Otherwise: `IDEMPOTENCY_KEY_REUSED`. The key is passed to the new `Bid`.

### Verified

93/93 backend tests, all Challenge 10 tests enabled.

### Review answers

1. **Lookup after the lock:**
   - *You said* the lock stops others updating, and the locked auction is used for the id check. Partly right. Bids are inserted, not updated, and the id check uses the parameter.
   - **The real reason:** waiting for the lock means waiting for the previous copy to commit, so its bid is *visible*.
   - **Lookup before the lock:** all six copies find nothing. One wins and five get `BID_TOO_LOW`, and the bidder may see "too low" for a winning bid.
2. **Retrying a rejection:** *you said* the rejection was never stored, so the retry is judged again and succeeds once the auction starts. Correct. A too-low bid stays too low because prices only rise. Succeeding after the start is fine because our retries are deliberate clicks. Some APIs also store error answers, which matters for automatic retries much later.
3. **Keys per bidder:** *you said* for history, and that a global key would let users track each other. The second part is the right instinct. A global key would let:
   - one user's request be answered with *another* user's bid (a data leak, and a false "your bid is in");
   - one user block another's key.
   Keys are always scoped to the caller.
4. **The unique index:** *you were unsure*, and suggested other code paths. That idea is valid.
   - **The key example:** the same key sent for two *different* auctions at once. Different row locks, so both look, find nothing and insert. The second insert breaks the index.
   - **Today:** a 500, via `DataIntegrityViolationException` and the catch-all handler.
   - **Should be:** 422 `IDEMPOTENCY_KEY_REUSED`, from a handler for that constraint.
5. **Where to keep keys:** not attempted. The concept is an idempotency key store (with at-least-once delivery and the dual-write problem), not rate limiting.
   - **On the bid row (ours):** atomic with the bid and no extra system, but never expires and covers one endpoint only.
   - **A separate table with expiry:** works for any endpoint and can store full responses; needs a cleanup job.
   - **Redis with a TTL:** fast and self-expiring, but outside the database transaction, so a crash between the two writes breaks it.
   - **Required header:** once there's a public API or a mobile app. Optional is fine while our own frontend always sends a key.

### Possible follow-ups

- Map the `uq_bids_bidder_idempotency_key` violation to 422 instead of 500 (question 4).
- Move the key lookup above the bidder load and the clock read, so a replay does less work.

Challenge 10 complete, and with it Milestone 6, the bidding engine. The bidder is still chosen from a demo picker until sign-in (Milestone 5).

---

## Session 23 - 2026-11-16 - Product decisions

You answered the six open product questions. They're now under "Product decisions" in `business-rules.md`.

| Question | Decision | Code impact |
|---|---|---|
| First bid | At least the starting price | None, already R5 |
| Anti-sniping | No, the end time stays fixed | None |
| Leader raises own bid | Yes, with the usual increment (R26) | None, `acceptBid` already allows it. New test `AuctionTest.letsTheLeaderRaiseTheirOwnBid` |
| Reserve price | No | None |
| Auction length | 10 minutes to 4 months (R24) | Checks next to R14 in `AuctionService` (session 24) |
| Paise | Whole rupees only (R25) | Validation on the request DTOs, ₹1 steps in the UI (session 24) |

- **"4 months" is 120 days.** The server compares UTC `Instant`s, and calendar months differ in length (Feb vs Mar). A fixed number of days is simpler to test and explain.
- **The database stays `NUMERIC(12, 2)`.** Whole rupees is a rule about input, not storage, so paise can come back without a migration.
- **Existing dev data already follows both new rules:** no paise anywhere, and every auction is between 10 minutes and 4 months long.

**Correction:** session 22 called Milestone 6 complete, but **US-24 "My bids"** is still open. It needs to know who "me" is, so it moves into the sign-in work (Milestone 5).


---

## Session 24 - 2026-11-16 - Auction length limits and whole rupees (R24, R25)

At your request, I implemented both rules myself instead of setting them as a challenge.

**R24, auction length.** `AuctionService.validateTimeWindow` already checked R14 (the end comes after the start). It now also measures `Duration.between(start, end)`:

- Under 10 minutes gives 422 `AUCTION_TOO_SHORT`.
- Over 120 days gives 422 `AUCTION_TOO_LONG`.
- Exactly 10 minutes and exactly 120 days are allowed.

Because create and update share this method, editing a draft gets the same limits. The auction form (`auctionForm.ts`) checks the same limits, so the user sees the error before submitting.

**R25, whole rupees.** I first used `@Digits(integer = 10, fraction = 0)`, and 11 existing tests failed. **Gotcha:** Hibernate Validator counts the decimal places as written, so `100.00` fails even though it's a whole number. The fix is a small custom constraint, `common.WholeRupees`, which checks `value.stripTrailingZeros().scale() <= 0`:

- `100` and `100.00` pass; `100.50` fails with 400 "must be in whole rupees".
- `@Digits(fraction = 2)` stays, so the value still fits `NUMERIC(12, 2)`.
- In the UI, the auction form uses zod `.int()`. The bid box steps by ₹1, shows "Whole rupees only" and disables **Place bid** when the amount has paise.

**Tests:** backend 101/101, frontend 19/19. The form tests use a November-to-March window, so a daylight-saving change can't shift the 120-day boundary on machines that use a DST time zone.

---

## Session 25 - 2026-11-16 - Sign-in plan: add Google

You asked for **Sign in with Google** alongside email and password, before starting the authentication challenge.

**The design:** Google proves who the user is, and Biddly still issues its own session.

1. The frontend shows Google's button. Google gives the browser an **ID token**, a JWT signed by Google.
2. The frontend posts it to `POST /api/v1/auth/google`.
3. The backend verifies it (signature, issuer, audience, expiry, verified email) and finds or creates the account by Google's `sub`.
4. It then issues the **same** access JWT and refresh cookie as a password sign-in.

**Why this flow and not the server-side authorization code flow:**
- **No client secret:** the ID token flow needs only the public client ID, which keeps secrets out of Git and out of the dev setup.
- **One session format:** every later part (11c, WebSocket in M7) only ever sees Biddly tokens, whatever the sign-in method.
- **Testable:** a `GoogleTokenVerifier` interface lets tests sign fake tokens with a test key, so the test suite never calls Google.
- The authorization code flow is still worth knowing for interviews; the primer covers the difference.

**Order:** 11a register, 11b sign in and tokens, 11c protect the API, 11d Google. Google comes last because by then "issue a session" exists, and 11a-11c need no Google Cloud setup.

**Data model:** `password_hash` stays nullable (Google-only accounts), plus `google_subject` (unique when present) and `role`. A check makes sure each account has a password or a Google ID.

**Two decisions for you before 11a** (Product decisions 7 and 8 in `business-rules.md`):
- Google sign-in with an email that already has a password account. Recommended: refuse and ask for the password, because Biddly doesn't verify emails at registration (account pre-hijacking).
- Roles. Recommended: `USER` and `ADMIN`; "seller" is ownership, not a role.

New docs: the Challenge 11 outline in `CHALLENGES.md`, rules R27-R31, US-32, and `docs/learning/authentication-primer.md`.

**Decided the same day:**
- **Decision 7: refuse** (`409 ACCOUNT_EXISTS`, R31).
- **Decision 8: `USER` and `ADMIN`, with seller approval** (R32). Every user can bid; creating auctions needs a seller status of `APPROVED`, which an admin grants. You chose approval from the start over "everyone can sell".
  - This adds part **11e**, plus stories US-33 (request seller access) and US-43 (approve seller requests).
  - The first admin comes from the `BIDDLY_BOOTSTRAP_ADMIN_EMAIL` environment variable, so no admin credentials are in Git.
  - Existing seed sellers start as `APPROVED`, so the dev auctions keep working.

---

## Session 26 - 2026-11-23 - Challenge 11a starter: registration

You finished primer sections 1-3 (stateless tokens, cookie storage, password hashing), so I set up Challenge 11a.

**What I prepared:**
- **Spring Security, but open.** Adding the library alone would lock every endpoint behind a generated login. `SecurityConfig` sets `permitAll` for now, turns off CSRF, form login and HTTP Basic, and makes sessions stateless. 11c replaces `permitAll` with real rules.
- **Spring Boot's default user is switched off** (`UserDetailsServiceAutoConfiguration` excluded). Otherwise every start printed "Using generated security password", for a user Biddly never uses.
- **V4 adds only `role`.** I'd planned to add `google_subject` and `refresh_tokens` here too, but each part now adds its own migration. A migration can't change once applied, so it shouldn't contain guesses about later parts.
- **409 vs 422:** a new `ConflictException` (409) for "this clashes with existing data", next to `BusinessRuleException` (422) for "this request breaks a rule".
- **`RegisterRequest.toString()` hides the password.** A record's generated `toString` prints every field.

**Two gotchas the tests cover:**
- **BCrypt's limit is 72 bytes, not 72 characters.** `@Size(max = 72)` counts characters, so 25 `₹` signs (75 bytes) get through. Current Spring Security then makes `encode` throw an exception, which would be a 500; older versions silently cut the password short. The service has to check the bytes itself.
- **Check-then-insert races.** Two sign-ups can both pass `existsByEmailIgnoreCase`. The unique index stops the second, but as a `DataIntegrityViolationException`. `RegistrationRaceIntegrationTest` makes the race happen every time with a `PasswordEncoder` that pauses for 500 ms.

**How I checked the tests:** I backed up the stub, wrote a temporary solution, enabled the tests, ran them, then restored the files and touched them.
- The temporary solution passed all 13 tests.
- Without the `catch` around `save`, the race test failed: three of the four requests got 500s.

**Results:** backend 102 tests pass with 12 skipped; frontend 23/23, with type check and lint clean.

**Your running backend** has to be restarted, because DevTools can't load a new library. Its automatic restart after my build fails because the Spring Security classes are missing.
---

## Session 27 - 2026-11-23 - Challenge 11a: registration

You implemented `AuthService.register`. It took four rounds:

| Round | Tests passing | What was wrong |
|---|---|---|
| 1 | 7 of 13 | No lower-casing or trimming; the length check counted characters, not bytes; the race wasn't handled |
| 2 | 7 of 13 | The name was lower-cased too; the byte check measured the hash (always 60) and ran after `encode`, which had already thrown |
| 3 | 11 of 13 | `catch (ConflictException)`, but `save` never throws our own exception |
| 4 | 13 of 13 | `catch (Exception)` passed the tests, but would report a database outage as "Email is already taken" |

**The final version:**
1. Trim the name, and lower-case the email with `Locale.ROOT`.
2. Check the password's bytes.
3. Check the email.
4. Hash, then save.
5. Catch `DataIntegrityViolationException`. Answer `EMAIL_TAKEN` only if the message names `uq_users_email_lower`; re-throw anything else, so it becomes a logged 500.

The cheap checks run before the 100 ms hash.

**Lessons:**
- **Catch only what you can answer.** A broad `catch` hides real failures under a wrong message, and the global handler never logs them.
- **Check-then-insert needs the database as the final judge.** It's the same layering as Challenge 8: the service check gives the friendly answer, and the unique index gives the guarantee.

**Review answers** (average about 4.5/10):
- **Strong:** the second half of Q2 (not every integrity error is a duplicate email).
- **Missed:**
  - Q1: emails *can* contain capitals; a stored canonical form keeps every later comparison simple.
  - Q2: the race is why the index is needed.
  - Q3: you mixed in pre-hijacking, but email verification fixes both.
  - Q4: what actually happens: a 500 today, silent truncation in older versions.
  - Q5: logs and error trackers are where passwords leak.
  - Q6: unanswered; it's about wearing out the CPU, and rate limiting.
- The sign-up enumeration trade-off is now recorded in `business-rules.md`.

**Results:** backend 114/114 (13 for 11a), frontend 23/23. Next is 11b: sign in, the JWT access token, the refresh cookie and sign out. Read primer sections 4 and 5 first.
---

## Session 28 - 2026-11-23 - Challenge 11b starter: sign in, tokens and sign out

You answered primer sections 4 and 5, so I set up Challenge 11b. Your code is `AuthService.login`, `SessionService.refresh` and `SessionService.logout`; everything around them is ready.

**What I prepared:**
- **Tokens:**
  - The access JWT is signed with HS256 by Spring Security's own JWT support (the OAuth 2 resource server library). It isn't hand-written.
  - The key comes from `JWT_SECRET`. Production has no default, and a key under 32 bytes stops the app from starting.
  - The dev and test keys are in `application.yml` on purpose: they are public and must never be used anywhere else.
- **Refresh tokens:**
  - 32 random bytes from `SecureRandom`.
  - The database stores only their SHA-256 hash, in the V5 table `refresh_tokens`. V5 is already applied to your dev database: your backend's automatic restart ran it.
- **The cookie:**
  - `HttpOnly`, so scripts can't read it.
  - `SameSite=Strict`, so other sites can't make the browser send it.
  - `Path=/api/v1/auth`, so it travels only to the auth endpoints.
  - `Secure` everywhere except dev, which runs on plain `http://localhost`.
- **Only `/auth/me` is protected so far.** Everything else still lets every request through until 11c.
- **Frontend:**
  - The access token is kept only in memory.
  - The session is restored with one refresh call on page load.
  - Refreshes are single-flight: React's StrictMode runs effects twice in development, which would send the same refresh cookie twice and trip the reuse detection you're about to build.
  - Auth requests never carry the access token, because an expired one in the header would make Spring Security answer 401 before `/refresh` could run.
- **Demo password:** the dev seed gives Asha, Rohan and Meera the password `biddly-demo`. It's public on purpose and exists only in dev.

**How I checked the tests:** as in 11a: back up the stubs, write a temporary solution, enable the tests, run them, restore the files.
- The temporary solution passed all 34 auth tests.
- **Without `noRollbackFor`, the reuse test failed.** The reuse check revokes every session and then throws a 401, and by default that exception rolled the revocations back. This is Hint 3.
- **`matches` doesn't throw for long passwords.** In Spring Security 7.1.1, a 75-byte password makes `BCryptPasswordEncoder.matches` return `false`, so sign-in needs no byte check. Only `encode` throws. The 75-byte test stays as a guard.

**Results:** backend 140 tests pass with 21 skipped; frontend 29/29, with type check and lint clean.

**Your running backend** has to be restarted: there's a new library (the OAuth 2 resource server).
---

## Session 29 - 2026-11-24 - Challenge 11b: sign in, tokens and sign out

You implemented `AuthService.login`, `SessionService.refresh` and `SessionService.logout`.

**`login` took five rounds:**

| Round | Login tests passing | What was wrong |
|---|---|---|
| 1 | 2 of 10 | `encode(password).equals(hash)` is never true (a new salt each time), so the password was never checked and a wrong one signed in; wrong exception types |
| 2 | 2 of 10 | A case-sensitive `getEmail().equals(...)` refused `Priya@Example.com`; the suspension branch was unreachable (`else if (!check && ...)` after `if (!check) throw`) |
| 3 | 3 of 10 | An unknown email crashed with a `NullPointerException` (the user was used before the null check); the wrong message |
| 4 | 10 of 10 | Correct; leftover redundant conditions |
| 5 | 10 of 10 | Refactored with `orElseThrow` and one `wrongCredentials()` factory |

**`refresh` took three rounds:**
1. It wouldn't compile.
2. The lookup used the raw token instead of its hash, `revokeAllForUser` got the token's id instead of the user's, and expired was checked before revoked.
3. All passing, including `noRollbackFor`.

**`logout` took three rounds.** It threw on a missing or unknown token, then crashed hashing `null`. It ended as a `null` guard plus `ifPresent(token -> token.revoke(...))`.

**Lessons:**
- **`matches`, never `encode` + `equals`.** A salted hash is different every time; `matches` reads the salt back out of the stored hash.
- **Let `Optional` decide.** `orElseThrow` and `ifPresent` remove every `null` variable, and with them both `NullPointerException`s from this session.
- **A rule that says "never fails" means no `throw` at all.** Sign-out with nothing to sign out is already done.
- **Check order is part of the security.** Password before suspension, so a wrong password reveals nothing. Revoked before expired, so an old stolen token still sets off the alarm.

**Review answers** (average about 3.5/10). The full model answers are in the chat.
- Q1 (3): **slowness only protects guessable secrets.** 256 random bits can't be brute-forced, and SHA-256 is deterministic, so you can look a token up by its hash.
- Q2 (6): right about the rollback. It's Spring's rule (unchecked exceptions roll back), and without `noRollbackFor` the thief's newest token survives.
- Q3 (2): backwards. The lock queues the second tab, which then finds the token rotated and looks exactly like a thief, so every session ends. The fixes are a grace period or tabs taking turns.
- Q4 (4): inverted. A fast answer means no account exists; a slow one means it does. The fix is a dummy-hash comparison.
- Q5 (2): not the filter chain. `SameSite=Strict` keeps the cookie off cross-site requests, and header-based auth can't be forged from another site.
- Q6 (4): a cookie would make every endpoint open to CSRF. Accepting an access token needs only the shared `JWT_SECRET`, no database.

The Q3 and Q4 trade-offs are now recorded in `business-rules.md`.

**Results:** backend 142/142 with nothing skipped (34 for 11b); frontend 29/29. Next is 11c: protect the rest of the API, take the seller and bidder from the token, and add "My bids".
---

## Session 30 - 2026-11-24 - Authentication reference

You asked for one place that explains sign-in and access end to end, with the algorithms named. I wrote [authentication.md](authentication.md):
- **Diagrams:** the big picture, plus a sequence diagram for each flow: register, sign in, checking a request, refresh, reuse detection, page load and sign out. There's also a state diagram for one refresh-token row.
- **The algorithms:** BCrypt with its salt and cost, HS256 JWTs, SHA-256 refresh-token hashes and `SecureRandom`.
- **Reference tables:** threats and defences, known trade-offs, what's protected today, and where the code is.

It describes the code as it is, not the plan. It ends with what each later challenge (11c, 11d, 11e) has to add to it, and `AGENTS.md` now asks for it to be updated whenever authentication or authorization changes.
---

## Session 31 - 2026-11-24 - Challenge 11c starter: protect the API

You asked for 11c. Your code is the ownership check (R1) in `AuctionService` and "My bids" (`BidService.listMyBids`, US-24). Everything around them is ready.

**What I prepared:**
- **Deny by default (R29).** `SecurityConfig` lists what's public (browsing, the auth endpoints, the health check) and ends with `anyRequest().authenticated()`. An endpoint added later is protected even if nobody remembers to list it. `ApiSecurityIntegrationTest` shows `GET /api/v1/not-a-real-endpoint` getting `401`, not `404`.
- **JSON errors from the filter chain.** `JsonSecurityErrors` sends `UNAUTHENTICATED` (no token), `INVALID_ACCESS_TOKEN` (bad or expired token) and `FORBIDDEN` (for 11e) in the usual `ApiError` shape.
- **Identity from the token.**
  - `sellerId` and `bidderId` are gone from the request bodies. Controllers pass `CurrentUser.id(jwt)`, the signed `sub` claim.
  - This was mechanical, so I did it. Your part is what the service does with the id.
  - `updateAuction`, `publishAuction` and `cancelAuction` already receive `userId`, but don't use it yet.
- **CORS became a `CorsConfigurationSource` bean.** With `.cors()` in the filter chain, the browser's preflight `OPTIONS` (which never carries a token) is answered before the token check.
- **Tests:**
  - `AccessTokens.bearer(jwtService, user)` signs a real token for a test user. The bid, idempotency and race tests now send one per bidder.
  - 12 new enabled tests in `ApiSecurityIntegrationTest`.
  - 13 disabled ones: 6 ownership unit tests, 2 ownership tests over HTTP, and 5 in `MyBidsIntegrationTest`.
  - The "My bids" data is placed through the real API, in an order where the auction with the newest activity isn't the one with *my* newest bid. That catches sorting by the wrong time.
- **Frontend:**
  - `http.ts` refreshes once and retries on a `401`, keeping the same `Idempotency-Key`. 4 new tests.
  - `RequireAuth` guards the create, edit and My bids pages (US-31).
  - The "Bid as" picker is gone; the panel says **Sign in to bid** when signed out, and "This is your auction" to the seller.
  - Seller actions show only for the seller. A **My bids** page and header link.
- **Docs:** the Challenge 11c brief, and `authentication.md` sections 6, 9, 10, 11, 12 and 13.

**How I checked the tests:** as before: back up the starter files, write a temporary solution, enable the tests, run them, restore.
- The temporary solution passed all 13 challenge tests. It was a three-line owner check after each `findById`, and one JPQL query with `max(b.amount)`, `max(b.placedAt)`, `group by` and a constructor expression.
- Without the solution the ownership tests fail, because the action goes through, and the "My bids" tests get `501`.

**Results:** backend 165 tests, 152 pass and 13 skipped; frontend 36/36, with type check and lint clean.

**Your running backend** picks the changes up through DevTools. If the restart looks stuck, stop it and run `.\mvnw.cmd spring-boot:run` again.
---

## Session 32 - 2026-11-24 - Challenge 11c: ownership and "My bids"

You implemented the ownership check (R1) in `AuctionService` and "My bids" (US-24).

**The ownership check took three rounds:**

| Round | Check | What happened |
|---|---|---|
| 1 | `!auction.getSeller().equals(userId)` | A `User` is never equal to a `Long`, so **everyone** got `403`, the seller too. 10 tests that passed before failed |
| 2 | `getSeller().getId().compareTo(userId) < 0` | The tests passed, but the rule was wrong: it refused only callers with a *bigger* id than the seller. Rohan (2) could change Meera's (3) auctions, and Asha (1) everyone's. The tests missed it because their seller always had the lower id |
| 3 | `getSeller().getId().compareTo(userId) != 0` | Correct |

I added `refusesSomeoneElseWhateverTheirIdIs`, where the seller has the higher id, so round 2's bug can't come back.

**"My bids":** you weren't comfortable with JPQL yet, so we built the query step by step. In order: filter by `b.bidder.id`, `join b.auction a`, `group by` with `max(b.amount)` and `max(b.placedAt)`, `left join a.leadingBidder lb` with a `case` for `leading`, `order by max(b.placedAt) desc`, and a constructor expression into `MyBidResponse`. I then gave you the assembled query; you wired it into `BidRepository` and `BidService`. It's one SQL statement however many auctions you've bid on, so there's no N+1.

**Lessons:**
- **`equals` across types compiles but is always false.** `equals(Object)` accepts anything, so the compiler can't warn you. Compare ids with ids.
- **"Not the same" is `!=`, not `<`.** A test that passes isn't proof: ask which inputs the tests *don't* try.
- **`group by` rule:** every selected column is either inside an aggregate or listed in `group by`.
- **A path like `a.leadingBidder.id` makes an inner join.** Use an explicit `left join` when the relationship can be `null`.

**Review answers** (average about 3/10). The full model answers are in the chat.
- Q1 (4): right about what an attacker could do. The bug class is **IDOR** (Broken Object Level Authorization, OWASP API #1), not `AuctionService`. Before 11c the write endpoints didn't even need a token. React can't fix it because attackers call the API directly with `curl` or DevTools.
- Q2 (6): (a) and (b) `401`, (c) `403`, all correct. (d) is **`422 SELF_BIDDING_NOT_ALLOWED`**: Rohan may bid in general, and the request breaks a business rule (R3). 401 is "who are you?", 403 is "not allowed to touch this", 422 is "allowed to try, but it breaks a rule".
- Q3 (8): correct. Missing: listing protected endpoints **fails open** (a forgotten endpoint is public and nobody notices); deny by default **fails closed** (it answers `401` and you notice in testing). `/me/bids` was protected without touching `SecurityConfig`.
- Q4 (0): not understood. Every error tells the caller something. If status and time rules ran before ownership, a stranger could probe someone else's auction (`AUCTION_NOT_DRAFT`, `START_TIME_IN_PAST`) and learn its state: an **oracle**. The 404 comes first because you can't own what doesn't exist, and auctions are public anyway.
- Q5 (0): not understood. A `401` from the filter means the controller never ran, so retrying is safe for *any* endpoint. The danger for "transfer money" without a key is a **timeout**: the server may have done the work and the reply was lost, so a retry pays twice. The Idempotency-Key (Challenge 10) covers that. Retry only once, so a broken session can't loop through refreshes.
- Q6 (1): `304 Not Modified` is the browser's cache, not security. The public list shows **everyone's drafts to anyone**. The fix is to keep `DRAFT` out of the public list, add `GET /api/v1/me/auctions` for a seller's own auctions, and answer `404` to others for a draft's details.

**Also this session:** you asked for test data, so I added 10 auctions (TV, fridge, AC, scooter, car) to your local dev database only: 5 live and 5 scheduled, from Asha, Rohan and Meera. They're not in a migration, so they aren't in Git.

**Results:** backend 166/166 with nothing skipped; frontend 36/36. Next is 11d, Sign in with Google.

---

## Session 33 - 2026-11-24 - Challenge 11d starter: Sign in with Google

You asked for 11d. Your code is checking Google's ID token (`GoogleTokenVerifier.verify`, R30) and the account rules (`GoogleSignInService.signIn`, R30 and R31). Everything around them is ready.

**What I prepared:**
- **Migration V6:** `users.google_subject` with a unique index; null for password accounts. `User.fromGoogle(name, email, sub)` makes an account with no password, and `UserRepository.findByGoogleSubject` finds it again.
- **Google's keys.** `GoogleConfig` builds a `NimbusJwtDecoder` from Google's JWKS URL that accepts only RS256. It checks the signature and the expiry; the claims are your part.
  - It's deliberately **not** a `JwtDecoder` bean. The resource server uses the one `JwtDecoder` bean for Biddly's own access tokens, and a Google token must never pass as one.
  - The keys are fetched on the first Google sign-in, not at startup, so the app and the tests start without the network.
- **Configuration:** `biddly.auth.google.client-id` from `GOOGLE_CLIENT_ID`, empty by default (every Google token is then refused).
- **Endpoint:** `POST /api/v1/auth/google` with `GoogleSignInRequest(idToken)` (its `toString` hides the token). It answers exactly like `/login`, through the same private `withSession` and `SessionService.issue`.
- **Tests:**
  - `GoogleTestTokens` signs fake Google tokens with a test RSA key pair, and `GoogleTestTokens.Config` swaps in a verifier that trusts that key. No test calls Google.
  - Disabled: `GoogleTokenVerifierTest` (13) and `GoogleSignInIntegrationTest.Challenge11d` (6).
  - Enabled: a blank `idToken` is `400`, and a Google-only account can't sign in with a password. That one needed no new code: your 11b `login` already gives a `null` hash the vague `401`, because `BCryptPasswordEncoder.matches` returns `false` for it.
- **Frontend:**
  - `GoogleSignInButton` loads Google's script and draws Google's own button under an "or" divider on the sign-in page.
  - It's hidden until `VITE_GOOGLE_CLIENT_ID` is set in `frontend/.env.local` (not committed), so the page looks the same until you do the Google setup.
  - `signInWithGoogle` in `session.ts` starts the same session as a password sign-in. 1 new test.
- **Docs:** the Challenge 11d brief with the Google Cloud setup steps, and `authentication.md` section 4.1 (sequence diagram, each check and what it stops, RS256, pre-hijacking), plus sections 1, 11 and 13.

**One thing I left out on purpose:** `database-design.md` planned a check constraint that every account has a password or a Google ID. Most integration tests save users made with `new User(name, email)`, which have neither, so the constraint would break them. The application already guarantees it: registration needs a password, and Google sign-in sets `google_subject`.

**How I checked the tests:** as before: back up the starter files, write a temporary solution, enable the tests, run them, restore.
- The temporary solution passed all 19 challenge tests, and `AuthSessionIntegrationTest` still passed.
- Without it, the verifier tests get `UnsupportedOperationException` and the HTTP tests get `501`.

**Results:** backend 185 tests, 168 pass and 17 skipped (the disabled parameterized test counts once); frontend 37/37, with type check and lint clean.

**Your running backend** picks the changes up through DevTools and applies V6 to your dev database. If the restart looks stuck, stop it and run `.\mvnw.cmd spring-boot:run` again.

---

## Session 34 - 2026-11-25 - Challenge 11d: Sign in with Google

You implemented `GoogleTokenVerifier.verify` (R30) and `GoogleSignInService.signIn` (R30, R31). Before writing code, we spent time on the concepts.

**Concepts we went through first:**
- **The client ID is not a secret,** and it isn't related to `JWT_SECRET`. It's Biddly's public name at Google, and it appears as `aud` in every token. `JWT_SECRET` signs Biddly's own tokens. Google's client *secret* (`GOCSPX-...`) isn't used by this flow.
- **The Google ID token is used once,** at `/auth/google`. Every later request carries Biddly's own HS256 token. Google does the identity proof; Biddly does the session and all authorization.
- **ID token vs access token:** an ID token says who the user is. An access token calls Google's APIs, for example to add auctions to Google Calendar with the `calendar.events` scope, which would need the authorization code flow and the client secret. A plain "Add to Google Calendar" link needs no token at all.
- **A JWT is signed, not encrypted.** The backend doesn't decrypt anything: it verifies the token, and only then trusts `sub`.
- **`sub`** is a claim in the payload: Google's permanent account ID. The public keys come from Google's JWKS URL, found through the OpenID discovery document, and are chosen by the header's `kid`.
- **The display name identifies nobody.** Two accounts may share a name; only `id`, `email` and `google_subject` are unique.
- **Production:** a separate OAuth client with an HTTPS origin; `GOOGLE_CLIENT_ID` at runtime, but `VITE_GOOGLE_CLIENT_ID` at *build* time; the consent screen must be published.

**`verify` took three rounds:**

| Round | Problem | Effect |
|---|---|---|
| 1 | `claims.get("aud").equals(clientId)` | `aud` is a `List<String>`, so every valid token got 401 |
| 1 | No try/catch around `decode` | Expired, forged and garbage tokens got a 500 |
| 1 | `.toString()` on missing claims; `email` and `name` swapped | NPEs, and users created with their name as their email |
| 2 | `catch (JwtException ex) { throw ex; }` | Still a 500: catching and rethrowing changes nothing |
| 2 | `jwt.getIssuer()` | Returns a `URL`, so `accounts.google.com` without `https://` threw `IllegalArgumentException` |
| 2 | No fallback for a missing `name` | `null` names |
| 3 | `throw invalidGoogleToken()`, `getClaimAsString("iss")`, the name fallback | Correct: 13/13 |

**`signIn` took two attempts, then I gave you the structure:**
- Both attempts called `user.get()` on an empty `Optional`, so a first sign-in got a 500.
- They ran the email check for every sign-in, so a returning Google user would get `409` from their own email.
- The second attempt built a `new User(...)` from the empty `Optional` instead of from Google's identity, without `googleSubject`, and never saved it.
- The final version has one `user` variable for both paths. The email check happens only inside "no account has this `sub`". It uses `existsByEmailIgnoreCase` (a yes or no, without loading the row) and saves `User.fromGoogle(...)`. Then the suspension check and `issue(user)`.

**Lessons:**
- **Translate library exceptions into your own errors.** Catch the narrow type (`JwtException`) around the one call that throws it, and throw your API's error.
- **Know the type a getter returns.** `getAudience()` is a list and `getIssuer()` is a URL. `equals` across types compiles and is always false: the same trap as 11c's `getSeller().equals(userId)`.
- **`Optional.get()` without a check is a bug waiting for the empty case.** Use `orElse`, `orElseThrow` or `isPresent` with an `else`.
- **Run a rule only in the branch it belongs to.** R31 is about accounts you would *create*, not every sign-in.

**Also:** I removed unused imports from both files (`List`, `Map` and `Objects`; `Optional`), with no logic change. I also removed the `@Disabled` markers once each part passed.

**Review answers** (average about 3/10). The full model answers are in the chat.
- Q1 (6): right that OpenID Connect gives the ID token and an access token is for Google's APIs. Missing why it matters: an access token isn't issued *for Biddly*, so any app the user ever granted access to could replay theirs here and sign in as them. Only an ID token's `aud` says which app it's for.
- Q2 (2): `sub` isn't secret and isn't configured anywhere; the client ID and origins are. Getting a real token with `aud` = Biddly needs your Google account, or a script running on Biddly's own page. Without the `aud` check it's easy: **token substitution**. The attacker's own site with Google sign-in collects your real, Google-signed token and replays it to `/auth/google`.
- Q3 (0): not sure. Emails move and get reused: a company gives an ex-employee's address to a new hire, an admin renames an account, a domain expires and is bought by someone else. `sub` never changes and is never reused.
- Q4 (3): the attacker registering first is right, and you spotted the real cost of R31 (the owner is blocked). The danger itself was missing: with auto-linking, the victim signs in with Google to the attacker-made account, fills it with their data, and the attacker still has the password. The long-term fix is email verification plus password reset.
- Q5 (3): the signature doesn't add `sub` and `aud`; it **proves** that Google wrote those claims and nobody changed them. A bare email from the browser can be sent by anyone with `curl`.
- Q6 (3): keys are picked by the header's `kid`, not by trying each one. An unknown `kid` makes Nimbus fetch the JWKS again, which costs one request, invisibly. A key copied into config would break every Google sign-in at the next rotation, and keep trusting a withdrawn key.

The thread through all six: who is making this statement, and how do we know?

**Results:** backend 187/187 with nothing skipped; frontend 37/37, with type check and lint clean. Next is 11e, seller approval.

---

## Session 35 - 2026-11-25 - Challenge 11e starter: seller approval

You asked for 11e. Your part: the three seller-status moves on `User`, the three `SellerService` methods, and a new first step in `createAuction` (R32, US-33, US-43). Everything around them is ready.

**What I prepared:**
- **Migration V7:**
  - `users.seller_status` (default `NONE`, with a check constraint) and `users.seller_requested_at`.
  - Everyone who already has an auction becomes `APPROVED`, so nobody loses what they could do yesterday. The dev seed approves the three demo users.
  - A **partial index** on `seller_requested_at WHERE seller_status = 'PENDING'`: the admin queue reads only those rows, and the index stays tiny.
- **Roles from the token.** Our access tokens carry `role`, but Spring's default converter reads only `scope`, so nobody ever had `ROLE_ADMIN`. `SecurityConfig.roleFromToken()` maps `role` to `ROLE_USER` or `ROLE_ADMIN`, and `/api/v1/admin/**` now needs `hasRole("ADMIN")`.
- **The first admin.** `AdminBootstrap` promotes the account whose email is in `BIDDLY_BOOTSTRAP_ADMIN_EMAIL` at startup. No admin password exists anywhere: you sign up as usual, and the environment says which account is the admin.
- **Endpoints:**
  - `POST /api/v1/me/seller-request`;
  - `GET /api/v1/admin/seller-requests` (ready: `listPendingRequests`, oldest first);
  - `POST .../{userId}/approve` and `.../reject`.
- `AccountResponse` now has `sellerStatus`, so `/auth/me` and sign-in tell the frontend.
- **Tests:**
  - `TestUsers` makes approved sellers, admins, and users in any status.
  - Tests that create auctions now use approved sellers: `AuctionServiceTest` stubs the seller once in `setUp`, and Meera in `ApiSecurityIntegrationTest` is approved. Without this, your check would break them.
  - Disabled for you: `UserSellerStatusTest` (13), `AuctionServiceTest.SellerApproval` (5), `SellerApprovalIntegrationTest.Challenge11e` (7).
  - Enabled already: 5 HTTP tests of the role rule (`401`, `403`, admin `200`, oldest first, and `aNewAdminNeedsANewToken`), plus `AdminBootstrapTest` (3).
- **Frontend:**
  - **Sell an item** looks the same, but it leads unapproved users to the new `/become-a-seller` page, where they see their status and can ask.
  - While a request is pending, the page checks for a decision every 15 seconds.
  - Admins get a **Seller requests** link with Approve and Reject.
  - `/auctions/new` redirects unapproved users.
  - `canSell` and `sellerStatusCopy` (3 tests), and `session.updateAccount` (1 test), so the header catches up after an approval.
- **Docs:** the Challenge 11e brief, and `authentication.md` section 12.1 (seller-status diagram, the role vs ownership vs state table), plus sections 6, 10, 11 and 13.

**A design point worth noticing:** the **role** is read from the token, but the **seller status** from the database.
- A new admin waits for the next token, up to 15 minutes. That's rare, and it saves a lookup on every admin request.
- An approval works on the very next request, which matters to the person waiting.

**How I checked the tests:** back up the three starter files, write a temporary solution, run the whole suite with the disabled tests switched on, restore. All 220 passed. With the stubs, the new HTTP tests get `501`.

**Results:** backend 206 tests, 195 pass and 11 skipped (each disabled class or parameterized test counts once); frontend 41/41, with type check and lint clean.

**Your running backend** picks the changes up through DevTools and applies V7. To become admin, restart it with `BIDDLY_BOOTSTRAP_ADMIN_EMAIL` set (see "Try it" in the brief).
---

## Session 36 - 2026-12-01 - Challenge 11e: seller approval

You wrote the three seller-status moves on `User`, the three `SellerService` methods, and the new first step in `createAuction` (R32, US-33, US-43).

**How it went:**
- **First run, 10 of 25 tests failed, for three reasons:**
  - `User.requestSellerAccess` stored `Instant.now()` instead of its `now` parameter, so the test's fixed time never came back. The same in `SellerService`, which has a `Clock` for exactly this. Passing the time in is what makes the method testable.
  - `createAuction` threw `BusinessRuleException` (`422`). An unapproved seller is a `403`: the request isn't wrong, *this person* may not do it, and no change to the data helps.
  - The check ran after the time and category rules, so an unapproved user with a past start time heard `422 START_TIME_IN_PAST`, a hint that fixing the date would work.
- **One bug no test caught:** `new ResourceNotFoundException("User", "User not found")` made the message "User User not found was not found." The second argument is the id.
- **Second run:** all 25 passed. After the 404 fix you removed the `Disabled` imports. On wrap-up I removed the three `@Disabled` lines, plus unused imports (`Clock` in `User`; `Instant` and `CurrentUser` in `SellerService`).
- `approveSeller` and `rejectSeller` were right the first time.

**Style notes left as they are (your call):** enums compare with `==`/`!=` (null-safe, and each value exists once) rather than `.equals`; no `else` is needed after a `throw`; two messages start with a space.

**Results:** backend 220/220 with nothing skipped; frontend 41/41, with type check and lint clean. With 11e, all five parts of Challenge 11 are done. The six 11e review questions are at the end of the brief in `docs/CHALLENGES.md`.

---

## Session 37 - 2026-12-01 - Admins sell without asking

You noticed that an admin had to ask, and then approve themselves, before selling. You decided admins should be approved sellers by default.

**The options we weighed:**
- **Keep them separate (separation of duties).** Marketplaces often stop staff from selling, because the person who approves sellers and settles disputes shouldn't compete with them. A fair argument, but on Biddly the admin is the owner.
- **Let the role skip the check:** `createAuction` allows `APPROVED` *or* `ADMIN`. Rejected: it mixes a role into a state rule, the database would still say `NONE` (so the UI would keep sending the admin to "Become a seller"), and every future "can sell?" check would need the same exception.
- **Promote and approve together (chosen):** `User.makeAdmin()` sets `role = ADMIN` *and* `sellerStatus = APPROVED`. `createAuction` keeps one rule, and the database stays the truth.

**What changed:**
- `User.makeAdmin()` approves too.
- `AdminBootstrap` used to skip anyone already `ADMIN`. It now also fixes an admin who can't sell yet, so an admin from before this change catches up on the next start.
- **Migration V8** approves every existing admin, including any promoted by hand in SQL.
- 6 tests: `makeAdmin` from each of the 4 statuses, the bootstrap catch-up, and an admin creating an auction over HTTP with an empty queue.

**Results:** backend 226/226; no frontend change was needed, because `/auth/me` now simply says `APPROVED` for admins.

---

## Session 38 - 2026-12-01 - Challenge 11e review questions

Scores: Q1 4, Q2 0, Q3 3, Q4 2, Q5 2, Q6 0 (not answered); about 2 on average.

- **Q1 (4):** right that the server must check, and that the URL is a way round the UI. A user can't change the database, though. The real bypass is sending the request without the UI: `fetch` in the console with their own token, curl, or edited JavaScript. The UI hides for convenience; the server refuses for security.
- **Q2 (0):** a URL rule sees only the path, method and token. "Admin?" is about the caller alone, so it's in the token. "Seller of auction 42?" is a relationship between the caller and a row, so it can only be answered after loading that row (`requireOwner`).
- **Q3 (3):** anything can go in a token; the problem is that it's a 15-minute snapshot. A seller status in the token would delay an approval, and worse, a revocation. The database read is one cheap primary-key lookup on a rare action. Having the role in the token costs the same staleness (`aNewAdminNeedsANewToken`) and saves a lookup on every admin request.
- **Q4 (2):** `START_TIME_IN_PAST` is about the user's own date, not about other auctions. The order decides the message: a `422` says "fix the date and retry", which is a false trail for someone who may not sell at all. Authorization before validation.
- **Q5 (2):** `User` is an entity, not a repository, and saving comes from dirty checking in either place. The rules live with the field they protect; with no setter, every caller goes through the guards. Other callers: `makeAdmin`/`AdminBootstrap`, a bulk "approve all", an expiry job, a CSV import.
- **Q6 (0):** a seeded admin with a password in a public repository is a default credential. The bootstrap holds no secret, only which account. It's safe only if the real owner registered that email *before* the variable takes effect. Biddly doesn't verify emails, so an attacker could register it first and be promoted (pre-hijacking again). Sign up first, preferably with Google, then set the variable and check the logged id.

The thread: where does each fact live, and who can change it?

---

## Session 39 - 2026-12-02 - January 2027 demo auctions

You asked for live auctions on the UI: almost every seeded auction had ended, leaving 1 live.

**Why editing the old seed wouldn't have helped:** the first seed block only inserts when the `auctions` table is completely empty (`WHERE NOT EXISTS (SELECT 1 FROM auctions)`), and yours had 27 rows.

**What I added:** a second block in `R__dev_seed_data.sql` with 18 auctions from Asha, Rohan and Meera, across all six categories:
- **10 live:** `start_time` is an hour before the seed runs, and they end on different days, 3 to 28 January 2027, at 19:00 to 21:00 IST.
- **8 scheduled:** they start at 10:00 IST on 2, 4, 6, 8, 10, 13, 16 and 19 January and run for 3 to 7 days. The scheduler from Challenge 9 starts and closes them on time.
- Each row is guarded by `NOT EXISTS (... WHERE a.title = s.title)`, so the repeatable migration can run again without making copies.

**How it was applied:** your running backend's DevTools restart re-ran the changed `R__` file at 18:30. The API now lists 11 `ACTIVE` (10 new and 1 older) and 8 `SCHEDULED` auctions.

**Note:** the end dates are fixed, so after 28 January 2027 these auctions will all have ended. Shift the dates in the file then, and rename the titles or delete the old rows, because the title guard skips any title that already exists.

---

## Session 40 - 2026-12-02 - Browse every auction, "My auctions" and private drafts

You noticed two gaps: only live auctions could be browsed, and a saved draft had no way back. You chose to have me build it, with drafts hidden from everyone but their seller.

**Backend:**
- `GET /api/v1/me/auctions` (`MyAuctionsController`, `AuctionService.listMine`): the caller's auctions in every status, newest first. One query, `findBySellerIdOrderByCreatedAtDescIdDesc`, with an `@EntityGraph` so the seller, category and leader come in the same query (no N+1). It isn't in the public URL list, so deny by default makes it `401` without a token.
- **R33, private drafts:** `getById(id, viewerId)` filters a draft out unless the viewer is its seller, and the empty `Optional` becomes the same `404` as a missing id. A different status code (`403`) would tell a stranger "something is here". The endpoint stays public, so the controller passes `null` for a visitor.
- **R34, public statuses:** `listByStatus` accepts only `SCHEDULED`, `ACTIVE` and `COMPLETED` (an `EnumSet`); anything else is `400 STATUS_NOT_PUBLIC`, through a new `BadRequestException`. It's a `400`, not an empty list, so a wrong call is loud.
- Two older tests listed drafts publicly and read a draft anonymously; they now publish first or send the seller's token.

**Frontend:**
- `auctionDisplay.ts`: the card's price label and badge by status (ACTIVE keeps the countdown), and `groupByStatus` for "My auctions".
- `AuctionsPage` tabs. The tab is a search parameter, so a refresh, the back button and a shared link keep it.
- `MyAuctionsPage`: groups with drafts first, inline **Publish** (the existing `usePublishAuction`) and **Edit**. The query key `['auctions', 'mine', accountId]` sits under `['auctions']`, so every existing mutation refreshes it, and a different account never sees the cached list.
- The header shows **My auctions** to approved sellers (admins included).

**Checked:** 237/237 backend, 45/45 frontend, lint and type check clean. Against your running backend: `?status=DRAFT` gives 400, a visitor reading draft 3 gets 404, Asha gets 200 and her 27 auctions (2 drafts) from `/me/auctions`.

**Left open (documented in business-rules):** publishing, editing or bidding on someone else's draft still answers `403` or `422`, which shows that an unpublished auction has that id, though not what's in it.

**Follow-up, tidier header:** with My auctions added, an admin's header held nine items and the labels wrapped. Now the bar keeps only the browsing links (Home and Auctions, renamed from "Live auctions" since the page has tabs). The personal pages and Sign out live in an account menu: an avatar with the user's initial, the name (hidden on phones) and a dropdown that shows the name and email. On phones the bar hides the nav links, so the menu lists Home and Auctions there too, and **Sell an item** shrinks to its "+" icon so it no longer runs off the edge. The extra Sell button on My auctions was dropped because the header already has one. Checked in the browser at desktop width and at 375 px.

---

## Session 41 - 2026-12-02 - Google sign-in always refused

**Symptom:** every Google sign-in answered `401 INVALID_GOOGLE_TOKEN`, "Google sign-in failed. Please try again."

**Finding the cause:** that one message covers five checks on purpose (R30), so the response alone can't say which failed.
- Google's public keys: a small Java program on the same JDK fetched `https://www.googleapis.com/oauth2/v3/certs` with HTTP 200, so the network and certificates were fine.
- The client ID: `application.yml` reads it only from `GOOGLE_CLIENT_ID`, with an empty default. The variable isn't set for your Windows user, and today's backend was started without it. An empty client ID means the audience check (`aud` contains our client ID) refuses every real token.

**Fix:**
- The `dev` profile imports `optional:file:./.env.local[.properties]`, so `backend/.env.local` works like `frontend/.env.local`. I created it with the same client ID; `*.local` keeps it out of Git. Tests (profile `test`) and production never read it, and a terminal variable still wins.
- `GoogleConfig` warns at startup when the client ID is empty.
- `verify` logs the reason for a refusal: the decoder's message, the wrong issuer, the audience versus our client ID, or "email not verified". The browser still gets the one vague 401, and the token itself is never logged.

**Slip on the way:** the first version added a second `spring.config` key to the dev section, which already had `spring.config.activate`. YAML refuses duplicate keys, so the test context failed to load; merged into one key. 21/21 Google tests pass.

**Lesson:** a deliberately vague error for the caller needs a precise one in the server log, or it can't be debugged.

**Follow-up, sign-in page while signed in:** typing `/sign-in` or `/register` showed the forms to a signed-in user. `RedirectIfSignedIn`, the mirror of `RequireAuth`, now wraps both routes and sends a signed-in user to `state.from` or `/auctions`, the same target `SignInPage` uses after signing in, so the two redirects can't disagree. It waits out the session restore with the spinner. Registering doesn't sign you in, so the "account created" message still shows. Checked in the browser: signed in, both URLs land on `/auctions`; signed out, `/me/auctions` goes to sign-in and comes back after signing in. Like `RequireAuth`, this only tidies the UI; nothing on the server depends on it.

---

## Session 42 - 2026-12-02 - All auctions for admins, and the winner on ended auctions

You asked for an admin's "My auctions" to show every auction, and for ended auctions to show the winner.

**Backend:**
- `GET /api/v1/admin/auctions` (`AdminAuctionController`, `AuctionService.listAll`): one query with the same `@EntityGraph` as "My auctions". The existing `/api/v1/admin/**` rule already limits it to `ADMIN`, so there's no role check in the controller.
- **R35:** `getById(id, viewerId, viewerIsAdmin)` lets admins open any draft; otherwise the "All auctions" links to other sellers' drafts would 404. `CurrentUser.isAdmin(jwt)` reads the signed `role` claim, the same source as the URL rule.
- **Seeing isn't managing:** R1 is unchanged, so an admin still gets `403 NOT_AUCTION_OWNER` publishing someone else's draft. The UI shows Edit and Publish only on their own drafts.
- 3 tests in `AuctionVisibilityIntegrationTest`.

**Frontend:**
- `AuctionOverview` holds what "My auctions" had, plus a seller line and a "can manage" check. `MyAuctionsPage` and `AllAuctionsPage` are thin wrappers, each calling its own query hook, so no hook is called conditionally.
- The query key `['auctions', 'everyone', accountId]` includes the account. Signing out doesn't clear the cache, so without the id a second account in the same tab could briefly get the admin's cached list.
- `WinnerChip`: a green trophy chip, "Won by <name>", for a `COMPLETED` auction with a leader (R7), and nothing when it closed without bids (R8). On cards it replaces the "+₹ min" increment, which means nothing once bidding is over.
- An admin's menu shows All auctions instead of My auctions; their own auctions are in it, with the same buttons.

**Checked:** against your running backend, with a 5-minute admin token signed with the public dev key: 46 auctions from 4 sellers; an admin opens Anmol's draft; Asha gets 403. In the browser, the Ended tab shows "Won by Rohan Bidder" and "Won by Samyak". I couldn't sign in to your admin account, so look at the All auctions page yourself.

---

## Session 43 - 2026-12-02 - Publishing after the planned start

**Your question:** auction 47 was created at 18:47 IST with a start of 18:56, and published at 19:47. It went live straight away. Is that right?

**Yes, by R15 and R16:** publish refuses only a non-draft or an auction whose end time has passed; a start time that has arrived means `ACTIVE`. R14 ("start not in the past") belongs to create and edit, when the seller is choosing times.

**What it exposed:**
- The stored start time (18:56) said bidding opened 51 minutes before it really did.
- R24's 10-minute minimum was never checked at publish, so a draft published 2 minutes before its end would have been live for 2 minutes.

**Fix (you chose it; I built it), R36:** a late publish sets `startTime = now`, keeps `endTime`, and refuses with `AUCTION_TOO_SHORT` if less than `Auction.MIN_LENGTH` remains. A refusal changes nothing. `MIN_LENGTH` moved onto `Auction`, because an entity can't reach a service's constant, and `AuctionService.MIN_LENGTH` points at it so both checks use one number. Exactly 10 minutes is allowed, matching create and edit.

**Not changed:** auction 47 keeps its stored start of 18:56, since it was published under the old rule. 244/244 backend tests.
