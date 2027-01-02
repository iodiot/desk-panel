# Desk Panel

Turns a spare Android phone into a desk display: clock, weather, what to wear, and cards with what matters today, one at a time.

![A message with a picture; on the left the clock, the weather and what to wear](docs/panel.jpg)

![Rain: an umbrella, drops on the line, sessions waiting for an answer](docs/rain.jpg)

![From 20:00 the left side is about tomorrow](docs/evening.jpg)

![A new message fills the screen](docs/alert.jpg)

| What to watch | YouTube | Instagram |
| --- | --- | --- |
| ![A film over its poster](docs/film.jpg) | ![Views of a channel](docs/youtube.jpg) | ![Followers of a profile](docs/instagram.jpg) |

People, films and channels in the pictures are invented.

- **Left:** clock, current sky, temperature, a figure dressed for the weather, and a line for the next hours that says what changes and when. From 20:00 it is about tomorrow. A rain radar joins in when there is rain nearby.
- **Right:** unread Telegram chats, public holidays, calendar, open Claude Code sessions, battery levels of the Mac and its headphones, unread mail, a Spanish word of the day, posts of public Telegram channels, and App Store status. One card at a time, 10 to 18 seconds each, each turning into the next. Swipe to go on or back.
- **Order:** answers from people and the newest letter about safety stand near the top; advertising is left out. Today's and tomorrow's events have their own cards, the rest of the week shares one.
- **Spotify**, if it is on the phone: a card with what is playing; a touch starts or pauses it.
- **Cards that come and go:** the best two dry hours for padel outdoors, reviews and ratings of the apps, tickets and orders found in the mail, a reminder to stretch after two hours at the Mac without a break, and every other day something from this day in the past instead of a Spanish word.
- **What to watch:** each day a series from Netflix, one from Apple TV and a film from either, all recent and well rated, with the poster and a line about the story. Nothing comes twice while there is something new.
- **Sunday, 21:20:** one sentence that holds the week against the one before.
- **Pictures in messages:** an upright picture takes the sides in its own colours and moves slowly closer, from top to bottom and back.
- **Night:** from 22:00 to 6:00 only a dim clock. A touch lights the whole panel for ten minutes, and after 4:00 until the day begins.
- **YouTube:** put a channel's ID (UC…) into `files/youtube.txt` on the phone, and a card shows its views of the last 24 hours and in all, films and Shorts together. No key: the panel counts the public pages once an hour and remembers.
- **Instagram:** a profile's name in `files/instagram.txt`, and a card shows its followers and how many came in the last 24 hours. Instagram tells views only to the owner.
- **Links in messages:** never an address, but what it leads to: the picture and the title its page offers for previews, asked without cookies or an account. Links that confirm, sign in or unsubscribe, and addresses in the home network, are not opened.
- **Alerts:** a private message, an App Store decision, a finished session or an event in 15 minutes fills the screen with a soft thump: a session for 10 seconds, the rest for half a minute.
- **Every hour**, from 7:00 to 21:00: a minute with a quote, a formula or a piece of code. Over a thousand are built in (`assets/stock.js`), enough for ten weeks without a repeat.
- **Night:** the screen sleeps from 22:00 to 06:00 while the phone is charging. While the Mac is in use, and for an hour after, it shows only the time, in the faintest light.

Plain Java and one HTML page, no libraries. Android 11 or later.

## Build

Needs the Android SDK (platform 36, build-tools 36.0.0) and JDK 21 on a Mac.

```bash
./build.sh install
```

The first build makes its own signing key, `panel.keystore`. Keep it: updates must be signed with the same one.

On the phone, allow Desk Panel: calendar, notifications, notification access (Gmail and Telegram), photos and videos, and "Appear on top" (to open after a restart).

Telegram often notifies before it has downloaded a picture. To see those too, and videos, turn on Save to Gallery for private chats in Telegram (Settings, Data and Storage); the panel then takes them from the gallery. Videos play without sound: a short one repeats for half a minute, a long one stops after a minute.

## Optional

- **Another app over the panel:** when the phone falls asleep in it, the panel comes back within a minute or so. A screen switched off with the panel in front stays off.
- **Screen off when nobody is home:** put the name or address of your phone on the Wi-Fi and a number of minutes into the app's `files/home.txt`, for example `iPhone.local 5`. A name is better: the router may give the phone another address. Using the Mac or moving in front of the panel counts as being home too.
- **Telegram channels:** names of public channels, one a line, in the app's `files/channels.txt`. The two newest posts of each are shown; `name:4` shows four.
- **An empty room:** if the camera is allowed, the panel goes black after ten minutes without movement in front of it, a touch, or work on the Mac, and lights up when somebody comes in. Frames are compared in memory as 32 x 24 grey cells and never stored or sent.
- **Diary:** the same signs, minute by minute, make a card with the hours spent at the desk today; a touch on it or anywhere on the left side opens three pages: today and the six days before, a heat map of the room, and movement by half-hours. At 21:30 they come up by themselves. The heat map is made of counts per cell, never of pictures. It is kept on the phone, a small file a day, and copied to the Mac every hour if the helper is installed; `mac/restore.sh` brings the copies back.
- **Touch sounds:** `mac/sounds.py load folder` puts your own short sounds on the phone; a touch plays a random one, at most once in thirty seconds. `mac/sounds.py cut recording.m4a folder` cuts a recording into phrases.
- **App Store Connect:** `./load-key.sh AuthKey_XXXX.p8 ISSUER_ID` puts an API key (Customer Support role) into the app's private storage.
- **Claude Code sessions and battery levels:** `mac/install.sh` starts a small helper on the Mac at login. `mac/pauses.py add pack.json` adds new items for the hourly minute, `stock` instead of `add` builds them into the app. The helper needs a secret in `mac/token`, and the phone needs `files/mac.json` with `url` and `token`.

## Make it yours

City, coordinates, time zone and apps are at the top of `Store.java`; night hours are in `Morning.java`; clothing rules and words are in `assets/index.html`.

## Data

Weather by [Open-Meteo](https://open-meteo.com), radar by [RainViewer](https://www.rainviewer.com), map © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, holidays by [Nager.Date](https://date.nager.at), and this day in the past from [Wikipedia](https://en.wikipedia.org) (CC BY-SA). Series from [TVmaze](https://www.tvmaze.com) (CC BY-SA), films from Wikipedia and [Wikidata](https://www.wikidata.org). Ratings: information courtesy of [IMDb](https://www.imdb.com), used with permission, for personal and non-commercial use only. Mail, messages and calendar stay on the phone.

## License

[MIT](LICENSE)
