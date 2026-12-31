# Requests

Crackflix TV asks [Seerr](https://github.com/seerr-team/seerr) for films and
series the library does not have. One rule comes before everything else:

> Every request belongs to the Jellyfin user who is signed in on the TV, also
> on a shared TV, after a switch of profile and after a session has expired.

## What it needs

- Seerr 3.4 or 3.5 connected to the Jellyfin server the TV uses, with new
  sign-ins allowed or the accounts imported. What the app calls was compared with
  the source of 3.4.0 and 3.5.2.
- `crackflix.seerr.url` and `crackflix.seerr.server.id`, see the
  [build guide](README.md#values-of-your-installation). With another Jellyfin
  server the app offers no requests.
- A way for the TV to reach Seerr's API: Seerr's own sign-in and nothing in front
  of it. [A second sign-in page](#a-sign-in-gate-in-front-of-seerr) stops the app.

Without any of these the app says what is wrong and offers to check again.
The library, playback and everything else keep working.

## How a request gets its owner

1. The first time, a page names the profile and asks whether to connect it. As
   with every question that starts on its yes, a press in the first half second
   after it has appeared does not count: it was meant for the page before.
2. Seerr starts a new Quick Connect attempt. The app approves exactly that code
   with the active Jellyfin session. Nobody types a password, and the Jellyfin
   token goes to Jellyfin only.
3. Seerr's `/auth/me` has to name the same Jellyfin user id. Names, addresses
   and Seerr's own numbers are never used for the comparison. Any other answer
   ends the session at once.
4. The session is kept encrypted on the TV, separately for each profile, server
   and address, and is left out of backups. Signing out or removing the profile
   ends it on the server too. If Seerr does not answer then, the app tries again
   three times within about an hour.
5. A press on Request opens a question that names the profile. After the
   confirmation the app proves the account again, looks once more whether the
   profile is still the same and its session settled, and sends the request one
   time. The owner in the answer must be the proven account.
6. If the answer gets lost, the app looks up what happened. It never sends the
   request again without a new confirmation.

When the profile or server changes, everything that belongs to the old one is
dropped: running work, open questions, cookies, results and late answers. If a
confirmed request was not sent because of that, the profile that confirmed it is
told so when it signs in again, and nobody else is.

Leaving the app for a moment is no such change. The app then checks whether to sign
out. Until that is decided nothing is sent, and if the same session stays, everything
goes on.

The client is in `:crackflix:seerr`. Codes, cookies, tokens and titles do not
appear in the log.

## A sign-in gate in front of Seerr

Some installations put a sign-in proxy such as
[OAuth2 Proxy](https://oauth2-proxy.github.io/oauth2-proxy/) in front of Seerr.
The proxy wants a browser session of its own. A TV app has none: cookies of a
phone or computer do not help it, and the proxy does not know Jellyfin's token.
The app recognises such a gate by a redirect, a web page instead of data, or an
empty refusal, and then makes requests unavailable with an explanation. It does
not try to get around it.

Without a gate nothing more is needed: Seerr lets nobody ask for anything before
they have signed in with Jellyfin. If the gate has to stay, opening it for the TV is
a change on the server that needs its own approval. Two ways fit the rule above:

### A. The TV signs in to the gate itself

The identity provider gives the TV its own tokens through the
[device authorization grant](https://www.rfc-editor.org/rfc/rfc8628): the TV shows a
code, and the user signs in on a phone.

- Server: register a public client for the TV with that grant, and let the proxy
  accept bearer tokens for it (`skip_jwt_bearer_tokens` plus the client as an extra
  audience). Role checks of the proxy still apply to such tokens.
- App: a page for the code, encrypted storage for the refresh token of each
  profile, and renewal.
- No new service to run. The TV holds a token that also opens other services
  behind the same proxy if they accept that audience, so give the client an
  audience of its own.

### B. A pairing service

A small service beside Seerr keeps the credentials of the gate on the server.

- The TV shows a code. The user confirms it on a phone, on a page behind the
  existing sign-in.
- The service asks Jellyfin who the TV's session belongs to, compares that with
  the user who confirmed, and gives the TV a short-lived session bound to this one
  user.
- Calls of the TV go through the service, which lets only the API calls of this app
  pass and adds what the gate needs. It must keep Seerr's session of each user
  apart, and it must never use an administrator's key.
- More work, and one more service that must be kept safe. In return no credential of
  the gate ever leaves the server, and access ends by itself.

B is the stricter one. A is the smaller change and enough if a separate audience is
acceptable. In the app both end in the same place: `GateCredentialSource` in
`:crackflix:seerr` supplies a bearer token or cookie for one profile. Today it
supplies nothing.

## Known limits

- A request whose answer got lost is remembered until the app is closed. If the same
  title is asked for again after that, Seerr itself refuses or leaves out what is
  requested already.
- A profile that was signed out before its confirmed request went out is told only as
  long as the app has not been closed.
- Signing out in the original client's pages behind "More settings" deletes the session
  on the TV only. On the server it stays open until it expires. The same happens if Seerr
  cannot be reached for an hour after a sign-out, or the app is closed before.
- If the profile changes in the very moment Seerr answers the sign-in, that session
  stays open on the server until it expires. Nobody has its cookie, so nobody can use it.
- Seerr uses one status code for several refusals. The app tells an exhausted quota and
  a blocked title apart by Seerr's English wording. If that changes, the text becomes
  less precise, nothing else.
- Requests in 4K are not offered.

## What has been verified

| | |
| --- | --- |
| Against a made-up Seerr, on the JVM | Two profiles on one TV: owner of every request, switch of profile while connecting, confirming and sending, leaving the app for a moment, a session of somebody else, expired session and closed gate, refusals and quotas, double presses, lost answers |
| Against a real Seerr (3.5.2) | That its public settings can be read without a gate, from a computer. Signing in and requesting: nothing yet |

Before relying on it, use an installation where test requests are allowed: sign in
two ordinary users on one TV, let each request another title, and look in Seerr
whether both are listed under the right account. An answer without an error is no
proof of that.
