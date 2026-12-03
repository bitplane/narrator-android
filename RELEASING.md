# Releasing

```sh
git tag v0.1.0
git push origin v0.1.0
```

`.github/workflows/release.yml` then runs the unit tests and builds an APK and an App Bundle, both
signed with the release key. It publishes the APK as a GitHub Release, and the bundle to Play's
production track, which goes live once Google's review passes. Until `PLAY_SERVICE_ACCOUNT_JSON`
is set, the Play step is skipped with a warning. Play refuses an upload if anything was saved in
the Console meanwhile, so the upload retries by itself; "Re-run failed jobs" then repeats only the
upload.

The version code comes from the tag: `major * 10000 + minor * 100 + patch`. Tags must keep going
up.

## One-off setup

1. **The key.** One release key for the app, kept outside the repo. Every update must be signed
   with it.

   ```sh
   keytool -genkeypair -v -keystore ~/Documents/narrator-release.jks -alias narrator \
       -keyalg RSA -keysize 4096 -validity 10000
   ```

2. **GitHub.** The `release` environment, which only `v*.*.*` tags can use, holds the secrets. A
   PKCS12 keystore, which keytool makes, has one password: the store's and the key's are the same.

   ```sh
   gh secret set --env release SIGNING_KEYSTORE_BASE64 < <(base64 -w0 ~/Documents/narrator-release.jks)
   gh secret set --env release SIGNING_KEYSTORE_PASSWORD
   gh secret set --env release SIGNING_KEY_PASSWORD
   gh secret set --env release SIGNING_KEY_ALIAS --body narrator
   ```

3. **Play App Signing.** Play re-signs everything it installs with its own app signing key, and
   Google never hands that key out. To have Play use ours, give it a copy when the app is created
   (export it with the PEPK tool the Console offers); Google won't swap it later. This app missed
   that: Play signs with a Google-generated key (SHA-256 `7D:AA:B4:C6:…:C0:57`, made 1 Dec 2026),
   while GitHub APKs are signed with ours. So GitHub and Play installs can't update each other,
   and switching between them means uninstalling first. Play's key upgrade, under App signing, may
   allow ours later.
4. **The first bundle by hand.** Play's API can't make a new app's first release: upload the
   bundle from the first tag's run (the `release-<version>` artifact) in the Console.
5. **Service account.** In Users and permissions, give the account access to *this app* with
   "Release to production, exclude devices, and use Play App Signing". Access to other apps
   doesn't carry over. Then `gh secret set --env release PLAY_SERVICE_ACCOUNT_JSON < key.json` and
   delete the file.
6. **Play policy forms.** App content: privacy policy, data safety, target audience, content
   rating.
