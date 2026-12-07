# PSP Dashboard

Admin portal (super admin) and client portal (merchant admin) of the PSP. React + TypeScript +
Vite, built on the same conventions and styles as `../parking-web`.

## Run

Needs `psp-core` on `http://localhost:8082` (see `backend/psp/README.md`); Vite proxies `/api` to it.

```bash
npm ci
npm run dev        # http://localhost:5174
```

| Task | Command |
| --- | --- |
| Typecheck | `npm run typecheck` |
| Lint | `npm run lint` |
| Tests | `npm test` |
| Production build | `npm run build` |

## Sign-in

Every sign-in walks the steps the backend asks for (`next` in each response): temporary password
change → MFA setup (QR code for Google / Microsoft Authenticator) → MFA code → the role's home
(`/admin/merchants` or `/merchant/methods`). The session token is kept in memory only, so a page
reload signs the user out.
