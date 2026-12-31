# Changelog

## Unreleased

### Added

- **At a Glance: 13 designed cards** (all off until you switch them on), each with its own moving picture:
  **Smart home** (your Home Assistant), **Steps** (Health Connect), **Trips** and **Deliveries** (from the
  notifications of apps you choose), **To-do**, **Devices** (batteries), **Rates** (currencies and coins),
  **Automation**, **Focus timer**, **Water**, **Air quality**, **Moon** and **Time left**. On To-do, Focus
  timer and Water a tap on the picture ticks off, starts or adds one. They move for about two seconds as they
  arrive or change, then rest.
- **At a Glance: every card has the new design.** Clock, date, greeting, calendar, torch, notifications,
  screen time, charging, temperature, no internet, countdown, note, directions, new app, app time, weather,
  birthdays, Now Playing and live updates now have a moving picture of their own beside their text, some with a
  strip under it: rain through the day, the week, the charging readings.
- **At a Glance: options for every card and extra.** Switch single readings on and off (charging power, peak,
  charger, current, temperature), choose how times and dates are written or type your own format, and more:
  a daily limit for screen time, your own greetings, words that hide a calendar event, a break after the focus
  timer, litres instead of glasses, a train or a van for the trip. They are on each card's page.
- **At a Glance: a new page for every card and extra.** The card itself stays at the top over your wallpaper and
  plays each change as you make it; a card with nothing to show right now, or switched off, plays an example.
  Under it are pictures of the styles to pick from, tiles for what it shows, sliders with their usual stops (tap
  the number to type one), text written in place and a calendar leaf that flips to your date. **Reset this card**
  can be undone. The page opens as every other settings page does.
- **At a Glance plugins**: Tasker, MacroDroid, Home Assistant or any app that can send an intent can fill the
  first eight of those cards. Only those with your key, or that you allow, are shown; the steps are in
  At a Glance > Plugins and `docs/GLANCE_PLUGINS.md`.
- **At a Glance: a new Demo.** Drag the sun over the day to try a time, or tap the time to set it, and turn the
  phone's states on as shapes. The chips are gone here too.
- The module app can now ask for steps, distance and exercise (Health Connect) and for the local network,
  only when a card that needs them is on. The Home Assistant token and the plugin key are in no backup or preset.
- **At a Glance: When to show takes any number of conditions**, and says whether **any** or **all** of
  them have to hold. With all, one of the chosen times is enough. The chips are gone: a new picker
  draws the day as a hill whose hours fill as you pick them, with the sun standing at now and a custom
  time along the ridge, and the phone's states as circles that turn into their own shapes. What you chose is
  written out in words. Choices made before keep working.
- **At a Glance: many more conditions for When to show**, in titled groups: unplugged, fully charged,
  wireless charging, below 50%, phone hot, Bluetooth audio, on a call, silent, vibrate, torch on, dark
  theme, low storage, sign-in needed, roaming, an alarm within 12 hours, an event now or within an hour,
  directions, a timer, a download, a notification waiting, weekdays, weekends, your saved places, and your
  Modes, each with its own icon (with **Use Mode-specific home screens** on). The last four of the **Activity** group need
  notification dots, and events need calendar access; the picker offers to turn on whichever is missing. A shared preset leaves out Modes and places.
- **Widget stacks: Smart rotate follows what is happening.** Besides the part of the day, a widget can
  now come forward for a time you set, music, headphones, charging, low battery and the other phone
  states, a Mode, or a place. Its new page shows each stack as a deck of cards; tap what is
  happening and the deck shows which widget would come forward, and why. When the reason ends, the
  widget it replaced comes back. After you choose a widget yourself, a condition already holding waits
  two hours, and one that starts later may rotate at once. Stacks set up before keep their times.
- **Widget stacks: Bring forward new content** (off by default). A waiting widget comes forward for up
  to half an hour when its text changes. Any widget can be left out.
- **Places** need the module app's Location permission, all the time, asked for only when you add a
  place. Places stay on the phone and are in no backup or preset.
- **A wallpaper per home screen or Mode** (off by default). Pick a picture for any home screen or Mode,
  move, zoom and dim it, or use it everywhere. The launcher draws it behind your icons, so the lock
  screen, the system wallpaper and the system's colours stay as they are. Pictures are not in backups.
- **Presets**: save some of your settings under a name, apply them later, and share them as a file or a
  code. A preset leaves out per-Mode settings and your own At a Glance details; parts that name your
  apps are left out unless you choose them.
- **Restore only what you want**: opening a backup or preset shows what each part would change and
  lets you pick. **Undo last change** puts the settings back as they were. The launcher restarts
  only when the layout mode changes.
- **Drag selected apps to the Home screen**, and selection mode now moves: the bar springs in, rings
  spread from the first pick, the picked icons pile up in the bar and the count rolls. Long-press a
  picked app (or the pile) and drag: the one under your finger lands where you drop it, the others
  take the free spaces after it, or join the same folder. Cancel or drop on Remove and nothing is
  added. Animations are skipped when animations are off.
- **At a Glance: phone sources** (all off until you switch them on). **Charging** shows while
  plugged in: Charging, Charging wirelessly, Extreme charging (Pixel 11 Pro), Not charging or Charged with the
  percent; with Pixel's battery protection, Charged to limit, Adaptive Charging, On hold to protect battery,
  or why it goes past 80%, and the estimate says when the limit is reached. It has a second
  line you choose: power into the battery and Android's full-by estimate, that power alone, its peak
  since plugging in, the most the charger can supply, those three together, current and voltage,
  battery temperature, or what this plug-in added. **Charging speed** puts the power now, its peak,
  the charger's, milliamps or the full-by time beside the date. **Phone temperature** says the phone is warm or hot (Android's
  thermal status, or the battery at 40, 43, 45 °C or a number you type). **Free storage** shows
  when free space is at or below 10, 5 or 20% (or always). **Connection problems** shows "No internet"
  or "Sign in to network" when the connected network has no working internet.
  Watts, milliamps, volts and °C are the battery's own readings, and the peak counts only while the
  screen is on. The charger's number is its limit, not what flows, and "Not charging" while plugged in does not say why, because Android does not.
- **At a Glance: music, day and life sources** (all off until you switch them on).
  **Now playing** (cover, app, song and artist; tap opens the player) with a **visualizer** of the
  sound itself: bars, mirrored bars, wave, dots, circle wave, or Pixel Lockscreen Evolved's bloom
  (soft shapes that swell and turn), spectrum (stacked segments under peaks that hold and fall) and
  circular bars, in your Material You colours, or off; long song titles scroll once when the card shows and when you return home. Wave draws
  the spectrum as a frequency response from 20 Hz to 8 kHz, circle wave the same spectrum round a
  ring, and both rest still in silence. The **Add** sheet is a bottom sheet with search, filter chips and the sources
  grouped (Music, Time & date, Plans & people, Weather & travel, Your phone, Apps & notifications)
  and sorted by name; add several in one go. At a Glance animates its changes with Material
  3 Expressive springs: cards spring in, changed pages fade through, and a new song's cover, title,
  artist and play button move in one after another. The
  visualizer hears what the phone plays itself and never uses the microphone, so it asks for no
  permission and also moves with Microphone access turned off; it runs only while the card is on
  screen. After updating, restart the phone once for it to work. A **Music**
  extra, from the phone's media sessions through Pixel Launcher's own notification access.
  **Resume music** ("Continue listening") for a while after music stops, with a play button. Both
  cards size their cover and text to fill the space At a Glance gives them. **Pixel's Now Playing** shows
  the song it heard, with Now Playing's own icon, and
  **Live activity** shows directions, a call, a stopwatch or a download in progress (both need
  notification dots on). **Weather** (high and low, or when rain is likely) and **Sunrise and
  sunset** for a place you name, from Open-Meteo through this module's app, which sends only the
  place name and its coordinates; the sun's times are worked out on the phone. **Birthdays** from
  your contacts and **Headphone battery** read through this module's app, which asks for Contacts or
  Nearby devices when you switch them on. **Countdown** to a date, **Directions** to a place in your
  maps app, **World clock**, **New app** (tap to open it), **App time** (when an app passes the
  time you set today) and **Note**.
