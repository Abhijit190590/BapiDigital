Render & Netlify deployment notes

Required environment variables

Backend (Render service env vars):
- SPRING_DATA_MONGODB_URI: mongodb://<user>:<pass>@host:port/db
- APP_JWT_SECRET: strong random secret >= 32 bytes (do NOT commit this to repo)
- APP_CORS_ALLOWED_ORIGINS: comma-separated origins (e.g. https://your-site.netlify.app)
- PORT: (Render usually sets this automatically)
- APP_SITE_URL: public storefront URL (e.g. https://your-site.netlify.app), used in /sitemap.xml
- APP_CREATE_DEFAULT_ADMIN: set to `true` only for one-time seeding
- APP_ADMIN_DEFAULT_USERNAME: username for initial admin when seeding
- APP_ADMIN_DEFAULT_PASSWORD: password for initial admin when seeding
- APP_WHATSAPP_NUMBER: optional; digits with country code (e.g. 919876543210), used only when the config is first created. Otherwise set it in Admin > WhatsApp Config. Until a number is set, WhatsApp buttons tell visitors ordering is not set up yet.

Frontend (Netlify env vars):
- API_BASE_URL: https://<your-backend>.onrender.com/api

Notes
- The backend requires `APP_JWT_SECRET` in every environment, including local dev (there is no built-in fallback). If missing or shorter than 32 bytes, the application fails fast with an explanatory error.
- Tokens now carry the user's role. After deploying this change, admins must log in again (old tokens have no role and are rejected).
- To seed a default admin account: set `APP_CREATE_DEFAULT_ADMIN=true` plus the two admin credentials on the Render service, then deploy once. After the admin is created, remove or set `APP_CREATE_DEFAULT_ADMIN=false` and rotate the admin password.
- The frontend reads `window.API_BASE_URL` if set (the code also falls back to localhost for dev). On Netlify, set the `API_BASE_URL` environment variable to your Render service URL.
- Actuator health is available at `/actuator/health` (exposed endpoints: health, info).

Render quick steps
1. In Render dashboard, create a new Web Service and connect the repo.
2. Add the required environment variables under the service's Environment tab.
3. Deploy. Use the health endpoint for readiness checks.

Netlify quick steps
1. In Netlify, set `API_BASE_URL` under Site settings -> Build & deploy -> Environment.
2. Ensure the site build/publish points to the `frontend` folder (or upload files directly).

Security recommendations
- Do not store secrets in `application.properties` in the repository.
- Use Render's secret management to store `APP_JWT_SECRET` and DB credentials.
- Enable HTTPS and CORS only for your frontend domain(s).

## Online payments (Razorpay)
Set on Render: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`.
Start with `rzp_test_` keys. In the Razorpay dashboard add a webhook to
`https://<backend>/api/payments/webhook` for `payment.captured` and `order.paid`, using the same webhook secret.
Without keys, online payment is hidden at checkout.

## First-time setup in the admin dashboard
1. Business & Legal: fill in legal name, address, GSTIN, contacts and grievance officer (nothing is pre-filled).
2. Publish the Terms, Privacy, Returns, Shipping, Cancellation and Grievance policies. Have a lawyer review the text.
3. Add country of origin and manufacturer to each product.
4. Create staff accounts (Manager / Support) under Staff & Roles.
5. Check the Compliance page for anything still missing.

The existing admin account becomes the Owner on first start. Everyone must log in again.

