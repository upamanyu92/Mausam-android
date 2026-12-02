# Privacy policy and website

Play requires a privacy policy at a public URL, and its Data safety form must agree with it. GitHub Pages serves both from the repository for free. This is not legal advice. Tell the owner to read the policy before publishing.

## Write the policy from the code

1. Run `scripts/privacy-facts.sh <project>`. It lists permissions, application flags (`allowBackup`, `usesCleartextTraffic`), exported components, **every host named in the code**, libraries, local storage, sensitive APIs (location, WebView, text-to-speech, camera, ads, analytics) and background work.
2. For each host, open the code that calls it and find out **what is sent** (coordinates? a city name? an ID? a key?), **when**, and **why**. Put that in the table. Do not guess.
3. Read the sensitive-API lines. Each one needs a sentence. A WebView that loads third-party sites means those sites see the user's IP and may set cookies. Text-to-speech may involve the device's speech provider. Location precision, foreground or background, and whether it is stored all need stating precisely.
4. Read the code for anything the policy would otherwise overstate. Examples that mattered: keys entered by the user are kept in private storage but **not encrypted**, so say that; background checks use saved cities only, never the current location; a hosted gateway you run is **your** server, so the policy must say what it logs; cloud backup was switched off.
5. Write it, then have the owner check the claims they alone can know (who runs which server, what the contact is).

### Outline that worked

1. **In short**: five bullets a person can read in ten seconds.
2. **Who we are**, with the package name and a link to the public source.
3. **What is stored on the phone** (cities, settings, cache, alerts, keys), and that backup is off.
4. **Permissions and why**, each with the exact behaviour (foreground only, rounded, not saved).
5. **What is sent to other services**: a table with *service, what it receives, why, when*, plus optional services the user connects, web pages shown inside the app, text-to-speech, and sharing.
6. **Any optional feature that sends data**, in its own section, including what is *not* in the request and what the server does and does not keep.
7. **What we do not do**: no ads, analytics, tracking, accounts, background location, selling.
8. **Choices and deleting data**: how to revoke each permission, switch features off and clear local data. If the developer holds no data, say there is nothing to delete on their side.
9. **Security**: HTTPS only, private storage, backup off, and the honest limits.
10. **Children**, **your rights**, **changes** (date at the top, history public in the repo), **contact**.

Rules for the contact: use a channel the owner has chosen to make public (for example GitHub Issues). **Do not put a personal email address, real name or signing-certificate details in a public page unless the owner asked for it.** Say at the end of the task that Play's listing needs a contact email and the owner may want it on the policy too.

### Keeping it true

The policy is a promise about the code. Whenever the app starts contacting a new host, requests a permission, stores something new or adds a library, update `docs/privacy.html`, its date, and the Data safety answers in the same change. Consider re-running `privacy-facts.sh` before each release and reading the diff of its output.

## Data and licence traps

Check each source's terms before shipping, and say so to the owner:
- **Attribution licences** (CC BY 4.0 for several open weather and place datasets) need a visible credit with a link. Put them on the site and in the app.
- **Identification.** Some public APIs require a descriptive `User-Agent` with a contact (MET Norway does). Use one constant for every request so it cannot drift.
- **Non-commercial free tiers.** A free API plan that forbids commercial use may not cover an app published on a store. Flag it to the owner and name the paid option or the removal.
- **Rate limits.** Shared CI and sandbox addresses hit 429 and 503 on free services. Cache, back off, and degrade gracefully to "source unavailable".
- **Scraped or unofficial endpoints** can change or vanish. Parse defensively and keep the feature working without them.
- **Third-party content in screenshots** (news headlines, logos) is not yours to publish. Choose screenshots without it.

## The website in `docs/`

Files: `index.html`, `privacy.html`, `assets/style.css`, `assets/icon-*.png`, `assets/shots/*.jpg`, and an empty `.nojekyll`.

- Enable Pages: repository Settings, Pages, deploy from the `main` branch, `/docs` folder. The URL is `https://<owner>.github.io/<repo>/`. The first deploy takes about a minute and answers 404 until then.
- Use **relative links** (`privacy.html`, `assets/...`) so the site works under the `/<repo>/` path.
- Landing page: what it does in one sentence, a phone screenshot, features, more screenshots, install steps, a privacy summary linking to the policy, data credits, a footer with the policy and contact links. Say "Google Play listing coming soon" until it exists, and avoid using Google's badge before the app is published.
- Screenshots: crop the system gesture bar, scale to about 540 px wide, save as JPEG around 70 KB. Write real `alt` text. Give images `width` and `height` to avoid layout jumps, and `loading="lazy"` below the fold.
- Policy page: long text reads best on a light page with dark text. Make wide tables stack into cards on phones (`display:block` rows with `td::before{content:attr(data-label)}`) instead of scrolling sideways, because people miss content that scrolls off to the side.
- Accessibility: one `<h1>`, a skip link, visible focus, `lang`, a viewport meta tag, `prefers-reduced-motion`, text contrast at least 4.5:1.
- Do not run the app build for site edits: `paths-ignore: ['docs/**']`.

### Check it

```bash
NODE_PATH=$(npm root -g) node scripts/site-check.js out/ docs/index.html docs/privacy.html   # overflow, broken images, alt, console errors
python3 scripts/contrast.py '#f0f5fd:#2d5a98+#ffffff@0.08' '#1d2b44:#ffffff'                # your real colour pairs
```
Then open the screenshots in `out/` and read them at both widths, because a script cannot tell you that a table is unreadable on a phone. After pushing, fetch the live files and check the status and `content-type`:

```bash
B=https://OWNER.github.io/REPO; for p in "" privacy.html assets/style.css assets/shots/clear-day.jpg; do curl -s -o /dev/null -w "%{http_code} %{content_type}  /$p\n" "$B/$p"; done
```
Give the owner the two URLs, and tell them which one goes in the Play Console.
