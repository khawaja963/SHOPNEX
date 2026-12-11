# SHOPNEX Password Recovery Backend Contract

The Android app now contains the recovery UI and HTTPS client. Email/SMS OTP must be delivered and verified by a trusted server; it must never be generated or accepted locally.

## Required owner setup

1. Deploy a backend on HTTPS.
2. Register the shop owner's recovery Gmail address and mobile number through a separate authenticated enrollment/verification process. The server must bind these contacts to this SHOPNEX owner/device or license. Do not accept arbitrary destinations supplied by an unauthenticated caller.
3. Configure an email provider (SMTP/API) and an SMS provider (for example, a local SMS gateway or Twilio) using server-side environment secrets. Never put provider keys in the APK or commit them to source control.
4. Replace `https://YOUR-SHOPNEX-SERVER.example` in `app/src/main/res/values/strings.xml` with the real HTTPS API base URL, then rebuild the app.

## Endpoint 1: request OTP

`POST /v1/auth/recovery/request`

Request JSON:

```json
{ "channel": "email", "destination": "owner@example.com" }
```

`channel` is `email` or `phone`. Respond with HTTP 200 and a generic message regardless of whether the destination exists, to reduce account enumeration:

```json
{ "message": "If the account details match, a recovery code has been sent." }
```

The server should generate a cryptographically random, short-lived OTP, store only a secure hash, bind it to the registered owner/contact and channel, enforce per-account/IP rate limits and resend cooldowns, and send it through the configured provider. OTPs should expire quickly (e.g. 5 minutes) and be single-use.

## Endpoint 2: verify OTP

`POST /v1/auth/recovery/verify`

Request JSON:

```json
{ "channel": "email", "destination": "owner@example.com", "code": "123456" }
```

On successful verification respond HTTP 200:

```json
{ "verified": true }
```

On failure respond with HTTP 400/401 and JSON `{ "verified": false, "message": "The recovery code is invalid or expired." }`. Invalidate the OTP after one successful use. Rate-limit failed attempts. Do not accept a new password at this endpoint: the verified app then updates its local salted PBKDF2 password hash.

## Security and limitation

- Use HTTPS only. Do not log OTPs, passwords, or full phone/email destinations.
- Add abuse prevention, audit events, device/license binding, and operational monitoring on the server.
- Because the current app password is local-only, the backend verifies ownership of the recovery contact and authorizes this phone to replace its local password. If the app is reinstalled or data is cleared, recovery will also need a server-side owner/device enrollment and activation record.
- The Android client code is implemented, but end-to-end recovery is not active until a real backend URL, owner contact enrollment, email/SMS providers, and live tests are configured.
