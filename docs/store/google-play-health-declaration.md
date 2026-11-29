# Google Play: Health apps declaration

Answers for Play Console, **App content → Health apps**. They follow the intended purpose in [`mdr-positioning.md`](../launch/mdr-positioning.md): a wellness and habits app, not a medical device. The WEL-6 test scans every `.md` file in this folder. Check the exact category labels in the console before you submit, because Play renames them from time to time.

## Categories to select

Only wellness categories:

| Category | Why |
|----------|-----|
| Activity and fitness | Gentle movement sessions adapted to the day |
| Nutrition and weight management | Weekly real-food menus and a grocery list. Marea does not track weight or calories |
| Period tracking | The cycle profile, the flow level and the cycle calendar |

## Categories not to select

Do not select any medical category: medical reference and education, condition management, clinical decision support, medical device features, medication or treatment management, physical therapy and rehabilitation, or anything about care providers. Marea does none of these:

- it does not evaluate what the user logs;
- it does not suggest care, products or medication;
- it does not read medical documents;
- "Cuándo consultar" is a static page of general guidance that never reads the user's records;
- "Recordatorios" are generic, user-named alarms with a local log of what the user marked done. The app never names, suggests or schedules a product, a drug or a dose, and never evaluates the log.

Selecting a medical category would ask for regulatory proof that Marea does not have, because it does not need it.

## Related forms

- **Health Connect:** not used. Marea neither reads nor writes Health Connect data, so there is no Health Connect permission declaration.
- **Data safety:** see [`google-play-data-safety.md`](google-play-data-safety.md).
- **Privacy policy URL:** `https://marea.services-nba.com/legal/privacidad`. It must answer 200 before you submit: set `LEGAL_CONTROLLER_NAME` and `LEGAL_CONTACT_EMAIL` on the Worker (DPIA action A4).
- **Store listing:** the description must match this declaration. See [`listing-es.md`](listing-es.md).
