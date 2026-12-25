Render & Netlify deployment notes

Required environment variables

Backend (Render service env vars):
- SPRING_DATA_MONGODB_URI: mongodb://<user>:<pass>@host:port/db
- SPRING_DATA_MONGODB_DATABASE: optional database name; `bapidigital` when not set. It wins over the name in the address above.
- APP_LOG_LEVEL: optional, `INFO` when not set
- APP_JWT_SECRET: strong random secret >= 32 bytes (do NOT commit this to repo)
- APP_CORS_ALLOWED_ORIGINS: comma-separated origins (e.g. https://your-site.netlify.app)
- PORT: (Render usually sets this automatically)
- APP_SITE_URL: public storefront URL (e.g. https://your-site.netlify.app), used in /sitemap.xml
- APP_ADMIN_DEFAULT_USERNAME: username of the store's only owner (3-40 letters, numbers, dots, dashes or underscores)
- APP_ADMIN_DEFAULT_PASSWORD: the owner's password, at least 10 characters with letters and numbers
- APP_WHATSAPP_NUMBER: optional; digits with country code (e.g. 919876543210), used only when the config is first created. Otherwise set it in Admin > WhatsApp Config. Until a number is set, WhatsApp buttons tell visitors ordering is not set up yet.

Frontend (Netlify): no environment variables. `frontend/_redirects` sends `/api/*` and `/sitemap.xml` to the backend, so change the address there if the backend moves.

Notes
- The backend requires `APP_JWT_SECRET` in every environment, including local dev (there is no built-in fallback). If missing or shorter than 32 bytes, the application fails fast with an explanatory error.
- Tokens now carry the user's role. After deploying this change, admins must log in again (old tokens have no role and are rejected).
- The owner account comes from the two `APP_ADMIN_DEFAULT_` settings at every start. It cannot be disabled, deleted or given another role, and any other owner is disabled. A password changed in the admin stays until the setting on Render is changed, so a forgotten password can be reset there. If the settings are refused (for example a short password), the Render log says why and nothing changes.
- The pages call `/api` on their own address (see `frontend/_redirects`). On `localhost` they call `http://localhost:8081/api`. An `API_BASE_URL` setting on Netlify has no effect, because the pages are plain files with no build step.
- Actuator health is available at `/actuator/health` (exposed endpoints: health, info).

Render quick steps
1. In Render dashboard, create a new Web Service and connect the repo.
2. Add the required environment variables under the service's Environment tab.
3. Deploy. Use the health endpoint for readiness checks.

Netlify quick steps
1. Check that the backend address in `frontend/_redirects` is right.
2. Ensure the site build/publish points to the `frontend` folder (or upload files directly).

Security recommendations
- Do not store secrets in `application.properties` in the repository.
- Use Render's secret management to store `APP_JWT_SECRET` and DB credentials.
- Enable HTTPS and CORS only for your frontend domain(s).

## Online payments (Razorpay)
Set on Render: `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET`.
Start with `rzp_test_` keys. In the Razorpay dashboard add a webhook to
`https://<backend>/api/payments/webhook` for `payment.captured`, `order.paid`, `payment.failed`, `refund.processed` and `refund.failed`, using the same webhook secret.
Without keys, online payment is hidden at checkout.

## First-time setup in the admin dashboard
1. Business & Legal: fill in legal name, address, GSTIN, contacts and grievance officer (nothing is pre-filled).
2. Publish the Terms, Privacy, Returns, Shipping, Cancellation and Grievance policies. Have a lawyer review the text.
3. Add country of origin and manufacturer to each product.
4. Create staff accounts (Manager / Support) under Staff & Roles.
5. Check the Compliance page for anything still missing.

The account in `APP_ADMIN_DEFAULT_USERNAME` is the Owner. Everyone else is a Manager or Support, and the Owner can delete them under Staff & Roles.

## Tests
`mvn test` in `backend/` runs the tests. The order, payment, stock and return tests need a MongoDB server and are skipped without one.
To run them, set `TEST_MONGODB_URI` (for example `mongodb://127.0.0.1:27017`). They create their own `bapidigital_autotest_...` database and delete it at the end. Never point this at the live server.
