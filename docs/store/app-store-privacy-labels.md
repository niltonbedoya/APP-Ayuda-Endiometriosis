# App Store: App privacy labels

Answers for App Store Connect, **App Privacy**. They come from the data inventory in the [light DPIA](../launch/dpia.md) and must stay true to the public [privacy policy](https://marea.services-nba.com/legal/privacidad). The WEL-6 test scans every `.md` file in this folder. Check the current wording in App Store Connect before you submit.

## How Apple's definitions apply

- Apple counts data as "collected" when it leaves the device in a way that lets the developer or a partner access it for longer than needed to answer the request in real time.
  - Our edge answers in real time and stores nothing.
  - The LLM provider may keep prompts under its own terms. On Gemini's free tier, Google may use them to improve its products.
  - So the labels below declare the data sent in a request as collected. That is the conservative reading, and it stays true when the provider changes.
- Data that never leaves the phone is not declared: the history, the note, the cycle dates, the consent record and the reminder time.
- No data is used for tracking. There is no advertising, no data broker and no third-party SDK apart from SQLCipher.

## Answers

| Question | Answer |
|----------|--------|
| Do you or your third-party partners collect data from this app? | Yes |
| Tracking | No data is used to track you |

| Data type | Linked to the user? | Used for tracking? | Purposes |
|-----------|---------------------|--------------------|----------|
| Health & Fitness → Health (discomfort, energy, bloating, flow level, cycle phase) | No | No | App Functionality |
| User Content → Other User Content (the dish message, and the active menu sent with it) | No | No | App Functionality |
| Identifiers → Device ID (the random install id inside the install token) | No: it is random, not tied to an account or a person, and used only for rate limits | No | App Functionality (abuse protection) |

Not collected: Contact Info, Financial Info, Location, Sensitive Info, Contacts, Browsing History, Search History, Purchases, Usage Data, Diagnostics, Other Data.

Fitness is not declared. Movement sessions are suggestions; Marea does not record workouts or activity.

## App Review and guideline 5.1.3

- HealthKit is not used, so there is no HealthKit entitlement.
- The health data is never used for advertising, marketing or data mining, and is never sold.
- Health data is not stored in iCloud: the database is excluded from backups.
- The privacy policy URL in App Store Connect is `https://marea.services-nba.com/legal/privacidad`. It must answer 200 first (DPIA action A4).

## Privacy manifest

`ios/AyudaEndo/Resources/PrivacyInfo.xcprivacy` (M7) declares the same answers: `NSPrivacyTracking` false, no tracking domains, the three collected data types above (not linked, not used for tracking, app functionality only), and the `UserDefaults` required-reason API with reason `CA92.1` (the reminder time, read and written only by the app). `PrivacyManifestTests` checks that it ships in the bundle with these values. Keep it in step with this page.