- **Pixel's At a Glance as a card you can move.** Cards now include a tile for the launcher's own
  pages (date, weather and Pixel's cards); drag your cards before or after it. Until it is moved,
  cards stay where they were: after Pixel's first page. Tap the tile to hide Pixel's pages while one
  of your cards shows; your extras then sit beside your first card's text.
- **When to show** can now also follow low battery, Battery Saver, no internet, VPN, airplane mode
  and Do Not Disturb, and Demo offers the same choices.

Left out of At a Glance on purpose: the active Mode's name (needs root inside Modes), the mobile network type
(needs `READ_PHONE_STATE`), Wi-Fi details (need location), uptime and memory, fast/slow charging
labels and the reason adaptive charging holds. Screen time already has its card and extra.

- **Select several apps** in the app drawer: **Select** in an app's long-press menu, then tap more.
  A bar at the bottom shows the count and offers Add to home, Uninstall (the system asks for each
  app; system apps are skipped), Hide apps, Add to folder or tab (when the drawer has any), and Close.
  Back or leaving the drawer ends it. Private space apps cannot be selected.
- **Organize apps** (App drawer → Organize apps). The personal All apps list can be sorted A to Z
  (as before), by install date, by recent use (14 days; A to Z where the launcher may not read use)
  or by hand. **Folders** take their apps' places as one entry with a 2x2 preview on the folder's
  colour or a backdrop from the wallpaper's palette; a tap opens a panel whose apps start exactly as
  from the drawer. **Tabs** and **smart categories** show as chips under the drawer's header and
  filter the list, sliding over toward the chip picked and starting from the top; a long-press opens
  a menu that grows out of the chip over a blurred drawer: the sort for All, a new tab, renaming,
  choosing apps for, moving and deleting a tab, changing an app's category or turning smart
  categories off, and Organize apps; leaving the drawer goes back to All. Typing a folder's or tab's name in search
  puts its apps first. One organization everywhere, and one per Mode. Hidden apps stay hidden; while
  apps are picked for hiding the list is stock. Backups carry it (optional `drawerOrganization`
  key; a backup without it imports as before).

### Changed

- **At a Glance starts faster and draws less.** Only the cards you switched on are made when the launcher starts,
  and a card's picture stops drawing as soon as it has settled.
- The At a Glance page's access note now covers every source that reads through this module's app
  (calendar, contacts, Bluetooth) and asks only for what is missing.
- **The At a Glance page shows only what is on.** **Add** beside Cards and Extras (it replaces
  Reorder) lists the rest. Touch and hold a tile to drag it into place; a tap opens its sheet, and
  switching it off there takes it off the page.

### Fixed

- **At a Glance no longer flickers.** A card's picture and strip vanished for one frame each time any card
  updated (every few seconds while charging), their waves started over, and every page faded when one changed.
- **A card's page: the preview no longer flickers** when you change a setting. The change shows in place, in
  one frame; tap the preview to play the card's entrance.
- **At a Glance settings: Demo's controls no longer leave a large empty space.** They faded out where they stood
  when you scrolled; now they slide under the preview as every other row does. Switching between Live and Demo,
  and turning cards on or off there, closes the gap while the rows fade instead of afterwards.
- **At a Glance: Devices follows this phone's battery as it changes**; it could be five minutes behind.
- **Free storage's options no longer close Settings.** Opening them crashed on a text with a percent sign.
- **Widget stacks: a swiped stack could snap back to the widget it had.** After the home screen was
  built again (dark mode turning on or off, for one), a widget not yet shown could not be placed on the page.
- **Switching drawer categories dropped frames** when apps are renamed. The new names are now sorted
  in once per list, and building the list and laying it out no longer share a frame.
- **App drawer chips glitched with search.** The chip row added its height to the drawer even while
  searching, so results moved down and jumped back to the top, the header came back over them, and
  without a work profile the chips stayed fully visible over the results. The row now takes no room
  in search and fades and slides with the launcher's own search transition.
- **Widget stacks: a stack could vanish after a swipe.** A widget the stack had hidden was left
  transparent, and the launcher can hand that same view to the next home screen bind (a Mode switch),
  where it stayed invisible. Every hidden widget is now put back as the launcher left it before a bind
  and whenever it leaves the stack's keeping, a stack's widget on show is never left transparent, and
  a swipe writes nothing unless the incoming widget is really on the page (the leaving one goes back).
- **Widget stacks: the dots could show before the widget** after a Mode switch. They now wait for the
  widget's content and fade with it.
- **Smart rotate widgets did nothing on a stack with no times set** (Edit stack → a widget → Show at).
  With no time set anywhere in a stack, its widgets now take turns through the day in order (two
  widgets: the first from 5:00 to 16:59, the second from 17:00 to 4:59). A time you set still wins.
- **A widget dragged from the widget picker could not be dropped on a widget to stack it.** It is now
  added as the picker's own Add would (bound and set up by its app) and joins the stack at its size.
- **Pixel Launcher restarted when a widget added to a stack had a setup screen** (an account pick,
  as Google Tasks asks). The widget now joins its stack after the setup screen closes, not before.
  The Home screen then stays on the stack's page.
- **Reordering in Edit stack redrew the whole dialog.** Only the two rows now trade places.

## 0.1.9

### Fixed

- **Hide Play Store results left the Play Store heading behind** on Pixel 11 Pro
  (`CP4A.261205.008.B2`), where the search service sends that heading as an application-typed
  `text_header_row` instead of a section heading. The heading is now matched by either marker.
- **Search did not find a renamed app by its new name** on launchers that search through the Google
  app's connector (Pixel 11 Pro, `CP4A.261205.008.B2`). Renamed apps are now added where every search
  path hands its results to the app drawer.
- **Hiding the dock clipped the Home screen's labels** on Pixel 11 Pro: the Home screen's profile
  could be built before the dock's row was given to the grid, so seven rows were squeezed into six
  rows' height. The row is now given whichever way the profile is built.
- **Double tap the status bar to sleep turned the screen off without locking it** until the lock
  delay ran out. It now sleeps as the sleep key does, which locks at once when the power button
  locks instantly (the device's own setting).

- **Split screen and bubble buttons were oversized on Overview only's grid cards.** A button now
  takes at most a quarter of its card's width, from 40dp up to the 56dp it keeps in the carousel.

### Changed

- **Compatibility & diagnostics no longer says Disabled** for a feature that is switched off. Each
  feature shows whether it can work on this launcher: Compatible, Unavailable or Failed.

## 0.1.8

### Fixed

- `scripts/check-project.sh` looked for the old `dumpsys notification --zen` string after Modes moved
  to `contextual_mode` first; it now checks both sources.

### Added

- **At a Glance** page under Home screen. **Show on every home screen** puts At a Glance on every
  home screen whose top row is free, not only the first. The launcher's own item is copied into the
  bound model in memory only; the database is never written and nothing is moved to make room.
- At a Glance now follows a Mode: when a Mode's home screens hide the first page, it shows on the
  Mode's first page instead of disappearing (when that page's top row is free).
- Each Mode's page in **Assign home screens to Modes** has an **At a Glance** choice: Use main
  setting, All home screens, or one Selected home screen of that Mode's. When several Modes set it, the one that came
  on last wins, as with the other per-Mode settings.
- A new app is never placed under an At a Glance copy: the copies count as taken cells when the
  launcher looks for room.
- **Information cards** and **Extra information** in At a Glance, rewritten from Smartspacer's
  built-ins and drawn by the launcher's own At a Glance on the home screen, no Smartspacer needed:
  cards Torch, Calendar, Date, Clock and Greeting; extras Next alarm, Battery level, Date, Time and
  Next calendar event. Each has a switch and a **When to show** choice (always, while music plays,
  while charging, or a part of the day). A card the system already shows (Pixel's own torch card)
  is not shown twice.
- **Screen time** as a card (total and the three apps used most) and as a short extra, from usage
  access Pixel Launcher already holds.
- **Calendar access**: the calendar card and extra read events through this module's own app, which
  asks for the Calendar permission once; Pixel Launcher itself still has none.
- **Change order** for information cards and for extra information. Backups and reset now carry
  which sources are on, when each shows and their order.
- **When to show** also offers while on Wi-Fi, while on mobile data and while headphones are
  connected (wired, USB or Bluetooth).
- **Options** for each source: **Hide after** 5 to 60 minutes once its content last changed
  (Smartspacer issue 394), a name for the Greeting card, and one calendar or all for the calendar
  card and extra. Options are backed up with the rest.
- **Notification** card: the newest notification from apps you pick (or any app), while notification
  dots are on, through Pixel Launcher's own notification listener.
- **Widget** card: one app widget of your choice drawn inside At a Glance (Smartspacer's widget
  target), hosted by this module with its own widget host; switching it off releases the widget.
- The calendar sources can read several chosen calendars at once.
- **Hide after** keeps its clock across a launcher restart: content that was already showing hides at
  the same time as before the restart, instead of starting over.
- The **Widget** card asks the widget for the size At a Glance really gives it, measured on the home
  screen, and keeps it clear of At a Glance's page dots.
- The calendar card and Next calendar event skipped every event without a status (events made on
  the phone, and some synced ones); they now show them.
- The calendar card is left out while Pixel's own calendar card shows, as the torch card already was.
- **At a Glance** settings redesigned in Material 3 Expressive:
  - a live preview at the top, over your wallpaper: swipe or tap through its pages, which slide
    with the wallpaper drifting behind them; changes slide in as soon as the home screen has them;
  - **Demo** shows At a Glance for a moment you pick (a time of day or any exact time, music,
    headphones, charging, Wi-Fi, mobile data), starting from the phone as it is, so each When to
    show choice can be checked without waiting for it. Demo never changes the home screen;
  - the preview stays pinned at the top while you scroll, so every change can be watched;
  - **Cards** and **Extras** as toggle tiles with a short state ("Off", "On", "Charging"); a tap
    turns one on or off, its sliders button opens a sheet with a main switch, When to show as chips,
    and its options; a long press opens the sheet too. **Reorder** sits beside each heading and
    opens a list you put in order by dragging (TalkBack offers Move up and Move down);
  - **Every home screen** as its own card, and a calendar note only while it is needed;
  - shorter names and descriptions throughout, haptic ticks on toggles and drags, and
    **Reset At a Glance** at the bottom (asks first).
- **When to show** takes a **custom time**: from and to (past midnight too) and the days of the week,
  with Weekdays and Weekends as shortcuts. **Hide after** takes any number of minutes.
- New options: the calendar card can show events 30 minutes to 2 hours ahead (or any number of
  minutes); the next alarm 1 to 24 hours ahead; battery level only at or below a level; the
  notification card can hide the message text.
- Module pages no longer scroll under the status bar.
- **At a Glance**, **Reorder home screens**, **Assign home screens to Modes** (and each Mode's
  page) and **App labels** now open as real Pixel Launcher Settings screens, with the stock title bar
  and the stock open, close and back-swipe animation, the same as Dock. **Customize** on the home
  screen opens At a Glance the same way.
- **Check for updates** (Advanced, on by default): each time Pixel Launcher starts, the module's app
  sends one bodiless request to this project's GitHub `releases/latest` page and reads the newest
  version from where it points; a newer one is offered the next time the home screen shows, with
  **Update** (opens the release page) and **Later**. Pixel Launcher has no Internet access, so the
  module app now holds the Internet permission, used for this and nothing else.
- The pinned At a Glance preview hangs from the title bar: a full-width band in the bar's own colour,
  with large rounded corners and a soft shadow over the rows passing under it.

### Changed

- At a Glance "Show on every home screen" off now means only your first home screen. While a Mode
  hides it, At a Glance shows on that Mode's pages only when the Mode says so (All home screens, or a
  selected one); "Use main setting" no longer puts it on the Mode's first page.
- Touch and hold At a Glance on the home screen: the menu now has **Customize**, which opens that
  screen over the home screen.
- The README is a short overview with four current screenshots and a **Sponsor** button; GitHub
  shows a Sponsor button on the repository too (`.github/FUNDING.yml`). Details stay in the other
  documents it links to.

### Performance

- At a Glance's "When to show" reads the clock only for a time-based choice: 24 fewer allocations
  per At a Glance update with three always-on sources (536 to 512, measured), no change in time.
- The long-press menu hook looks up what builds its **Customize** item on the first At a Glance
  menu instead of at launcher start.
- `DeviceProfiles.verticalBar` calls through `Invoke.noArgs` (no argument array per call).

### Removed

- 23 strings and 2 drawables nothing used any more, two emptied string files, and 22 screenshots
  the README no longer shows.

## 0.1.7

### Fixed

- **Grid & size and Widget stacks were off on the November system update** (`CP4A.261105.040.A1`,
  launcher still 907). That build moved a widget's smallest size off `ItemInfo`: a grid migration
  entry keeps it in `resizeParams`, and a widget's provider holds it for the rest. One lookup
  (`MinSpans`) reads whichever this launcher has, and a drag reads it from the widget's own view,
  with no call out of the process. The 308 contracts all resolve on a Pixel 8 Pro.
- **The compatibility report showed the latest launcher through fallbacks.** Contracts and lookups now
  name `CP4A`'s members first (`OseWidgetView`, `activityContext`, `longPressHelper`, `resizeParams`,
  the provider's spans), and `CP3A`'s are the fallbacks: 309 of 309 resolve with none by fallback on
  a Pixel 8 Pro, and no DexKit match is needed at start.
- **DexKit could not match a member renamed by a launcher already fingerprinted on the device.**
  Re-recording a build listed the new names, such as `activityContext` for `mActivityContext`, as
  never renamed, so the matcher skipped the right answer. Only names both builds share now count,
  and fingerprints from the earlier format are replaced (FORMAT 3). The self-test expects a renamed
  member under its current name.
- **The compatibility report was not written again after a system update** that kept the
  launcher's `versionCode`. It is now written once per `versionCode` and system build.

- **Pixel 11 Pro and other launchers of the earlier internal layout** ([issue 1](https://github.com/MrxSiN/PixelLauncherEvolved/issues/1);
  `CD1A.261005.003`, launcher 907, 255 of 282 contracts). The same `versionCode` hides the
  layout of Android 17 `CP2A` and AOSP `android-17.0.0_r1`, not QPR1's. Each lookup now prefers the
  QPR1 name and falls back, by exact name and with its types checked, to that layout's own: the
  builder nested in `DeviceProfile`, `isVerticalBarLayout` on the profile, the profile's m-prefixed
  parts, the grid spec made by `InvariantDeviceProfile$DisplayOptionSpec`'s constructor (the dock's
  icon count and All apps columns), `updateActionButtonsVisibility` (Overview actions),
  `OseWidgetView` (the search bar), `TaskbarConfiguration(boolean)` (Taskbar only) and a provider's
  static `create` (spacing). Not tested on a Pixel 11 Pro; the report marks each fallback with ⚠.
  Grid columns and rows, icon size, full tablet layout and widget stacks stay unavailable there.
- **Overview only and Full tablet layout were reported compatible and then failed to install** where
  the device profile builder or the grid pick is missing. Every member they install with is now on
  their contracts (307 in all, from 282), so they are shown unavailable instead. Full tablet layout
  finds the grid pick before it hooks anything, so the tablet classification can never be on
  without the phone grid kept.
- **A layout mode that failed to install stayed on:** its switch was read as on by the other layout
  hooks and a change to it rebuilt the layout. A mode now counts only once its feature has
  installed; the switch itself is kept.
- **A Grid & size part that failed halfway** (icon size, spacing, All apps columns) left the hooks
  it had set; a part now takes them back, as a feature does. The dock's icon count is one such part:
  without it the dock still hides, and its capacity is never raised for a count nothing shows.

### Changed

- The exact-name and typed field lookups the fallbacks use live in `Reflect`, and the Modes and
  Wallpaper & style code uses them instead of its own copies. Behaviour is unchanged.

## 0.1.6

### Added

- **Widget stacks**, in Home settings → Pixel Launcher Evolved → Home screen → Widgets → Widget
  stacks (off by default). Several home screen widgets share one place and stay real, working
  widgets.
  - **Creating:** drop a widget onto another and hold it there a moment (the widget under it
    shrinks inside a frame in the theme colour, with a light tick); **Create stack** in a widget's
    long-press menu offers the launcher's own widget picker or a widget already on the home screen.
    A widget that joins takes the stack's size when its app allows; one that cannot, or a full stack
    (10 widgets), shows a red frame and a refusal tick, and the drop moves the widget as usual.
  - **Switching:** swipe up or down (or sideways, a setting; right-to-left layouts reversed). The
    widget follows the finger, the next one slides in already loaded with rounded edges and a slight
    depth, and a spring takes over from the finger's speed; a touch catches it mid-settle. Stacks
    stop at either end with a little give instead of wrapping, sideways too (the page turns from
    outside the stack). Lists keep their own scrolling. Dots beside the stack show where you are (Automatic,
    Always show, or Only while swiping).
  - **Managing:** **Add widget** and **Edit stack** in a stack's menu. Edit stack lists each widget
    with its preview, Move up/Move down buttons, and Show, Widget settings, Show at (a time of day),
    Move to Home screen and Remove widget; plus Unstack and Remove stack (asked first, deleted the
    launcher's own way). The launcher's own Remove deletes the widget on show and the next one takes
    its place. Resizing a stack keeps to sizes every widget in it allows and resizes them all.
  - **Smart rotate widgets** (off by default): as you come back to the home screen, a stack shows
    the widget you set for the time of day, with a quiet cross-fade, unless you chose one in the
    last two hours. **Remember last widget** (on by default): off, stacks go back to their first
    widget as you come back. Nothing runs on a timer.
  - **TalkBack:** "Widget stack. Calendar. 2 of 4.", with Next widget, Previous widget and Edit
    stack actions. With animations off every change is immediate.
  - **Restore standalone widgets** puts every stacked widget back on the home screen, in free space
    where there is room. Each widget stays an ordinary widget in Pixel Launcher's own database;
    turned off, or without the module, each waiting widget shows on a home screen of its own and
    nothing is lost. Stacks are kept by launcher item id in `widget_stacks` and are not part of a
    backup; the switches and the dots choice are.
- **Per-Mode choices.** Each Mode's page (Home screen → Assign home screens to Modes → a Mode) now
  holds, under Apps, Appearance and Search results, what changes only while that Mode is on:
  **Also show regular home screens** beside its own; **Hidden apps** left out of the drawer and its
  search; **Top of app drawer**, chosen apps under the Mode's name at the top of All apps (headed with
  the launcher's own text row, closed with its divider; they stay in A–Z too); its own **Icon pack**
  (or System icons); its own **Wallpaper blur**; a **Home screen tint** (Dim, Warm or Cool, through
  the launcher's own scrim); **App labels** (show all, hide on Home screen and in folders, hide in
  the app drawer, or hide everywhere); and which **Search results** groups show. Each starts on
  "Use main setting". When several Modes that set the same thing are on, the one that came on last
  wins, as with pages.
- **Deleted Modes keep their home screens.** A Mode deleted in Settings gives its home screens back
  to the regular home screen and is listed as "<name> (deleted)": tap it to give those home screens
  to another Mode, or remove it.
- **Hide app names everywhere**, in App drawer → App labels: **Show app names on Home screen**,
  **in folders** and **in app drawer** (the suggested apps row follows the drawer). TalkBack still
  reads each app's name. In the settings backup.
- **Rename** (in an app's long-press menu, on the Home screen and in the drawer) leads with a live
  preview of the app's icon and name. Tapping the icon picks another drawable from the main icon
  pack (its default, the system icon, search), stored as Wallpaper & style stores a per-app icon.
  **Restore defaults** is dimmed while nothing differs.
- **Refresh icons**, in Advanced: draws the icon pack's icons again without a restart, for a pack
  that changed without an update.
- **Layout recovery**, a screen in the module's own app (Android Settings → Apps → Pixel Launcher
  Evolved → its settings, or the module manager), for when Pixel Launcher cannot open its own
  settings. While the layout depends on the module (a custom grid, a hidden dock's row, more dock
  icons than the grid's own), the launcher keeps two copies of it: one from before it first came to
  depend on the module, and one from its last start. Recovery lists them and puts one back after you
  confirm; the launcher restores it as it next starts, before it opens its layout, and keeps the
  replaced one beside the copies. Needs root.
- **Compatibility & diagnostics** tells apart a feature unavailable on this launcher, one that
  failed to start, one that is off and one that is running, and lists the features that failed to
  start; the copied report says why.

### Changed

- **Assign home screens to Modes** (was Modes pages) opens as a full Settings-style page, and each
  Mode as its own page that saves as you leave it, like **Reorder home screens** (was Organize home
  screens). A Mode with no home screens says it uses the regular home screen. Home screens are
  reassigned only when the choice changed.
- Settings, dialogs, notifications and the recovery screen are written in sentence case with the
  same terms throughout (home screen, app drawer, icon pack, Mode). The long-press row reads
  **Rename** in English; other languages keep the launcher's own translated "Edit Name".
- The double-tap action added during this cycle was removed before release: a home double tap turns
  the screen off, as before. Older backup files that name it still import.
- A Mode change, or a Mode's label choice, rebinds the launcher's loaded home screen instead of
  reading its database again (ledger 34, 36).
- Hidden apps and the drawer section are read from cached state on the drawer and search paths
  (ledger 38–40); the layout copy at launcher start runs at background priority (41). Widget stacks
  allocate nothing per drag move and keep launcher lookups once found (42).
- The release workflow publishes a SHA-256 beside the APK and refuses a debug-signed release. CI
  runs the unit tests and fails when a generated file drifts.

### Fixed

- **Modes on a phone with a work profile or a second user:** the launcher was given every user's
  Modes; it now reads only its own user's.
- **Deleted Modes came back:** a Mode deleted in Settings was still read as one. Only live Modes
  are read, and a read that was cut short or changed while reading says so instead of showing fewer
  Modes.
- **A slow Modes read** could block the provider for as long as the command kept running: it is now
  bounded (15 seconds), refused past 256 KB, and says why it failed (refused, timed out, too large,
  malformed, unreachable) instead of always asking for root. The dump is cut to the Zen section
  (1.35 MB to 15 KB).
- **An older Modes read finishing last** could put a Mode that had already gone off back on screen.
- **The first home screen waited on the Modes read:** with the module's app slow to start, the home
  screen appeared after 7.1 s; it now binds at once with the last read (0.63–0.68 s measured), and
  one forced reload fewer.
- **Every home screen given to a Mode** with no Mode on left home with no page at all: home now keeps
  an empty first page with the dock and search bar, and settings no longer let the last regular home
  screen go to a Mode.
- **A feature that failed while installing** left the hooks it had set running half of it; they are
  now taken back, and the rest of the module installs as before.
- **Hidden apps** showed in the drawer's suggested apps row.
- **A hidden dock with Taskbar only** gave the home screen a row the taskbar kept; it no longer does.
- **Widget stacks** (found while testing this release): a stack swipe up or down could turn the home
  screen page, and sideways a swipe could open the long-press menu; a widget added from the picker
  left an empty home screen behind and could be drawn over other icons.
- **Layout recovery** drew its first lines under its title bar.

## 0.1.5

### Added

- **App labels**, in Home settings → Pixel Launcher Evolved → App drawer → App labels. **Per-app
  labels** lists every app (searchable, with work, private-space and cloned apps marked); each opens
  a dialog with a **Name** (empty uses the app's own), **Show label on Home screen**, **Show label in
  app drawer** and the app's own name and component for reference. A new name shows on the Home
  screen, the dock, folders, the drawer, its suggestions row and search results; the drawer sorts
  and letters the app under it; search finds the app by either name; TalkBack reads the new name
  then the app's own description ("Zeta Math, Calculator"), notification wording included. A hidden
  label leaves the icon where it was. Deep shortcuts and Recents keep their own titles. Stored per
  component and profile in `home_app_labels`; nothing in the launcher's database or icon cache is
  rewritten. **Reset custom labels** returns every app to stock. Nothing is hooked until the first
  label is chosen. Backed up under `appLabels` with the profile named by kind.
  **Rename on Home screen only** keeps new names to the Home screen, dock and folders, leaving the
  drawer, its order and search on each app's own name. **Edit Name** in an app's long-press menu,
  right after Pause app, on the Home screen and in the drawer, opens the same dialog.

### Changed

- **Modes pages** and **Organize home screens** draw each page with the launcher's own preview
  (`get_preview_bitmap` with `workspace_page_id`), one page at a time on a worker thread, instead of
  rebuilding it from the model by hand. Every icon, label, folder and widget is the launcher's own
  view. The newest request's picture wins, so an older drawing finishing late never replaces a newer
  one, and each preview is released once drawn. Pages are drawn again every time the screen opens, so
  a widget shows what it shows now; the previous picture stays up until its replacement is ready.
- The wallpaper behind those pages is read from the wallpaper file, through Wallpaper & style
  (`RecentWallpapersProvider`, method `ple_home_wallpaper`, callable only by the launcher, the shell
  and root), because the launcher may not read it. It is the part of the file the display crops,
  kept once per wallpaper in the launcher's files. Each page shows its own part of it: its place
  among the pages home shows it with (its Mode's, or the ordinary ones), at the launcher's own
  parallax step, with home's zoom and blur. Wallpaper & style must be in this module's scope for it;
  without it, or with a live wallpaper, pages keep a plain gradient behind them.

### Fixed

- The home screen no longer goes blank for about 160 ms six seconds after returning home. The
  wallpaper used to be photographed off the display with the launcher's window hidden; hiding it
  dropped window focus, so the picture was then thrown away, and it still carried home's blur.
- Modes pages and Organize home screens no longer freeze the launcher for up to half a second when
  they open: the Modes are read off the main thread (a second tap while they are read is dropped).
- Pixel Launcher no longer keeps every old copy of itself alive after it recreates itself (a theme or
  dark mode change). Four of this module's per-frame listeners stayed on the window after their view
  was gone; they now leave with it. The Recents card one was also checked every frame for every card
  ever shown.
- Wallpaper & style → Layout → Custom no longer adds one more per-frame listener each time it opens.
- No more log lines on every launcher pause and resume, or on every blur pause.

## 0.1.4

### Added

- **Grid & size**, in Wallpaper & style. Layout gets a **Custom** tile after Google's grids, with
  sliders for **Columns** and **Rows** (3 up to what keeps a 48dp touch target and a label line on
  this screen: 6 columns and 8 rows on a Pixel 8 Pro) and **Horizontal** and **Vertical spacing**
  (Compact, Default, Relaxed). Icons gets a **Size** tab (Small, Default, Large, Extra large), and
  Home settings → App drawer gets **Columns** for All apps. Values go in where the launcher reads its
  own (grid option, responsive cell and workspace specs, the profile's grid spec), so cells, icons,
  labels, dots, folders, drag outlines, dock and widgets all come from the launcher's math; nothing is
  scaled after layout. A custom grid gets a database of its own (`launcher_ple_<c>_by_<r>.db`) and
  the launcher's own migration copies the layout over, leaving the previous database untouched; going
  back to the launcher's grid restores the original arrangement exactly and deletes the module's
  databases. A grid a Home screen widget cannot fit in at its smallest size is refused by name, and
  every migration into or out of a module database is checked item by item and undone if anything is
  missing. Backed up as logical values under `grid` and re-fitted on import; Safe Mode puts Grid &
  size back to default on a crash loop and offers it back.
- Layout & taskbar: choosing Default, Overview only, Taskbar only or Full tablet layout applies
  live through the launcher's own grid change path (`InvariantDeviceProfile.onConfigChanged`),
  with no launcher restart. Each layout hook is always installed and reads the current mode from a
  volatile flag. A change into or out of Overview only also recreates the launcher activity, so
  Recents re-inflates its pooled task cards with the right app chip width.

### Fixed

- Taskbar only / Full tablet layout: swiping from an app into Overview, the taskbar appeared whole a
  frame after the card settled. It is kept out of the app's transition (the window manager moves it
  with the app card), and is now faded back in over 250 ms (emphasized decelerate) instead of being
  set straight back; the way home still hands its icons to the dock unfaded.
- Wallpaper & style → Icons: a tab could stop responding after Names (or any tab) was picked while
  the Size tab had been open. The tab list only rebinds a tab whose label or selection changes, so a
  tab kept the click it had when it was selected, which is none; each tab now runs the action the
  picker lists for it at the moment it is tapped.
- Wallpaper & style → Icons → Size: each size tile now draws the icon against the Extra large
  outline, and the tab uses a resize glyph instead of a text-size one.
- Grid changes keep every item on its page. The launcher's migration packed every item into the first
  free cell of the first page with room, so a bigger grid pulled icons from later pages onto earlier
  ones. Now an item keeps its page, cell and span (as much of it as fits); what a smaller grid has no
  room for takes a free cell on the same page, else a new page after the last, and is never dropped
  (only a widget whose smallest size exceeds the grid is, as before, and Settings refuses such
  grids). A grid still remembers the Home screen it had when last used, but only for items that are
  on the same page now: going to a smaller grid and back restores every such item to its cell and
  span, and an item moved to another page since is placed from the current layout.
- Wallpaper & style → Layout: with Custom already selected, the preview did not follow Columns,
  Rows or spacing (a preview reads its grid once); each preview's own profile is now rebuilt.
- Wallpaper & style → Icons: leaving Size for another tab showed the previous tab's pane for a
  moment and skipped the animation. Size now enters and leaves with the sheet's own 200 ms
  height ease and fade, and the pane the picker brings back is kept unseen while Size fades out.
- Wallpaper & style → Layout: previews read and wrote the launcher's real grid databases, the Home
  screen's included, migrating from whichever grid was previewed last. A preview could differ from
  what Apply gives (6 × 6 showed 2 of 8 icons) and could rewrite a grid's remembered layout. Each
  preview now works on copies in a folder of its own (the launcher's `PreviewContext.mDbDir`, deleted
  when the preview closes), always migrated from a fresh copy of the Home screen's database, with the
  same rules as Apply. A preview's grid no longer overwrites what the module records of the
  launcher's own grid and dock (a preview's profile holds `ProxyPrefs`).
- Wallpaper & style → Layout: changing Columns or Rows showed the old grid's layout in the preview
  first (icons missing, the search bar gone, items on the wrong cells) before the new one. The
  preview is now drawn once, after its model has loaded the new grid.
- Wallpaper & style → Layout: after previewing another tile, Custom borrowed that grid's icon sizes
  and spacing (Large's icons on a 4 × 6 grid, zoomed and cropped) and could show its size. Custom is
  now always built from the launcher's own grid.
- Wallpaper & style → Layout: the Custom tile's grid icon kept its old size until the picker
  restarted; it now redraws as Columns and Rows change, and stays in view while the list refreshes.
- Changing Columns or Rows no longer rebuilds the running launcher while it is on one of Google's
  grids; only the previews use those values then.
- Home settings → Home screen: the summary no longer lists Spacing, which moved to Wallpaper & style.
- Modes: with two Modes on that both have pages, the one turned on last now wins (it read the
  `lastActivation`/`lastManualActivation` of each rule); the Modes order breaks ties.
- Spacing had no visible effect: it scaled the gaps between cells, and the cells shrank to absorb
  them, so icons moved by a few pixels. Spacing now moves the change into the grid's outer padding, so
  cells keep their size and icons spread out (Relaxed, keeping 30% of the padding) or draw together
  (Compact, a quarter of the gap).

### Changed

- Wallpaper & style → Layout: Columns and Rows are sliders, and Horizontal and Vertical spacing moved
  there from Home settings → Home screen, as sliders that apply as they are picked. They are
  Wallpaper & style's own Material 3 Expressive slider, with its track, handle and colours; a
  platform slider stands in if that one cannot be built. The panel only shows while the Custom tile is
  selected, opening and closing with the sheet's own 200 ms ease.
- Home settings: slider rows sat their title 8dp from the card's top and their handle well over
  16dp from its bottom; both are now 16dp, as in every switch row.

- Full tablet layout deleted Home screen items in the bottom row. A large screen made the launcher
  pick its `tablet_normal` grid (6x5), which it cannot migrate a phone grid to, so it kept the phone
  database and its loader removed every item below the fifth row. The grid option is now picked with
  the stock screen classification, so Full tablet keeps the phone grid and database (4x6 on a Pixel
  8 Pro) and changes only the tablet surfaces: taskbar, Recents and the dock's taskbar handoff.

- Home screen → Dock. **Show dock** hides the dock's icons live, keeping the search bar, and
  gives their space to the Home screen as one more row of apps (no grid migration: the launcher's
  recorded grid stays on its own rows). Showing the dock again first moves anything in that row, on
  every page, including pages a Mode hides, to the rows above or to a new page. Pinned
  apps stay in the launcher's database and come back when the dock is shown again; the hidden dock
  accepts no drops and is left out of TalkBack. Greyed out, with the reason, while a taskbar is on,
  because the taskbar mirrors the dock.
- **Icons in dock**: a stepped slider from 1 icon to as many as keep a 48dp touch target each with
  8dp between them (7 on a Pixel 8 Pro 4x6 grid), applied live through the launcher's own grid
  change path, with no restart. Past what fits at the Home screen's icon size the dock's icons,
  suggested apps included, shrink to their cells; an icon dragged out of the dock gets its size back. A count above the grid's own raises the dock's
  database capacity with it. The grid's own count reads "Default"; other counts have no summary.
- **Move to Home screen** (on by default): a lower count, from the slider, Reset all tweaks or an
  import, moves the pinned apps it leaves out to the first free Home screen space, or a new page,
  with no prompt. Off, they stay pinned in dock slots the dock no longer shows, and those slots are
  kept in the launcher's capacity so they are never deleted; a bigger count shows them again.
- The Dock page ends with **Before you remove this module**: turn Show dock on and set
  Icons in dock to Default first, because without the module Pixel Launcher deletes whatever lies in
  the extra Home screen row and in dock slots past the grid's own count.
- Backups carry `hideDock` and `dockIcons`. Older backups import with the stock dock.

## 0.1.3

### Added

- Icon packs, chosen in Wallpaper & style → Home screen → Icons pack, under the system's own
  Icons option. The page grows out of the picker's home screen card, with the real home screen on
  top, drawn by Pixel Launcher over the wallpaper as home shows it, and every installed pack as a
  tile in the picker's own option sheet under it. Tapping a tile previews the home screen with that
  pack's icons without choosing it; the toolbar's Apply makes it the home screen's, as on the
  picker's own option pages.
- Icons are drawn from an installed icon pack (ADW, Nova, Apex, Go, Atom, Lawnchair and Teslacoil
  conventions; `appfilter.xml` as an asset or an XML resource). Pack artwork goes through the
  launcher's own icon pipeline, so shape, shadow, work badges, notification dots, folders, search
  results, predictions and the taskbar all show the same icon. Apps the pack does not map keep
  their stock icon, themed or not. Dynamic calendar icons follow the date. Per-app icons pick a
  different drawable from the pack, or the stock icon, for one app in one profile. System leaves
  Pixel Launcher's icon path exactly as it was.
- Changing the pack, an override, or updating or removing the pack redraws only the affected icons
  without a launcher restart. When home comes back after a change made in Wallpaper & style, the
  new icons are brought in one after another, and a notice says the change is under way and when
  it has landed.
- Backups carry the icon source, the pack and the per-app icons, by name. Older backups import
  with icons left to the system.
- Wallpaper & style is now in this module's scope, for the icon pack and its previews only.
  Existing installs need it enabled in the Xposed manager.

### Fixed

- With Blur wallpaper on, Wallpaper & style's home screen preview showed the wallpaper sharp. It
  is now blurred as home is.
- With Blur wallpaper on, opening and closing the app drawer snapped the whole home screen to a
  heavy blur on the first frame and back to sharp on the last. The workspace now blurs in and out
  with the drawer, as it does on a stock home screen.
- With Focus home screens on, a Mode that changed while an app was open no longer leaves home
  blank for most of a second after going back to it.

## 0.1.2

### Added

- Tweaks keep working when a launcher update renames or moves what they hook.
  Every lookup is still by name first. When a name is gone, the module matches
  it with DexKit against a fingerprint (strings, calls, callers, fields, types)
  recorded from a launcher build where it resolved, and writes the answer down
  for that launcher build, so DexKit runs once per update and never on a normal
  start. Fingerprints are refreshed in the background the first time each new
  launcher build starts. A normal start costs about half a millisecond more.

### Changed

- Overview costs the launcher about half the main-thread time it did. Each task
  card looked its app chip up by resource name on every frame the launcher drew,
  once for the bubble button and once for the split button, and built a list of
  its children to find its own button; the action row and its entrance built
  lists and sets per frame as well. Those are resolved once and walked by index
  now. Measured on a Pixel 8 Pro over 60 Overview open/close cycles: launcher
  main-thread CPU 19.7s to 10.8s, janky frames 54 to 15, slowest 1% of frames
  15ms to 11ms.
- The app drawer no longer re-reads the hidden-apps list once per app. The stored
  list is parsed when it changes, not on every check, so a rebuild of the drawer
  asks each app in about half the time and allocates nothing for it.
- Drawer search and a few layout paths call the launcher's own methods without
  allocating an argument array each time, and search result filtering allocates
  a third less per keystroke.
- App drawer search reads each result by calling the system's search result
  class directly instead of through reflection. Measured on a Pixel 8 Pro,
  filtering a keystroke's results takes about 18% less time and allocates
  another third less.
- Double tap to sleep hands the screen off to a thread that is already waiting
  instead of starting a new one per tap.

Nothing about what the tweaks do, or the settings they keep, has changed.

## 0.1.1

### Added

- Double tap status bar to sleep. Two taps on the status bar turn the screen
  off, switched on under Home screen → Gestures. The status bar is SystemUI's
  own view rather than the launcher's, so the gesture is watched inside
  SystemUI, which holds `DEVICE_POWER` itself: unlike the home screen gesture,
  this one needs no root. Taps a child of the status bar wants — a chip, the
  clock — still do what that child does.
- Both sleep gestures now end the screen around the point they were taken at.
  SystemUI opens the screen from an ambient-display tap with a circle growing
  out of the finger; the same circle, driven against a falling reveal amount,
  closes it. The point is carried from the launcher to SystemUI in a broadcast
  that only a sender holding `STATUS_BAR` can send.
- SystemUI is now a second scoped package. Every tweak still installs in the
  launcher; SystemUI is entered only for the two things the launcher cannot do,
  which is drawing the screen off and seeing a touch on the status bar.

### Fixed

- Double tap to sleep opened the camera. The screen was ended by injecting
  `KEYCODE_POWER`, which the platform counts: two inside the multi-press window
  are its own "press power twice for the camera" gesture, so a gesture that
  fired twice — or a tap repeated because the root shell had not answered yet
  — launched the camera instead. It now sends `KEYCODE_SLEEP`, which carries
  no gesture and only ever sleeps. Pressing the power button twice still opens
  the camera, because nothing touches the power button's own path.
- A second screen off asked for while the first was still reaching the root
  shell is dropped rather than run, so a repeated tap cannot land a stale key on
  a screen the user has since woken.
- The screen off no longer sweeps in from the power button's edge. That reveal
  is what SystemUI uses for a sleep whose reason is the power button, which is
  what injecting the power key made it.

### Changed

- Advanced page: Backup & restore moved above Restart Pixel Launcher and
  Compatibility & diagnostics, which now carry a Launcher heading of their own
  rather than reading as part of the backup card.

## 0.1.0

Fully compatible with Android 17 QPR1 (September 2026), build CP3A.260905.009,
Pixel Launcher 907: 57 of 57 launcher contracts resolve, with no fallbacks.

### Added

- Settings reorganised into Home screen, App drawer, Overview, Layout & taskbar
  and Advanced pages, each with headed groups drawn as Material 3 Expressive
  cards. Switches read as what is shown rather than what is hidden; the stored
  keys are unchanged. The layout modes are one radio group whose dot springs in.
  A row greyed out by a switch stays on the page rather than vanishing.
- Compatibility & diagnostics, under Advanced: module and framework versions,
  Android, build, launcher versionCode, libxposed API, root, each feature's
  status, hook counts and every launcher contract, with a report to copy.
- Launcher contracts: every member a tweak stands on, checked against the
  running launcher once per process. A unit test holds each to the feature
  sources.
- Per-feature compatibility gating. A feature whose required members are
  missing is not installed, and its switch is greyed out and says it is
  unavailable on that launcher version.
- Automatic compatibility analysis, logged the first time each launcher
  versionCode starts.
- Safe Mode. Uncaught launcher crashes are recorded; three within 60 seconds
  switch the experimental layout mode off before any feature installs, and the
  home screen offers to restore it or keep it disabled.
- Backup & restore, under Advanced: export settings to a portable JSON file
  through the system file picker, import one, or reset all tweaks.
- Organize home screens moves on Material's shared axis and answers predictive
  back by shrinking towards the swipe.
- Organize home screens, a row on the Home screen page that opens a full screen
  laid out as an Android 17 Settings page: every page as a live preview,
  including the ones a Mode hides, which carry that Mode's icon and name. A page
  is moved by touching and holding it, then dragging; it lifts on a spring, the
  others spring aside, and screen readers get Move earlier and Move later. The
  launcher shows pages in ascending screen id, so leaving the screen gives the
  moved pages the ids of their new positions, in one statement on the
  launcher's model thread, and reloads. Focus assignments and saved page
  pictures follow their pages. The first page cannot move: At a Glance sits over
  its top rows, and another page's top row would be drawn under it.

### Fixed

- Overview only lost its snackbar hook on Android 17 QPR1, which folded
  Snackbar.getDismissTimeout(ActivityContext) into Snackbar.show(ActivityContext,
  CharSequence, int, Runnable, Runnable). The phone-surface list wraps show now.
- A page given to a Mode that was later deleted in Settings stayed hidden and
  could not be offered to another Mode. A Mode no longer reported by the device
  gives its pages back, and leaves the Mode order.
- Tweaks load at boot. The launcher starts before the first unlock, when
  credential encrypted storage refuses to open a preference file, so every tweak
  failed to install until the launcher was restarted. Settings now live in device
  protected storage. The file earlier versions wrote is moved on the first
  unlocked start; a locked start that finds it still there uses the defaults,
  moves it on unlock, and restarts the launcher when the screen goes off.

- With Modes home screens on, a newly installed app went onto a page a Mode
  hides, because the launcher places a new app on the first screen in its model
  with room, and the model holds every screen. The Mode pages are now added to
  the screens its space finder passes over, so the app goes onto an ordinary
  page or a new one. Dragging an icon past the last page also failed: the page
  the drag makes gets an id one above every screen, and the hook that stops the
  launcher laying out hidden pages refused it for not being on the visible list.
  Only pages that exist and are hidden are refused now, and the new page is taken
  in without rebinding the workspace, which used to race the icon being saved. A
  page made while a Mode's pages are showing belongs to that Mode.
- With Modes home screens on, removing the last icon from a page — uninstalling
  its app, say — left a blank page. The launcher's removal of empty pages was
  being held off to protect hidden pages, but on this launcher it only removes
  page views and never touches a hidden page. It runs again, and a removed page
  is dropped from every Mode, so a later page that reuses its id is not hidden.
- Modes pages previews of pages a Mode hides were deleted from disk whenever the
  first capture after a launcher start ran before the saved pictures had been
  read back. A picture is now dropped only once its page is gone. A page with no
  picture is drawn on geometry measured off a real page — grid, icon and label
  size — with labels, and the dock and search bar borrowed from a photographed
  page, faded in from above the search bar rather than across it. A widget is
  inflated from its preview layout at its home screen size in the theme in
  force, so it follows dark mode; one with only a preview image shows that.

### Changed

- Focus home screens is now called Modes home screens, and Focus pages is now
  Modes pages, after the Modes they follow. Existing page assignments are kept.

- Dialogs arrive and leave on Android 17's own dialog window animation rather
  than a spring of their own, which also gave closing no animation at all.
- A new build of the module reaches the launcher without a force-stop: the
  launcher restarts itself the next time the screen goes off. It is not hot
  reloaded in place, because its views and callbacks belong to the build that
  made them.
- Modes pages is drawn the way Android 17 QPR1 draws Material 3 Expressive
  dialogs: an extra-large rounded surface, pill buttons with the committing one
  filled, and Google Sans type. The Modes are one grouped card led by the icon
  Settings shows for each Mode, now carried from the module's app with the rest
  of the Mode, and the Mode that is on wears a badge. A page picked for a Mode
  shrinks inside a primary outline on a spring while its corners grow rounder,
  and gets a filled check. The colour roles, card shapes and type scale the
  settings rows already used are shared with these dialogs rather than copied.
- Open Web Search with is the same kind of dialog: the apps are one grouped card,
  each row led by the app's icon (the Google app's for the launcher's own answer)
  and ended by a radio button whose dot springs in. A tap still chooses and
  closes, a moment after the radio answers.

## 0.0.9

### Fixed

- Four more tweaks that Android 17 QPR1 (`CP3A.260905.009`) broke without moving
  the signatures they hook. Each installed and reported itself, but the launcher
  had moved the work somewhere else:

  - **Focus home screens** stopped following a Mode. The home screen kept
    whichever pages it was last shown until the launcher restarted.
    `ModelCallbacks.bindCompleteModelAsync` is still called but now does
    nothing; the workspace is built by `bindModelWithAsyncInflation`, which is
    what the filter now hooks. Which method that is lives in one place.
  - **Hide Select** left the button in Overview. The Pixel action row shows
    Select again from a shrinker-named method each task card calls after the
    row's recompute. Hidden buttons are now re-applied before the row draws,
    skipping that frame so the button never flickers.
  - **Taskbar Only** crashed the launcher on the first app opened from home.
    The taskbar now runs on a thread of its own, and the fixes that tell it the
    launcher paused or resumed were sent from the main thread. They now run on
    the taskbar's thread.
  - **Hide app drawer button** slid the taskbar off the left edge of Recents.
    The launcher already leaves hidden children out of the row width, so taking
    their space off again shrank it twice. The launcher's own width is now read
    either side of the first hide, and the space is only taken off where it did
    not drop.

### Changed

- With Hide app drawer button on, the taskbar is centred as it enters Recents.
  It used to arrive at its old width and slide to the centre afterwards.

## 0.0.8

### Fixed

- Support for Android 17 QPR1 (`CP3A.260905.009`, launcher `versionCode=907`).
  Eleven launcher signatures moved in that update, and each one silently
  disabled the tweak that read it:

  - The Overview action row's recompute, `updateActionButtonsVisibility`, was
    inlined into `updateForGroupedTask(boolean)`. Hiding a button and adding
    Clear all both stopped surviving a change of selected task. Both names now
    live in one place rather than in each feature that needs them.
  - `ActivityAllAppsContainerView.setSearchResults` gained a second argument.
    The app drawer's search results stopped being filtered. The launcher's new
    argument says whether to scroll the list back to the top and is handed back
    untouched.
  - The home screen search bar lost the host view class that identified it. A
    tap on the bar went to the Google app again instead of opening the app
    drawer's search. The bar is now recognised by the launcher's own setup call
    for it, which covers the hotseat's bar as well.
  - `DeviceProfile.mDeviceProperties` and `mHotseatProfile` dropped their `m`
    prefixes, which took Overview Only and Taskbar Only's icon count with them.
  - The orientation handler's `getSplitPositionOptions` became
    `getSplitPositionOption`, answering one position rather than a list. The
    split button on an Overview card had nothing to start the selection with.
  - The Split button is gone from the action row on every device, along with
    `updateSplitButtonHiddenFlags` and `id/action_split`, so Overview Only no
    longer has to keep it out.
  - `DeviceProfile$Builder` became `DeviceProfileBuilder`, a class of its own.
    Overview Only and Taskbar Only both hang off its `build()`, and neither
    could install at all without it.
  - `TaskbarConfiguration` lost its constructor to the shrinker, which had been
    Taskbar Only's way of reporting a taskbar. The boolean is now written on the
    device properties the launcher's own factory has just answered, which is
    read back a step later — so the hook that kept that constructor from being
    inlined is gone with it.
  - `LauncherTaskbarUIController.onLauncherVisibilityChanged` took two more
    booleans. Without it the taskbar kept believing the launcher was behind
    something after a restart, leaving the hotseat empty, and stayed drawn over
    an app after a quick switch.
  - `Snackbar.getDismissTimeout` is gone. It was one of the home surfaces
    Overview Only puts back on the phone's measurements for the length of their
    own call; that list already reports and skips a surface it cannot find, so
    the rest still apply.

## 0.0.7

### Added

- **Overview Only**, a third choice on the Tablet Layout page. It gives Recents
  the grid a tablet lays it out as, while the workspace keeps its phone grid and
  no taskbar appears. The three layout choices are answers to the same question,
  so switching one on switches the other two off.

  The launcher decides the whole tablet layout from one boolean on the device
  profile, but it measures the workspace, the app drawer, the hotseat and the
  taskbar from it once, while that profile is being built, and reads it again on
  every Recents layout. This tweak rewrites it after the profile is finished, so
  it reaches Recents and nothing that was already sized, and puts the phone's
  answer back for the length of each call from the launcher's own home surfaces
  — the drawer's insets and the auto-rotate setting among them.

  Overview's own dimensions are rewritten with it. Three of the nine the grid is
  built from resolve to zero below `sw600dp`, so a grid laid out on a phone's
  numbers would have no space between its rows, no margin to sit inside and no
  icon on a card; they are read again against the width the launcher itself
  calls large.

  Recents is laid out as a grid whether or not a gesture is running. The launcher
  decides that from a flag it only ever turns off, so a layout with no gesture in
  flight worked the page scrolls out as a phone's while the end of the swipe-up
  worked them out as a grid's — and the task cards jumped 84px sideways on the
  frame the gesture finished. Both sides now get the same answer.

  The Screenshot, Select and Clear all row is kept, with the three buttons a
  phone's row holds and the side margins it holds them in. A tablet offers those
  from the task menu instead, so the launcher hides the row, puts a Split button
  in it, places what is left against the taskbar, and lets the cards have the
  space — four separate decisions, each answered on its own. Horizontally the
  row now matches stock Recents exactly; vertically it sits under the cards as
  it does in stock, 36px lower in absolute terms because the grid's own
  rectangle is centred that much further down.

  The app chip on each card is fitted to the card it sits on. It is laid out from
  unqualified dimensions, so on a grid card a phone's width it covered nearly the
  whole of every preview; it is now capped in the same proportion the launcher
  caps it at for the halves of a split card, and its name is dropped rather than
  clipped to a single character when there is no room for it. Resizing a chip
  asks the Recents pager for a layout, and the pager answers a layout by running
  its page scrolls again, so the fit is done when the chip is inflated and
  without asking for one: the widths are written onto the layout parameters it
  already carries, from a ratio worked out once from the device profile.

- **The bubble and split buttons on a Recents card arrive with the card's app
  chip.** They were added when a card was inflated and drawn from that frame on,
  so they were already sitting on a card the launcher was still fading the chip
  onto. A button now takes the chip's own opacity, which is the launcher's
  account of how far Overview has arrived, so the two land together at whatever
  speed the gesture ran.

## 0.0.6

### Added

- **Show Split screen button**, on the Overview page. Every Recents card gets a
  button that starts the launcher's own split selection, so an app can be paired
  with another without the long press and menu that was the only way in.

  It sits in the bottom corner of the thumbnail, and moves to the opposite
  bottom corner while the bubble button is on, so the two are at either end of
  the card rather than crowding one side. Which corner it takes is decided every
  time a card is laid out, so switching the bubble button off brings it back
  across on the next frame.

  What the button starts is the launcher's own selection, begun the way the
  card's own menu begins it, so the prompt, the toast when an app refuses to
  split, and the animation are all the launcher's. Which half the first app
  takes is the half the launcher's menu would have chosen: asked of the
  orientation handler, because the shorter call that works this out for itself
  refuses to on a phone.

### Fixed

- **Focus pages opens again, and Focus home screens can read the Modes.** The
  launcher asks this module's own app for them through a content provider, and
  the authority it asked by was written out in full — so moving the module to
  the `io.github.mrxsin` package left the launcher asking for a provider that no
  longer existed, which reads on screen as root not being granted. The authority
  is now the module's package plus a suffix, asked for at runtime the way the
  screen-lock provider already did, so a rename cannot separate the two again.

### Changed

- **This module's own settings pages are drawn the way Android 17 settings is.**
  Each row is a filled, rounded shape, and a run of rows shares the rounded ends
  of a single card. The fill is the platform's own bright surface — the colour
  the settings app fills its cards with — so it follows the wallpaper and the
  dark theme. Home settings itself is untouched, this module's section in it
  included: those rows sit among the launcher's own on a screen the launcher
  lays out, so they keep the launcher's look.
- **The Overview action buttons arrive rather than fade up with the
  background.** The launcher fades the row holding Screenshot, Select and Clear
  all across the whole Overview opening, so they were lit and in place while the
  task cards were still moving. They now rise into place on a Material 3
  Expressive spring, each a moment behind the one before it, and the last of
  them comes to rest as the cards do.

  Coming from the home screen the arrival is driven by how far the opening has
  got rather than by a clock of its own, so it lands with the transition whether
  that was a flung gesture or a slow drag, and follows a gesture a person scrubs
  back and forth. Coming from an app there is no such transition left to land
  with — the launcher puts the row up already opaque, and does it about 215ms
  after the app has finished shrinking into its card — so the arrival starts on
  the first frame the buttons can be drawn and runs on a clock from there.
- **A page of this module's settings is named after itself.** The pages are
  built by this module rather than by the launcher's own navigation, and the
  launcher names an open page from the screen it built itself, so these opened
  under the title of the screen they were opened from.

## 0.0.5

### Fixed

- **Focus home screens now notices a Mode that switches itself on.** Only the
  interruption filter was watched, and Driving and Transit never move it — they
  run at `ZEN_MODE_OFF` — so nothing reported the change and the pages waited
  until the launcher was next brought to the front. Switching a Mode by hand
  looked immediate only because closing the shade hands the launcher back its
  window focus. The zen configuration tag is watched as well, which the
  notification service rewrites whenever a rule's state changes at all, whether
  or not it filters anything.
- **Reading the Modes no longer happens while the workspace is being built.**
  It is a call into this module's own app, answered out of a root shell, and it
  ran again on every bind — including the bind that same reading had just asked
  for. It happens once now, on the thread that asked to look.

### Changed

- **The Focus page swap is Material 3 Expressive.** It used to cut the
  workspace to invisible, hold it blank for as long as the model took to bind,
  then uncover it from the middle over three quarters of a second. Content being
  replaced now fades and shrinks on an emphasized accelerating curve, and
  content arriving is sprung into place — a real spring, slightly underdamped,
  so it overshoots a little before it settles.
- **The wallpaper keeps its blur through the animation home.** The launcher
  switches its own window blurs off for the length of that animation, which on a
  blurred home screen reads as the wallpaper snapping sharp until it lands. That
  pause is no longer passed on while the tweak is on.

  This has a cost, and it is the reason the approach was dropped once before. A
  back gesture follows an app's window off the screen, which puts the launcher's
  own content under the transition leash, and the blur applies to everything
  behind the surface it is set on — so the icons, their labels and the search
  bar can blur along with the wallpaper. Switch **Blur wallpaper** off if that
  is worse for you than the flicker it replaces.

## 0.0.4

### Added

- **Blur wallpaper**, on the Home Screen page. The wallpaper is blurred and
  pushed back while the home screen is showing, with the launcher's own blur at
  half the strength it uses behind the app drawer.

  It says what depth the home screen rests at and lets the launcher draw the
  result, so the effect is the launcher's own: no blur where the platform has
  switched cross-window blurs off, none behind an opaque scrim, and a deeper
  state deepens the blur rather than stacking a second one on it.

  **Blur strength** sits underneath it, greyed out while the switch is off. The
  middle is what the tweak did before it could be changed; right of it goes as
  deep as the launcher's own blur ever goes, left of it down to nothing.

  Both rows are drawn the way Material 3 Expressive draws them. The launcher's
  theme leaves a slider with the platform's old thin track and round knob, and
  reserves room for an icon no row here has, so the slider is aligned with the
  switches above it and redrawn with a tall rounded track, a handle that is a
  bar, and the gap that holds one off the other. Its colours are the launcher's
  own, so it follows the wallpaper.

  The launcher blurs its own workspace, not only the wallpaper, while the app
  drawer is the state being left, and it recomputes that only when the depth
  moves. A home screen that rests at a depth stops it moving on the last frame
  of the transition, so the workspace was left blurred — icons, labels and the
  search bar — until something else moved it. The launcher is now asked for that
  answer again once the state has settled.

  Arriving home from an app no longer leaves the workspace smeared. The launcher
  switches its own window blurs off for the length of that animation, which is
  meant to take the blur it puts on the workspace and the hotseat with it — but
  it recomputes that only when the depth has moved, and a home screen resting at
  a depth is the case where it has not. The launcher is asked for that answer
  again straight after it pauses. Measured over ten gestures, swiping up and
  going back both keep the wallpaper blurred throughout.

  The pause itself is left alone. It cannot be skipped: the animation reparents
  the launcher's own content under the transition leash, and a blur behind that
  leash blurs the icons and the search bar along with the wallpaper. Both ways
  home run through the same animation, and which one it is cannot be told apart
  where that decision has to be made — `HOOK_NOTES.md` records the three ways
  that were tried.

  This is the tweak removed in 0.0.3, on a design that answers why it went. What
  changes is the depth the home state itself reports, not the depth the launcher
  ends up applying. The launcher animates a state change from the depth it
  believes it is at, so raising only what it applies leaves it starting every
  transition out of home from zero — the blur drops out for the first frames of
  Overview and of the app drawer. Told that home is 0.15, the launcher animates
  from 0.15 and nothing drops out. Only the home state is answered for, so this
  module's one number is no longer something the app drawer's depth and Recents'
  depth have to stay above. The switch is a row in the launcher's own Home
  settings, so the Wallpaper & Style hook, the extra package scope and the
  secure setting stay gone.

- Activating or deactivating a Mode now reveals its Focus page with a circular,
  wallpaper-style transition when the launcher becomes visible.

- **Hidden apps**, on the App Drawer page: the apps you pick are left out of
  the drawer, and out of its search, so one that is hidden does not come back
  the moment its name is typed.

  They are picked in the drawer itself rather than from a list of names: the row
  opens the app drawer with a tick on every icon, tapping one takes it instead
  of opening it, and a button in the corner ends it. Apps already hidden are put
  back for the length of it, ticks on, so one can be recovered. Nothing is
  written until the button is pressed; leaving the drawer any other way keeps
  what was already hidden.

  The launcher's own per-tab filter does the hiding, wrapped rather than
  replaced, so a work app is still a work app. An icon already on the home
  screen or in the hotseat stays where it was put.

### Fixed

- Focus home screens now recognises a Mode turned on manually. Android reports
  that as an activation override while leaving the rule's condition false, so
  checking only the condition treated the active Mode as off. Closing the Modes
  sheet over the launcher also applies the selected page immediately, including
  for Modes that do not change Do Not Disturb.
- **Focus pages** no longer offers pages assigned to another Mode. A Mode's own
  pages remain visible when editing it.
- A page given to a Mode keeps its real preview in **Focus pages**. The page is
  filtered out of the workspace, so it has no view to photograph, and the whole
  set of page snapshots was replaced on every capture — which dropped exactly
  the pages the dialog is there to show. They fell back to being drawn from the
  model: widgets as empty boxes, icons without their labels. A page's last
  snapshot is now kept, and written down, so it survives a launcher restart.
- Focus page previews no longer lose their wallpaper on a launcher start. The
  wallpaper is read off the display only once the launcher has settled, so the
  first pages captured had none behind them and replaced the ones that did. A
  page captured without it now stands in only for a page that has no picture at
  all, and the wallpaper itself is kept between starts.
- A page the launcher has not filled in yet is no longer captured. Its picture
  was the wallpaper and nothing else, and it replaced the real one.
- Icons in a page drawn from the model are themed when the home screen's are.
  The launcher no longer has the setting this asked for, Themes
  .isThemedIconEnabled, so every icon came back in full colour beside a
  monochrome home screen. The themed icon is now simply asked for: the launcher
  hands one back only when it has one.
- A page drawn from the model uses the launcher's own grid, read from the page,
  rather than a guessed four by six, so its icons and widgets are the size they
  are on the home screen.
- A page with no snapshot of its own is drawn as a home screen rather than as
  a blank one. Its widgets are drawn with the same preview pictures the
  launcher's widget picker uses, on a dark surface instead of a near-white
  panel, and the search bar and folders follow the launcher's own colours.
- The wallpaper is no longer read off the display while a notification is on
  it. The shade takes the window focus and was already waited out, but a
  heads-up notification does not take it, so one arriving as the launcher came
  forward was captured and then used as the wallpaper for every page preview
  until the launcher restarted. The display is now read only once the launcher
  has been in front for longer than such a notification lasts.
- Going home with the back gesture no longer stutters. Reading which Modes are
  on is a call into this module's own app, which answers by shelling out as
  root, and it ran on the launcher's UI thread: 130ms with that app already up,
  490ms when the call had to start it. The launcher regains window focus
  part way through the back animation home, so the stall landed inside a running
  animation. Swiping home never stuttered because focus arrives there once the
  animation has finished. The reading now happens on its own thread.

## 0.0.3

Third alpha.

### Added

- App drawer search: three switches that each take one group out of the search
  results — **Hide Web Search**, **Hide Play Store** and **Hide Search in
  Apps** — on a new **App Drawer** page in Home settings. A group's heading
  goes with its rows, so nothing is left as a title over nothing, and apps,
  shortcuts, Settings results and tips are untouched. The results reach the app
  drawer from two places at once, the platform's search service and the Google
  app, and both are filtered because the filtering happens where the launcher
  merges them.
- **Open Web Search with**, on the same page: which app a tapped Web Search
  result opens. The list is every app on the device that opens a website link,
  and what is searched for is the result that was tapped rather than what was
  typed, which is the difference between typing *weather* and asking for
  *weather tomorrow*. The results themselves are opened as a link, so the app
  shows them on the first tap rather than offering to search again. Left alone,
  or pointed at an app that is later uninstalled, the launcher's own answer
  stands.

### Changed

- Home settings names the pages **Home Screen**, **App Drawer**, **Overview**
  and **Tablet Layout (Experimental)**, each with a line saying what it holds,
  so the section reads as a menu rather than as four words. The lines under the
  tweaks themselves are shorter: they sit among the launcher's own rows, which
  say what a setting does and what it needs in one line.

### Removed

- The module's own screen, and with it the activity, the application class, the
  framework-binder listener that only the screen consumed, and every Compose
  dependency. Every setting already lived in the launcher's own Home settings,
  so the screen opened on nothing to change and existed to answer one question:
  whether a framework had picked the module up. An Xposed manager answers that
  itself. The debug APK goes from 33 MB to 7 MB, and one runtime dependency is
  left.
- The application no longer declares a class of its own. What runs in this
  process is the two providers — Modes, and the screen lock — and a provider
  needs neither an `Application` nor an `Activity`.

### Changed

- The application icon is the mark alone, white, centred on the flat brand
  circle, rather than a small badge under a long diagonal shadow. The badge read
  as a circle inside the mask's circle at the one size the icon is actually
  seen, in an Xposed manager's list. The monochrome layer is now the same paths
  at the same coordinates, so the themed icon is the drawing rather than an
  approximation of it.
- The README leads with what the module is and why it has no settings app, and
  the feature list is grouped the way Home settings groups it. The screenshots
  are gone: they were captures of a real home screen, and the ones worth showing
  could not be taken without showing its contents.

## 0.0.2

Second alpha.

### Added

- Focus home screens: a home screen page can be given to one of the device's
  Modes. While that Mode is on the launcher shows only its pages, and when it
  ends the ordinary pages come back and the Mode's own are put away. Use
  **Focus pages** under Home settings to assign it.
- **Focus pages**, a row under the switch that opens a two-step chooser: pick a
  Mode, then pick its pages from live previews of the home screens themselves.
  A Mode that is on is marked, a page with no assignment reads as **No pages**,
  and the chooser says which of the three things is missing when it cannot
  offer a choice — pages the launcher has not built yet, Modes it could not
  read without root, or a device with no Modes at all.
- Unit coverage for the Focus model filter, which decides what the launcher is
  allowed to see.

### Fixed

- **Focus pages** previews show each page's own contents. The wallpaper behind a
  preview is captured by hiding the launcher and sampling the display, but the
  launcher was made visible again beside the capture request rather than when
  its result arrived, and the request itself was made one frame after the window
  turned transparent. Both raced the compositor, so the captured wallpaper was a
  screenshot of the home screen, which every preview then drew underneath its
  own page.
- Tablet mode and tablet taskbar only: switching between two apps along the
  bottom edge no longer leaves the taskbar drawn across the app it switched to.
  The taskbar is hidden for the length of a recents animation, because the window
  manager lends its window to the app, and it stands down early when the launcher
  says it is heading somewhere the taskbar aligns with — the way home, where the
  icons travel to the hotseat and that hand-off is worth watching. A quick switch
  reports that same heading part way through, so the taskbar was shown while its
  window was still the app's, and stayed there because the transition it belonged
  to was already over. Standing down now also asks whether the launcher is in
  front, which a quick switch answers for itself.
- Tablet mode and tablet taskbar only: the taskbar knows whether the launcher is
  in front again, and the hotseat is no longer empty after the launcher restarts.
  That answer reaches the taskbar from the shell, as a report of whether home is
  visible, and on a restart it arrives out of order: the taskbar is built with
  the launcher already resumed, records that, and is then handed a report
  belonging to the launcher it has just replaced.

  ```
  updateStateForFlag(1, true)  <- LauncherTaskbarUIController.init
  updateStateForFlag(1, false) <- HomeVisibilityState$init$1$onHomeVisibilityChanged
  ```

  Nothing takes that back, because the shell reports changes and nothing has
  changed since, so the taskbar spends the session believing the launcher is
  behind something. It decides a great deal on that answer, and the visible half
  was the hotseat: a launcher with a taskbar stops drawing its own hotseat icons
  while it believes the taskbar's are covering them, and the taskbar those icons
  were handed to is stashed, as a transient taskbar is on home.

  The same answer goes stale the other way round at the end of a quick switch
  between two apps: the launcher is in front for the length of the gesture and
  the shell says so, an app arrives instead, and no further report is made
  because home's visibility has not changed again. The taskbar is then told it is
  not in an app, brings its icons out of the pill, and sits across whatever is in
  front.

  It goes stale a third way going into the Google feed and back. That is an
  activity in the launcher's own task, so home's visibility never changes as far
  as the shell is concerned, and the taskbar is left with the launcher behind
  something and the hotseat empty.

  All three are repaired where the launcher can prove the answer wrong, and
  nowhere else: a report that the launcher is behind something is dropped while
  the launcher is resumed and was only just built, and a launcher that has paused
  or resumed says so when the taskbar disagrees — about having it in front, or
  about counting itself as somewhere other than in an app. The correction is made
  on the next message rather than after a delay, because the taskbar starts
  drawing itself out of the pill 18 ms after a pause, and a correction that
  arrives later is a taskbar that appears and then collapses. Every other report is the
  shell's to make, because this answer also drives the taskbar's animation
  between home and an app, and a launcher that states it whenever it likes
  animates the taskbar at moments it never intended.
- The wallpaper behind a preview is no longer captured through the notification
  shade, or part way through a page change. The launcher keeps running while the
  shade covers it, so the capture waits for the launcher's window to come back to
  the front rather than for a resume that may never arrive, and a frame sampled
  while anything was in front is dropped instead of kept. Page snapshots are
  taken from launcher views, which nothing in front can reach, so they no longer
  wait on any of this.
- The page gallery no longer squashes previews. Its columns were stretched to
  fill the dialog, which made them wider than the width the row height was
  measured for.
- Newly-created home pages appear in **Focus pages** immediately. The launcher
  commits a dragged-to empty page by changing its screen order directly, so
  waiting for a model callback missed it.
- Full model binds no longer replace the complete page catalogue with the
  filtered screens passed to `bindAddScreens`.
- Enabling or disabling Focus home screens, or changing a page assignment,
  rebuilds the workspace even when the active Mode id did not change.
- The launcher is handed a filtered model and nothing else, so no page is ever
  written out of the database. The items are what is filtered: the launcher
  keeps no list of screens, and derives one by walking the items and collecting
  the screens they name. The one write that would turn
  a hidden page into a deleted one, `Workspace.stripEmptyScreens`, is held off
  while a Mode is on, and the feature refuses to install if it cannot find it.
- Modes are read through root, in this module's own app, and answered to the
  launcher through a content provider that serves no other caller. The platform
  API is not used: since Android 15 `getAutomaticZenRules` reports only the rules
  the calling app owns, so on a real device it returns nothing at all rather than
  an error. Measured on Android 17 as `granted=true rules=0 error=null`.
- Modes are looked at when the launcher returns to the front and when Do Not
  Disturb changes, rather than on a timer. Driving and Transit run without
  touching Do Not Disturb, which is why returning to the launcher is the second
  prompt rather than the only one.

### Removed

- Blur Wallpaper, and every way it was tried. The depth floor under the
  launcher's own state handler shared one number with the app drawer and
  Recents, so every launcher state and every launcher update was a way for the
  two to disagree. Replacing the wallpaper with a blurred copy of itself fixed
  that but could not cover a live wallpaper, which stores no image. Blurring the
  bitmaps a live wallpaper renders from covered that in turn, but only for one
  app, by name, and restarting a wallpaper service to apply it risks clearing
  the wallpaper it was meant to blur.
- The Wallpaper & Style hook, and with it the `com.google.android.apps.wallpaper`
  scope. The module is scoped to the launcher alone again, and every setting is
  in the launcher's own Home settings.
- The `Settings.Secure` key the switch was stored in. A value left there by an
  earlier version is ignored and never read.

## 0.0.1

First alpha.

### Added

- Settings as a section of the launcher's own Home settings, appended under the
  landscape switch. They are built from the launcher's `androidx.preference`
  classes by reflection, and their titles and summaries are read out of this
  module's APK, so every tweak is still described once.
- Settings stored in one preference file in the launcher's own data directory,
  written and read by the same process. Installation intercepts
  `LauncherApplication.onCreate` after its base context exists, before launcher
  startup code initializes device profiles.
- Live settings: a feature that can react to a running launcher is installed
  whatever its setting says and reads that setting from inside its hooks, so a
  toggle takes effect on the next frame. Switching a tweak off restores the state
  the launcher itself wanted rather than leaving the change applied.
- Restart Launcher row at the end of the section, for the cases live application
  cannot cover. The launcher ends its own process from the inside, which needs no
  permission and exposes no receiver.
- Feature registry: each tweak is a `LauncherFeature`, and a failure in one is
  contained.
- Bubble button on every Overview task card, anchored to the bottom-right of the
  task thumbnail and sized as a Material 3 medium floating action button.
- Overview is put away before a bubble is raised, back onto whatever it covered:
  the app it was opened from is relaunched with `TaskView.launchWithAnimation()`,
  otherwise `RecentsView.startHome(Runnable)` runs.
- Individual hiding of the Screenshot and Select buttons in the Recents action
  row. Buttons are matched by resource id.
- Clear all in the Recents action row.
- Full tablet layout: the launcher's large-screen classification, which decides the
  grid and the taskbar together.
- Taskbar Only: the taskbar without the tablet grid, with the hotseat
  handoff, the icon count and the reveal shape corrected so the transition reads
  as the launcher's own.
- The taskbar is left out of the app's own transition into Overview. The window
  manager reparents that window — the display's navigation bar — under the app
  for the length of a recents animation, which on a phone drew the taskbar
  across the bottom of the shrinking app card until the transition settled.
  Nothing in the animation tells the launcher it happened, so the taskbar is
  hidden for exactly that transition instead. It comes back once the launcher's
  own animation has ended and the window manager has taken the navigation bar
  back — measured 75 ms apart, in that order, which is how long a fully drawn
  taskbar used to sit across the bottom of the settled Overview card. The way
  home keeps its hand-off, where the taskbar icons travel to the hotseat.
- Hide the taskbar app drawer button and its divider while Overview is open,
  with the icons that remain re-centred. The two happen at different moments,
  because they cost different things to watch: the pair is taken out as the
  transition begins, where removing it moves nothing and the taskbar is not on
  screen yet, and the row closes up over its own short animation once the
  launcher has arrived. Re-centring during the morph moved icons that were
  already being animated and read as a jump; waiting for the morph to hide the
  pair as well left the button on screen for the length of it. Both are put back
  after the launcher has left Overview, where neither is on screen. The
  re-centring is needed because the launcher sizes the row by counting children
  rather than visible ones, so a hidden pair kept its slots and left everything
  else two slots right of where it belonged.
- Double tap empty workspace to send Android's power-key event through `su`.
  Only the module app receives root access.
- Search bar opens app search: tapping the home screen search bar opens the app
  drawer with its search box focused, the way earlier Pixel Launcher versions
  did. The bar is a widget, so the tap belongs to the Google app's own
  `RemoteViews` and there is no listener to replace; it is claimed a step
  earlier, at the launcher's widget host. A tap that lands on one of the
  widget's narrower buttons — the logo, the microphone, Lens — is left alone,
  and a press that the launcher has already taken as a long one still picks the
  widget up rather than counting as a tap.
- Blur Wallpaper, switched from **Wallpaper & Style → Home screen**, directly
  under **Layout**. It raises the floor under the depth the launcher's own state
  handler asks for, so the home screen wallpaper is blurred and pushed back with
  the launcher's own blur at half the strength it uses behind the app drawer,
  and a deeper state still only deepens it rather than stacking a second blur.
  The choice is one secure setting, because Wallpaper & Style cannot see this
  module's own provider but can write secure settings; the launcher watches that
  setting, so the switch reaches a running launcher. The row's text is read out
  of this module's APK once and kept, because a module update replaces that file
  and Wallpaper & Style outlives an update — reading it per bind meant the row
  stopped appearing until the app was killed.
- Module app reduced to what Home settings cannot answer — whether a framework
  accepted the module — plus a way straight into Home settings. Settings written
  by earlier builds are carried into the new store once. It is not in the app
  drawer: every setting lives in Home settings or in Wallpaper & Style, so an
  icon would open a screen with nothing to change. The activity stays exported
  and addressable by name.
- Application icon: a launcher grid whose top-right cell has burst into a spark,
  set in a circular badge under a long diagonal shadow. The badge and shadow are
  the Pixel Launcher's idiom so the two sit together on a home screen; the mark
  is original, and Google's "G" is deliberately not reproduced. The mark alone
  serves as the themed-icon layer.
- R8 shrinking for release builds, with the module entry class kept by name.
