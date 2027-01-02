# From the drawings to the app

The app follows 36 drawings of 1920 × 1080 and a specification of the focus. The
tests of `:crackflix:ui` draw the same content at the same size: compare
`crackflix/ui/build/screenshots/NN-*.png` with drawing NN. This list says where the
app differs, and why. Numbers in brackets are drawings.

## Everywhere

- Values the server does not know are left out. Nothing is invented to fill a place:
  no "98 % match" [04, 25], no TMDB score on titles of the library [17, 18].
- One element has focus. Where a drawing shows two (play button and settings row in
  21), only the one that takes the keys looks focused.
- The focused button is solid white or has a white ring. The drawings do not show most
  buttons with focus.
- Positions such as "4 / 5950" count the focused title, not the visible or loaded ones
  [24, 31].
- LEFT at the start of a row, grid or list moves to the side menu. UP and DOWN
  wrap around and open the highlighted page. RIGHT or SELECT enters the page.
  Switching profiles still takes a deliberate press on SELECT.
- Leaving the player restores focus on the page, including the last selection
  in Continue Watching when it is still there.
- Escape works like BACK. Backspace does too when no editor handles it.
- A press towards a title of a grid that is still loading waits for it: focus moves there once
  it has loaded, unless another press comes first. The specification leaves focus where it is.
- A long press on a title of the library opens a menu: favourite, watched, open page. This
  is an addition.
- Texts are English only. The original client's own pages keep their translations.

## Intro

The drawings do not have one.

- It plays whenever the app is opened after it was closed, and the app loads behind it. An app
  that was still open behind the home screen of the television has none.
- It plays once more before a movie or an episode that somebody starts from its beginning, in
  place of the loading screen. A title that goes on where it stopped has none, and neither have
  the next episode, trailers, live TV, music and photos.
- Nothing of the title is seen or heard before the intro is over, and its position stays as it
  was for somebody who leaves until then.
- Select and the keys for playing and skipping end it at once. BACK leaves as usual: the app
  while it opens, the player before a title. The volume can be changed, other keys do nothing.
  The page gets the remote once it can be seen, so a double press on Select opens nothing there.
- The start screen or the loading screen follows if the app or the title needs longer.
- The screen is black for a moment before a title, which hides that many televisions go black
  when they change their refresh rate.
- An intro that cannot play is left out.

## Sign-in [01, 02]

- The line below the logo is written like in a terminal, not in small capitals. It types itself when the page
  opens, and the cursor behind it blinks. The last word of the line is the name.
- The page behind the QR code can get the number with its address. The QR code is left out while there is no number to
  put in it.
- In the light theme the QR code is dark on light, with darker corner marks.
- The profile page shows the number only. Profiles come from this TV; nobody else can
  sign in with a press.
- One person signs in at a time. A profile that is picked while a code is being approved
  waits, and opens only if the other sign-in fails.
- A saved server that does not answer, but is found at another address, is listed a second
  time with that address.
- A password can be entered only if the server has no Quick Connect.

## Home and lists [03, 05–16]

- "My media" is always the last row, whatever the order chosen in the original client.
- Filters apply at once; there is no Apply button.
- The A–Z index appears for lists of 40 titles or more that are sorted by name.
- "Posters per row" is left out on pages without posters.
- Favourite episodes are sorted by release date [15].
- Movies and TV Shows cover all libraries of that kind.
- The original client's "Random" button for a library is left out. The drawings have no
  place for it.

## Search [04, 25]

- The voice button says SPEAK or LISTENING. One press starts it, so HOLD would be wrong.
- BACK returns from results to the keyboard, then leaves the keyboard without
  clearing the search. Backspace removes the character before the cursor and
  Delete removes the character after it.
- A search counts as recent once a result was opened.
- "+" adds a title to the favourites.
- Results on the Seerr page start 34 px lower and its keys are 5 px lower in height: in the
  drawing the heading runs into the tabs and the last row of keys leaves the safe area.

## Titles and people [17–20]

- Episodes run from the first to the last, so the next one follows to the right. The
  drawing runs backwards [18].
- SELECT on an episode plays it, a long press opens its page. Nothing on the screen says so.
- The page of a person says "titles" instead of a role on each card, because the library
  knows the role only per title.
- The name of the library has no "4K" after it.
- Deleted scenes and other extras of a movie or series have a row of their own, "Extras",
  between the cast and similar titles. The drawings do not have it.
- The original client's rows for chapters and upcoming episodes are left out. Chapters are in
  the settings of the player, dated episodes in the calendar.
- "Discover · From TMDB" and "Request more seasons" appear only for a profile that is
  connected to Seerr. Discover is the last row, below similar titles [17].

## Player [21, 22]

- A fourth button opens the settings. The drawing shows the panel but no way to it.
- There is no picture preview without the server's trickplay images, and no pictures of
  chapters.
- Subtitle and audio delay are not offered: the original player cannot do it.
- The next episode is offered when the credits begin or a few seconds before the end. It
  never cuts off the credits by itself.
