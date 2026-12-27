# LFML V1 — test candidate

Status: candidate; **not approved for production deployment**.

Scope: browser-local music library metadata, cloud favorites and owned/saved playlists, initiated download history, explicit retain-on-sign-out, secure sign-out, guest isolation. No audio blobs, no credential caching in LFML, no changes to backend authorization or NekoAuth. Storage keys use service origin and the verified local business ID mapped to NekoAuth.

Base: upstream fb3902a07d7d86bd63740aaafaed0dd3078de006. Source integration was prepared against 622940c, and the intervening commits were reviewed: no changed frontend files overlap the integration. The new module blob hashes match the locally authored candidate.

## Verification

- Run `node --test lfml-tests/test_core.mjs` from repository root.
- Run `node --test frontend/tests/*.test.js` using the existing frontend dependencies.
- From frontend: install dependencies and run `npm run build`. The audited upstream has no committed package-lock.json; dependency resolution is therefore not pinned.
- Install Playwright in a disposable Python environment and Chromium, then run `python lfml-tests/test_browser.py`. It tests real IndexedDB and two tabs with mock accounts and mock API responses only. No production credentials or service calls.
- Perform real NekoAuth integration testing on staging with disposable accounts: A saves 1/2/3 and retains on sign-out; refresh and browser restart; B signs in and sees only 4/5; switch back to A; safe sign-out; token revocation and stale requests; concurrent tabs; all music playback and VIP restrictions, downloads, playlist import, PWA update and quota errors.

Local core tests: 14/14 passed against the authored modules. Full project build and real browser/production integration have not been verified locally. The candidate changes account-boundary playback behavior (clear shared playback queue and remount player/page); regression testing is required. No claim of security certification.

## Privacy and operational limits

Same browser profile is not an independent security principal. Anyone sharing it may inspect retained metadata. Explicit retain is a convenience feature, not authentication; never use it to grant VIP or media privileges. Secure sign-out should be verified before use on a shared machine. Local copies may be stale if sync is incomplete. Browser storage may be evicted; download history means initiated only, not confirmed offline files.

Review the complete diff and test results before merging. Do not deploy to production solely because the mock tests pass. Rollback: revert the feature commit, without altering the upstream account database. If desired, clear the LFML IndexedDB and its local pointer via browser site-data controls.
