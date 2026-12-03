# Releasing

```sh
git tag v0.1.0
git push origin v0.1.0
```

`.github/workflows/release.yml` then runs the unit tests and builds an App Bundle signed with the
upload key. It publishes the bundle to Play's production track, which goes live once Google's
review passes. Then it downloads the universal APK Play made from that bundle and publishes it as
a GitHub Release. Play re-signs everything it installs with Google's own app signing key, which
Google never hands out. So an APK built here would be signed differently from Play's, and the two
couldn't install over each other. Shipping Play's own APK keeps them compatible.

Play refuses an upload if anything was saved in the Console meanwhile, so the upload retries by
itself. Play takes a while to make the APK, so the download retries too. "Re-run failed jobs"
repeats only what failed. If Play signs with more than one key, the download fails and lists
them; set the repository variable `PLAY_APK_CERT_SHA256` to the one to ship.

The version code comes from the tag: `major * 10000 + minor * 100 + patch`. Tags must keep going
up.

## One-off setup

1. **The upload key.** Kept outside the repo; Play accepts only bundles signed with it. Losing it
   isn't fatal: Play can reset it.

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

3. **Play App Signing.** Play signs installs with its own key. This app's is Google-generated
   (SHA-256 `7D:AA:B4:C6:…:C0:57`, made 1 Dec 2026), and Play wouldn't let it be swapped for
   ours.
4. **The first release by hand.** Play's API can't make a new app's first release: upload the
   bundle from the first tag's run (the `release-<version>` artifact) in the Console, then put
   the "Signed, universal APK" from App bundle explorer on the GitHub Release.
5. **Service account.** In Users and permissions, give the account access to *this app* with
   "Release to production, exclude devices, and use Play App Signing". Access to other apps
   doesn't carry over. Then `gh secret set --env release PLAY_SERVICE_ACCOUNT_JSON < key.json` and
   delete the file.
6. **Play policy forms.** App content: privacy policy, data safety, target audience, content
   rating.