- Panels are a little more opaque than drawn, because there is no blur behind them.
- The time at which a movie ends, which the original player showed, is left out: the drawing
  has only the clock and the time that is left.
- The list of subtitles to download stays open after a choice, because adding them takes a
  while and can fail.
- "Original" returns to the limit that applied before a lower one was chosen in the player,
  because the limit is the same setting for everything that plays.
- Live TV keeps the original controls.

## Screensaver

The drawings do not have one. It is the original client's, with two changes:

- The logo of the title, or its name if it has none, bounces off the edges of the screen and the
  clock. The logo of the next title goes on from there. Empty space around a logo does not count.
- The clock is the one of the other pages, with the day and the date, always in the dark look.

What is playing, and the logo of the app in the first seconds, stay where they were.

## Seerr [23–31]

- Pages that explain why requests are not possible, and the ones that connect a profile, are
  additions in the style of the drawings.
- "Request as" shows the account and cannot be changed: requests always belong to the profile
  that is signed in [27].
- "Notify me" is left out. Seerr has no such function for an app [27].
- The status on the poster is the real one. The drawing says "not in library" while the
  download is running [28].
- The questions whether to request a title or to connect a profile start on the answer most
  people want, so they ignore Select for the first half second. Otherwise a double press on
  the page before would answer them unread [26, 27, 29, 30].
- After a request focus starts on the button with its status, which opens the details. The
  drawing has it on "Trailer" [28].
- A title that is not there yet has no labels for picture and sound, because nobody knows them
  before the file exists [28].
- The quality profile and the folder are shown only when Seerr names them, which it does for
  accounts that may choose [26, 28, 29].
- A season of which some episodes are missing says "Partly available". Seerr does not say how
  many [30].
- "2 of 3 selected" counts the seasons that can be selected [30].
- 4K is not offered. Server, quality and folder appear only for accounts that may choose
  them.
- Seerr's lists do not tell declined requests apart. They show as "not in library" until the
  title is opened.
- The strip above the posters has no picture and sound formats and does not say how many people
  asked for a title. Seerr does not report that for titles it does not have [23, 24].
- Sorting by score, title or date leaves out titles with very few votes, which would otherwise
  come first. The line at the bottom says so.
- The filters of "My requests" look through the requests in the app, because Seerr has no filter
  for declined ones.
- "My requests" brings itself up to date once a minute while something is on its way and the
  page is on the screen. A card opens its own request, also when there is a newer one for the
  same title.
- The path above a person is "Discover / People" and not the way one came [31].

## Calendar [32, 33]

- Sonarr and Radarr are not connected. The calendar shows the premiere dates of the library
  and the open requests of the profile. The colours stand for series and movies.
- Without a release tonight, the place of the large banner shows the focused title.
- Days that are over cannot be focused in the week. In the month they can.
- A movie shows its length in the week and nothing in the month. The drawings name the kind of
  release (digital, Blu-ray, 4K), which neither source knows.
- "Available" and "Missing" are two more states: the library has the title, or its date is over
  and the file is not there. Whether future and missing episodes are listed at all depends on the
  settings of the Jellyfin server.
- "Requested" is another one: the date is over, but nothing is late. Nobody has approved the
  request yet, or the date is that of a movie, which is known for its first release only and
  most often means cinemas.
- The status says when the page was updated. There is nothing to synchronise with [32, 33].
- The air time of a series is the one from its metadata, which names no time zone.

## Settings [34–36]

- Appearance belongs to the profile on this television and applies to the Crackflix pages only.
  The original client's own pages keep its theme and watched indicators, under "More settings".
  All other values are the original client's settings and are shared with its pages.
- "Hardware decoding", "Prefer direct play" and "Connection timeout" do not exist there. Their
  places have software decoding, the H.264 and HEVC levels, and direct play of live TV [35].
- The size of posters has five steps instead of eight [34].
- "Reset app data" uses Android's own function, which also closes the app.
- Requests and Server show the server name, address, software version when
  available and response time. The profile connection controls follow those details.
- Updates & About puts the update card first, above the app details and licences.
  Builds with an update address announce a new version while browsing. "Later"
  and BACK dismiss the reminder for six hours. Installation always needs a press.
  Builds without an update address show manual installation instructions [36].
- "More settings" opens the original settings for everything the drawings leave out.

## On a television

The app has run on one television so far, an NVIDIA Shield TV Pro with Android 11: signing in,
browsing, playing, pausing and seeking, and the intro. The first film froze the app, because the page
that was fading out and the player took focus from each other; a page now leaves focus to whatever
follows it.

When its memory is nearly full, that Shield can stand still for one to three seconds while a video
starts. So the intro starts unseen and without sound, and begins again if the television was not ready
in time. A title waits behind it in the same way. The first start after an installation can stand still
for more than five seconds, and the intro has to play after that too.

The keyboard on the screen, voice search, scanning the QR code with a phone, decoders of other
devices, the speed of a held key and TalkBack still need a look on a real device. The fixes that
the specification leaves open for the area outside the safe box (its section 10.2) were not made,
except on the Seerr search page.
