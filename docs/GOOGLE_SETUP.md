# Google Drive backup setup

About 10 minutes, free, no billing account needed. Menu names are as of late 2026; Google moves
them now and then.

1. Open <https://console.cloud.google.com>, create a project named `FX Journal` and select it.
2. **APIs & Services → Library**: find **Google Drive API** and click **Enable**.
3. **Google Auth Platform → Get started**:
   - App name `FX Journal`, your email as support and contact address.
   - Audience: **External**.
4. **Branding**:
   - Home page: `https://nazrul1git.github.io/fxjournal/`
   - Privacy policy: `https://nazrul1git.github.io/fxjournal/privacy.html`
   - Authorized domain: `nazrul1git.github.io`
5. **Data Access → Add or remove scopes**: add `https://www.googleapis.com/auth/drive.file` only.
   It is a non-sensitive scope.
6. **Audience**: either add your Google account under **Test users**, or click **Publish app** so
   that anyone can sign in.
7. **Clients → Create client**:
   - Application type: **Web application**
   - Authorized JavaScript origins: `https://nazrul1git.github.io` (no path, no slash at the end)
   - For local runs, also add the `http://localhost:<port>` that `./kotlin run` prints.
   - Leave redirect URIs empty.
8. Copy the **Client ID** (it ends in `.apps.googleusercontent.com`). You do not need the client
   secret; never put it in the app or the repository.
9. Give the app the client ID, in one of two ways:
   - On this device: **More → Backup → Google OAuth client ID**, then **Sign in with Google**.
   - For every user: put it in `shared/src/com/nazrul/fxjournal/AppConfig.kt` and push. A web
     client ID is public by design.

Changes in the Google console can take a few minutes to apply. If Google says the origin is not
allowed, check step 7.
