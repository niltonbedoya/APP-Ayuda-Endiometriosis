# Google Play: Data safety form

Answers for Play Console, **App content → Data safety**. They come from the data inventory in the [light DPIA](../launch/dpia.md) and must stay true to it and to the public [privacy policy](https://marea.services-nba.com/legal/privacidad). The WEL-6 test scans every `.md` file in this folder. Form labels change from time to time, so check each one in the console before you submit.

## How the code decides the answers

- On Play, "collected" means the data is sent off the device. Data that stays on the phone is not declared: the history, the note, the cycle dates, the consent record and the reminder time.
- A request goes to our Cloudflare Worker and from there to the LLM provider. Both act for us as service providers, so they are not "sharing" under Play's definition.
  - Exception: on Gemini's free tier, Google may use prompts to improve its products. That is more than a service provider does. While the free tier is in use, declare Health info and Other user-generated content as **shared** as well, or move to a paid tier first (DPIA action A2).
- Nothing is stored on the edge, so the health data is **processed ephemerally**.
- Release builds talk only to `https://marea.services-nba.com`.

## Overview questions

| Question | Answer |
|----------|--------|
| Does your app collect or share any of the required user data types? | Yes |
| Is all of the user data collected by your app encrypted in transit? | Yes (HTTPS) |
| Do you provide a way for users to request that their data is deleted? | Yes: "Borrar todos mis datos" in the app erases everything on the device. The edge keeps no user data. There is no account, so there is no account deletion URL |
| Does your app let users create an account? | No |

## Data types

| Category → type | Collected | Shared | Ephemeral | Required or optional | Purposes |
|-----------------|-----------|--------|-----------|----------------------|----------|
| Health and fitness → Health info (discomfort, energy, bloating, flow level, cycle phase) | Yes | No (Yes while on Gemini's free tier) | Yes | Optional: only sent when the user asks for a menu or a movement plan | App functionality, Personalization |
| App activity → Other user-generated content (the dish message, and the active menu sent with it) | Yes | No (Yes while on Gemini's free tier) | Yes | Optional | App functionality |
| Device or other IDs (the random install id inside the install token) | Yes | No | No: the token is kept on the device for 30 days, and Cloudflare keeps rate-limit counters | Required for any request to the edge | Fraud prevention, security, and compliance |

Not collected, so leave them unchecked: Location, Personal info, Financial info, Messages, Photos and videos (the optional avatar photo is picked with the system photo picker, stays in app-private storage on the device and is never sent, so it is not collected), Audio, Files and docs, Calendar, Contacts, App interactions, Web browsing, App info and performance (no crash reporter, no analytics SDK).

## Points to confirm in the console

- **IP address.** Cloudflare sees it on every request, and the Worker uses it only as a 60-second rate-limit key. The app does not use it to estimate location, so Location is not declared. If Play's current help text says otherwise, follow it and declare approximate location for "Fraud prevention, security, and compliance".
- **Workers Logs.** They hold code-only events (request type, outcome, provider and model) and no user data, so they add no data type.
- **The provider switch.** Anthropic, OpenAI and OpenRouter can replace Gemini by config. Check the new provider's terms before switching, and update this form if they allow reuse of prompts.
- **Export.** "Exportar mis registros" shares a file only through the system share sheet, at the user's request. That is the user's action, so Play does not count it as collection.
