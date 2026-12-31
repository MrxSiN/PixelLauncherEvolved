# Hook notes

Everything about the launcher below was read off a Pixel 8 Pro running Android 17
(`CP2A.260805.005`, SDK 37) by pulling
`/system_ext/priv-app/NexusLauncherRelease/NexusLauncherRelease.apk` and dumping it
with `dexdump` and `aapt2`. Re-verify these signatures before targeting a newer
launcher build.

## What Android 17 QPR1 moved

The same read was done again on `CP3A.260905.009` (SDK 37, launcher
`versionCode=907`). Everything else below still holds; these fifteen had
moved, and each is noted again where it appears.

| Was, on `CP2A.260805.005` | Is, on `CP3A.260905.009` |
| --- | --- |
| `OverviewActionsView.updateActionButtonsVisibility()` | inlined into `updateForGroupedTask(boolean)`, which still logs the old name |
| `OverviewActionsView.updateSplitButtonHiddenFlags(int, boolean)` | gone, with `id/action_split`: no build puts a Split button in the row |
| `ActivityAllAppsContainerView.setSearchResults(ArrayList)` | `setSearchResults(ArrayList, boolean scrollToTop)` |
| `com.android.launcher3.qsb.OseWidgetView` | gone: the bar is a plain `LauncherAppWidgetHostView`, recognised through `OseWidgetController.applyTo(LauncherAppWidgetHostView, boolean)` |
| `DeviceProfile.mDeviceProperties` | `DeviceProfile.deviceProperties` |
| `DeviceProfile.mHotseatProfile` | `DeviceProfile.hotseatProfile` |
| `RecentsPagedOrientationHandler.getSplitPositionOptions(DeviceProfile)` | `getSplitPositionOption(DeviceProfile)`, one option rather than a list |
| `com.android.launcher3.DeviceProfile$Builder` | `com.android.launcher3.deviceprofile.DeviceProfileBuilder`, still with `build()` |
| `TaskbarConfiguration(boolean)` | no constructor at all: the shrinker inlined it into `DeviceProperties$Factory.createDeviceProperties`, which writes `isTaskbarPresent` directly |
| `LauncherTaskbarUIController.onLauncherVisibilityChanged(boolean)` | `(boolean isVisible, boolean visibleBehindDesktop, boolean skipAnimation)`, beside a no-argument overload and one returning an `Animator` |
| `Snackbar.getDismissTimeout(ActivityContext)` | gone: inlined into `Snackbar.show(ActivityContext, CharSequence, int, Runnable, Runnable)`, which reads `isLargeScreen` itself to pick the timeout it hands `AccessibilityManager.getRecommendedTimeoutMillis`. `Snackbar$SnackbarDismissTimer` is only the test override. The phone-surface list wraps `show` instead |
| `ModelCallbacks.bindCompleteModelAsync(MutableWorkspaceData, boolean)` builds the workspace | still declared and still called, but its body is `return-void`: the workspace is built by `bindModelWithAsyncInflation(MutableWorkspaceData, boolean, String)`, reached from `Launcher.onCreate`, a configuration change and the repository's `FullRefresh` event |
| `OverviewActionsView.updateForGroupedTask(boolean)` is the last word on the Select button | `NexusOverviewActionsView` shows or hides Select again from a shrinker-named no-argument method each task overlay's `initOverlay` calls, after the recompute |
| The taskbar window's views belong to the main thread | they belong to `Executors.TASKBAR_UI_THREAD`, a `LooperExecutor` whose `handler` runs its own looper; stating visibility or stash state from the main thread starts animations there and throws `CalledFromWrongThreadException` |
| `TaskbarView.getIconLayoutWidth()` counts a `GONE` app drawer button and divider | `getTotalNumberOfIcons()` skips `GONE` children and `onLayout` skips laying them out, so the launcher re-centres by itself; subtracting their slots again slid the taskbar off the left edge |

`OverviewActionsView.HIDDEN_LARGE_SCREEN` is still `32`,
`DeviceProperties.isLargeScreen` still carries that name, and
`id/action_buttons`, `id/action_screenshot`, `id/action_select`,
`string/recents_clear_all`, `drawable/ic_remove_task_option` and
`dimen/overview_actions_button_spacing` are all still there.

## Surviving an update

Every class, method and field is still looked up by the name written in the
sources. `core/Host.java` only steps in after a name misses:

1. `host.map` (in the launcher's device protected data, `ple_host/`) holds the
   answer for this launcher build and module build: the current name, or none.
   A normal start reads this one small file and nothing else.
2. An unanswered miss is matched by `core/HostDex.java` with DexKit against
   `host.db`, the fingerprints recorded from the last build where the name
   resolved (or `ple/<package>.db` shipped in the module, recorded from
   `CP3A.260905.009`). A match needs the same static-ness and types, must score
   at least 0.25 on strings, calls, callers and fields used, and must lead the
   runner-up by 0.1 and 1.5 times; otherwise the lookup stays missing and the
   tweak reports itself unavailable as before.
3. The first start of each new launcher build records fresh fingerprints on a
   background thread (about 0.3 to 0.6 s once) for every class listed in
   `ple/host.syms`, their launcher superclasses and members the sources name.
   Regenerate that list with `python scripts/host-symbols.py` after adding a
   lookup.

A method whose signature changed, or that the shrinker inlined, still cannot be
found this way; that needs a code change, as before.

To check the matcher on a device, create the file `ple_host/selftest` in the
launcher's device protected data and restart the launcher. It pretends every
fingerprinted member and class was renamed, with no drift and with a quarter and
half of each fingerprint dropped, and logs how many it found, got wrong or
missed. On `CP3A.260905.009`: members 400 / 313 / 183 found and classes
93 / 90 / 86 of 95, none wrong at any level.

## The November update (`CP4A.261105.040.A1`, launcher 907, verified November 11, 2026)

The system update kept Pixel Launcher at `versionCode=907` but changed its code. Read from the DEX
of `NexusLauncherRelease.apk` on a Pixel 8 Pro:

- `ItemInfo.minSpanX/minSpanY` are gone. `DbReader.loadAllWorkspaceEntries` puts them in
  `DbEntry.resizeParams` (`dragndrop.ResizeParams`, final `minSpanX/minSpanY`). A model widget
  (`LauncherAppWidgetInfo`) holds none: the launcher reads its provider's,
  `LauncherAppWidgetProviderInfo.minSpanX/Y`, which `fromProviderInfo(Context, AppWidgetProviderInfo)`
  fills through `initSpans`. A live view has `ResizeParams.forView(View)`, and its
  `getAppWidgetInfo()` is that provider already. `MinSpans` reads, per item class: `resizeParams`,
  then the item's own fields (`CP3A`), then the provider, from the view when there is one (no Binder
  on drag), else from `AppWidgetManager` (cold paths only).
- `LauncherAppWidgetHostView` is Kotlin now: `mActivityContext` is `activityContext`,
  `mLongPressHelper` is `longPressHelper`.
- `com.android.launcher3.qsb.OseWidgetController` is gone, and the bar has its own host class again,
  `OseWidgetView`, a subclass of `LauncherAppWidgetHostView`, as on `CP2A`.

The contracts name these first; `CP3A`'s names are the alternatives. Report: 309 of 309, none by
fallback, with no DexKit match needed at start.

**DexKit recorder fix (FORMAT 3).** Re-recording a launcher build wrote its new member names into
each class line, which the matcher reads as names never renamed and skips. A member renamed by that
build (`mActivityContext` to `activityContext`) could then never be matched once the cached answer
was lost. A class line now keeps only the names both builds share, and a `host.db` of an earlier
format is set aside for the shipped one. The self-test counts a renamed member found under its
current name as found. On `CP4A`: members 816 / 659 / 433 found, classes 171 / 163 / 150, none
wrong at any level.

## Two launcher generations (GitHub issue 1, November 3, 2026)

Pixel 11 Pro `CD1A.261005.003` runs Pixel Launcher `versionCode=907`, the same
number as the Pixel 8 Pro's QPR1 launcher, and reported 255 of 282 contracts
(issue 1). The same `versionCode` is not the same launcher. No Pixel 11 Pro or
its firmware was examined; everything below comes from the issue's report,
from this file's `CP2A.260805.005` notes, and from AOSP Launcher3 at tag
`android-17.0.0_r1` (Apache 2.0, commit `c612e6e`, April 2026), read as source.

What the report lists as missing is, almost name for name, what `CP3A` added or
moved after the layout that `CP2A` and `android-17.0.0_r1` share:

| Missing on Pixel 11 Pro | `android-17.0.0_r1` source | `CP2A` (this file) |
| --- | --- | --- |
| `DeviceProfileBuilder.build()` | `DeviceProfile$Builder.build()` | the same |
| `DeviceProperties.isVerticalBarLayout()` | `DeviceProfile.isVerticalBarLayout()` | — |
| `DeviceProfile.workspaceProfile`, `folderProfile` | private `mWorkspaceProfile`, `mFolderProfile` (also `mHotseatProfile`, `mDeviceProperties`) | `mHotseatProfile`, `mDeviceProperties` |
| `parser.DisplayOptionSpec.mapTypeIndex(boolean, boolean)`, `numShownHotseatIcons`, `numAllAppsColumns` | `InvariantDeviceProfile$DisplayOptionSpec`, one made per profile by `DisplayOptionSpec(InvariantDeviceProfile, boolean isTwoPanels, boolean isLandscape)` from `Builder.createDefaultDisplayOptionSpec`, same two `int` fields | — |
| `GridOption.displayOptionSpec`, `DisplayOption.parseWeightedPredefinedDisplayOption` | neither: `GridOption` carries the counts itself, and the weighted pick is private `InvariantDeviceProfile.invDistWeightedInterpolate` inside `initGrid` | — |
| `OverviewActionsView.updateForGroupedTask(boolean)` | `updateForGroupedTask(boolean, boolean)`, which calls private `updateActionButtonsVisibility()` | `updateActionButtonsVisibility()` |
| `OseWidgetController` | Google's, not in AOSP | the bar's own host class `qsb.OseWidgetView` |
| `DeviceProperties$Factory` | `companion object Factory` | `TaskbarConfiguration(boolean)` constructor |
| `ResponsiveCellSpecsProvider$Companion`, `ResponsiveSpecsProvider$Companion` | both companions, `create` `@JvmStatic` on the provider | — |
| `PopupContainer.showComposePopup(int, List)`, `popup.ui.PopupItem`, `StringContainer$ResourceString` | `showComposePopup(List, int)`, other popup model | — |

Two missing classes are companions that `android-17.0.0_r1` declares
(`DeviceProperties$Factory`, the providers' `$Companion`). That fits a shrinker
that folded each companion into its outer class, leaving a `@JvmStatic`
function as a static method of the provider itself. It is a hypothesis: the
fallback asks for exactly `create` (or `createDeviceProperties`), static, with
the arity and answer type of the original, and nothing else.

The report's `✓` lines do not fit `android-17.0.0_r1` everywhere:
`setSearchResults(ArrayList, boolean)` resolved, where that tag has
`(ArrayList)` and `(ArrayList, int)`. So the Pixel 11 Pro launcher is a build
between the two, and no fallback here is taken on trust: each is looked up at
startup, by its exact name, with its types checked.

### What falls back, and how

`feature/layout/DeviceProfiles.kt` holds every device profile lookup. The `CP3A`
name is always tried first (through `Host`, as before); an earlier name only by
exact reflection, never through DexKit matching, and only when its type matches:

- builder: `deviceprofile.DeviceProfileBuilder`, else `DeviceProfile$Builder`;
  `build()` must take nothing and answer `DeviceProfile`.
- profile parts: `deviceProperties`/`hotseatProfile`/`workspaceProfile`/
  `folderProfile`, else the `m`-prefixed field, of the part's own class only.
- vertical bar: `DeviceProperties.isVerticalBarLayout()`, else
  `DeviceProfile.isVerticalBarLayout()`, either answering `boolean`.
- grid spec copy (dock icon count, All apps columns): after
  `mapTypeIndex(boolean, boolean)` answers a copy of its own class, else after
  each `InvariantDeviceProfile$DisplayOptionSpec(InvariantDeviceProfile,
  boolean, boolean)` runs. The constructor is small and called directly, so
  `build()` and the builder's static helpers answering the spec are
  deoptimized first, as `CP2A` needed for `TaskbarConfiguration(boolean)`. The
  field written must be an `int`. The `(DisplayOption, boolean)` constructor
  for a secondary display is never hooked, as `mapTypeIndex` never sees it.
- Taskbar only: `DeviceProperties$Factory.createDeviceProperties`, else a static
  `DeviceProperties.createDeviceProperties` answering `DeviceProperties`, else
  the `CP2A` route through `TaskbarConfiguration(boolean)`.
- Overview action row: `updateForGroupedTask(boolean)`, else
  `updateActionButtonsVisibility()`, never both; neither, and only inflation is
  followed (no fuzzy guess).
- Search bar: `OseWidgetController.applyTo`, else `qsb.OseWidgetView`, only as
  a subclass of `LauncherAppWidgetHostView`.

Each is an alternative on its contract, so the report shows it as `⚠ … Missing
/ Alternative found`, and `LauncherGenerationsTest` reads the contract list
against three fixtures: the Pixel 8 Pro (every primary), the Pixel 11 Pro as
issue 1 reports it (nothing else assumed), and the same with the alternatives
`android-17.0.0_r1` declares.

### What stays unavailable there

- **Grid columns and rows, icon size:** they write into the option
  `parseWeightedPredefinedDisplayOption` answers. The earlier pick is private
  code inside `initGrid`, which also builds every profile; there is no seam that
  is only the pick, and a wrong grid here is a database migration.
- **Full tablet layout:** it keeps the phone grid by giving the stock
  classification during that same pick. Without it the 6x5 tablet grid is picked
  and the loader deletes the rows past it, so the feature now finds the pick
  before hooking anything, and its contract lists it.
- **Widget stacks:** the long-press menu is a different popup model
  (`showComposePopup(List, int)`, no `popup.ui.PopupItem`/`StringContainer`);
  nothing was adapted without seeing the real one.

### Installing without leaving half of a feature

- `HookRecorder.install` nests: a part installed through `FeatureContext.part`
  takes back only its own hooks when it fails, and hands them to the feature's
  when it succeeds. Grid & size's four parts and the dock's icon count install
  this way. The dock's count installs before the grid hooks that raise its
  capacity, and they raise it only when the count installed.
- `LiveLayout.install(context, mode)` is each layout feature's last step. A mode
  whose feature failed is never read as on, whatever its stored switch says, and
  no listener or hook is left on its account.
- `TabletModeFeature` resolves both of its methods before hooking either.
- Overview only's contracts now list every member it installs with (the action
  row's hidden flags, bottom margin and `mDp`/`mTaskSize`, the app chip's
  fields, `LauncherActivityInterface.INSTANCE` and the rest), so it is shown
  unavailable rather than reported compatible and failing (issue 1's
  `Required value was null`). That took the list from 282 to 307 contracts.

Measured on the Pixel 8 Pro (`CP3A.261005.005`, launcher 907, November 3,
2026, release build): 307 / 307 resolved, 0 by fallback, 0 failed; every feature
installed; `updateForGroupedTask` hooked (the primary).

## The bubble entry point

The launcher reaches the shell's bubble controller through its own proxy:

```
com.android.quickstep.SystemUiProxy
  public static final DaggerSingletonObject INSTANCE
  public final void showAppBubble(
      android.content.Intent,
      android.os.UserHandle,
      com.android.wm.shell.shared.bubbles.logging.EntryPoint,
      com.android.wm.shell.shared.bubbles.BubbleBarLocation)
```

`INSTANCE` is a `com.android.launcher3.util.DaggerSingletonObject`, whose
`get(Context)` returns the proxy. `showAppBubble` forwards to
`com.android.wm.shell.bubbles.IBubbles` transaction 14 and swallows
`RemoteException`, so a failed call is silent rather than fatal.

The trailing `BubbleBarLocation` is written with `Parcel.writeTypedObject`, so
`null` is accepted and lets the shell place the bubble itself.

`EntryPoint` is a `Parcelable` enum with `ALL_APPS_ICON_DRAG`,
`ALL_APPS_ICON_MENU`, `HOTSEAT_ICON_MENU`, `LAUNCHER_ICON_MENU`,
`TASKBAR_ICON_DRAG`, and `TASKBAR_ICON_MENU`. There is no Overview constant, so
the bubble feature reports `LAUNCHER_ICON_MENU`; the value only feeds telemetry.

The platform's own path is `com.android.launcher3.popup.SystemShortcut$BubbleShortcut`,
which copies `ItemInfo.getIntent()`, restates the package when the copy has none,
and calls `SystemShortcut$BubbleActivityStarter.showAppBubble(Intent, UserHandle,
EntryPoint)`. The bubble feature performs the same intent preparation.

## Overview task cards

```
com.android.quickstep.views.TaskView extends android.widget.FrameLayout
  public void onFinishInflate()
  public void onLayout(boolean, int, int, int, int)     // calls super.onLayout
  public void setFullscreenProgress(float)
  public void getThumbnailBounds(android.graphics.Rect)
  public Task getFirstTask()
  public List getTaskContainers()
```

Because `onLayout` delegates to `FrameLayout.onLayout`, an injected child is laid
out normally; the module then repositions it against `getThumbnailBounds`, which
is the visible snapshot rectangle rather than the whole card.

`TaskView` already carries a platform overlay button, `R.id.task_dismiss_button`,
laid out with `layout_gravity="top|end"`. The bubble button takes the opposite
corner.

## Putting Overview away

```
com.android.quickstep.views.RecentsView
  public TaskView getRunningTaskView()
  public void startHome()
  public void startHome(java.lang.Runnable)
  public void startHome(boolean, java.lang.Runnable)
  public abstract boolean canStartHomeSafely()

com.android.quickstep.views.TaskView
  public final RunnableList launchWithAnimation()

com.android.launcher3.util.RunnableList
  public final void add(java.lang.Runnable)
```

Both transitions take a completion callback, which is exactly the ordering a
bubble needs: raised while Overview is still up, the bubble ends up behind it.

`getRunningTaskView()` is the card of the task Overview was opened from, and is
null when Overview was opened from home. Relaunching it with
`launchWithAnimation()` returns that app to the foreground, so a bubble raised
from the returned `RunnableList` floats over the session the user was already in
rather than over home.

`RunnableList.add` runs the runnable immediately once the list has been destroyed,
so a callback registered after the launch settles is still invoked rather than
dropped. This is what makes chaining onto `launchWithAnimation()` safe without
any timing assumption.

The concrete recents class differs by surface — `LauncherRecentsView`,
`FallbackRecentsView`, `FallbackActivityRecentsView`, `FallbackWindowRecentsView`
— so the module walks up from the task card and takes the first ancestor that
answers to `getRunningTaskView()` rather than matching a class name.

`canStartHomeSafely()` guards the home path; when it refuses, the bubble is opened
without a transition instead of being dropped.

The task itself:

```
com.android.systemui.shared.recents.model.Task
  public Task.TaskKey key
com.android.systemui.shared.recents.model.Task$TaskKey
  public Intent baseIntent
  public int userId
```

## Borrowed resources

Looked up by name at runtime through `Resources.getIdentifier`, so the button
tracks the launcher's theme instead of shipping duplicates:

| Resource | Use |
|---|---|
| `drawable/ic_bubble_button` | The glyph Android 17 uses for its own bubble shortcut |
| `drawable/circle_dismiss_background` | Ripple over an oval filled with `materialColorPrimary` |
| `color/materialColorOnPrimary` | Glyph tint |
| `string/bubble` | Content description |

Sizing is *not* borrowed. The button follows the Material 3 medium floating
action button metrics — a 56dp container around a 24dp glyph, 12dp from the
thumbnail edge — because it is a primary action on the card, not a corner
affordance like the dismiss button it sits opposite.

A card narrower than four of those gets a button a quarter of its thumbnail's
width, down to the small floating action button's 40dp, chosen on each layout.
Pixel 11 Pro, December 6, 2026: Overview only's grid lays cards out 429px
(143dp) wide, where two 56dp buttons took 80% of the width and overlapped the
card's content; they are now 120px (40dp), one in each corner. The carousel's
884px cards keep 168px (56dp).

Each lookup has a hard-coded fallback, so a renamed resource degrades the styling
rather than breaking the button.

## Gotcha: background padding

`View.setBackground` only overwrites padding when the new drawable reports its
own. `circle_dismiss_background` is a `RippleDrawable` and reports none, so a
widget's default padding survives and squeezes the glyph to a few pixels. The
button therefore sets its padding *after* the background.

## On-device verification

```bash
adb logcat -s PixelLauncherEvolved
```

A healthy launcher start logs the module load, then one line per hook and one per installed feature, for example:

```
Loading in com.google.android.apps.nexuslauncher
Hooked TaskView.onFinishInflate
Hooked TaskView.onLayout
Hooked TaskView.setFullscreenProgress
Installed overview_bubble_button
```

A successful tap logs `Bubble entry point resolved on com.android.quickstep.SystemUiProxy`
followed by `Requested bubble for ComponentInfo{...}`, and the shell answers with
`D Bubbles : BubbleTaskViewListener.onTaskCreated() ... bubble=key_app_bubble:0:<package>`.

## The Overview action row

```
com.android.quickstep.views.OverviewActionsView extends android.widget.FrameLayout
  public void onFinishInflate()
  public void updateForGroupedTask(boolean isGroupedTask)   // CP3A.260905.009
  private void updateActionButtonsVisibility()              // CP2A.260805.005
```

The row is inflated from `res/layout/overview_actions_container.xml` as
`com.google.android.apps.nexuslauncher.overview.NexusOverviewActionsView`. Its
`action_buttons` LinearLayout holds `action_screenshot` and `action_select`;
`CP2A.260805.005` also had `action_split` there, and `CP3A.260905.009` does not.

The launcher recomputes the row whenever the selected task changes, so hiding a
button once at inflation is not enough; the recompute is hooked alongside
`onFinishInflate`. On `CP2A.260805.005` that recompute was the private
`updateActionButtonsVisibility`. `CP3A.260905.009` inlined it into its only
caller, `updateForGroupedTask(boolean)`, which still logs
`updateActionButtonsVisibility() called: showActions = [...]` and is the same
moment. Both names live in one place, `OverviewActionsRow`.

**Clear all is not in that layout.** On this build the row's Clear all button is
added programmatically and carries no resource id, confirmed with
`uiautomator dump`:

```
LinearLayout #action_buttons
  Button #action_select "Select"
  Button "Clear all"          <- no id
```

`com.android.quickstep.views.ClearAllButton` (`id/clear_all`,
`res/layout/overview_clear_all_button.xml`) exists in the launcher but is not
what the row shows, so hooking its `onLayout` hides nothing. Buttons are
therefore matched by resource id where they have one and by the launcher's own
`string/recents_clear_all` where they do not, which keeps the match correct in
every language.

## Leaving apps out of the app drawer (Android 17, verified September 9, 2026)

The launcher already filters the drawer, one predicate per tab:

```
com.android.launcher3.allapps.ActivityAllAppsContainerView$AdapterHolder
  public void setup(android.view.View, java.util.function.Predicate)
    -> AlphabeticalAppsList.mItemFilter = predicate
    -> AlphabeticalAppsList.onAppsUpdated()

com.android.launcher3.allapps.AlphabeticalAppsList
  public List mApps
  public AllAppsStore mAllAppsStore
  public Predicate mItemFilter
  public void onAppsUpdated()
```

`onAppsUpdated` streams `AllAppsStore.mApps` through `mItemFilter`, so wrapping
the predicate handed to `setup` hides an app without replacing what the
launcher was doing with it — the personal and work tabs each pass their own
predicate, and the wrapper ANDs with it. The predicate may be null for a drawer
with nothing to separate, so the wrapper has to stand alone in that case.

The wrapper asks the store on every call rather than closing over an answer,
which means nothing has to be rebuilt for a change to be *correct* — only for
it to be *visible*.

### Gotcha: the filter only runs when the search box is empty

```
if (mSearchResults.isEmpty() && mItemFilter != null) stream = stream.filter(mItemFilter);
```

So an app hidden from the grid is still a search result. The module drops it in
the same `setSearchResults` filter as the hidden groups, matched on an app
result type (`1`) and the package. The three apps in the top row of the results
are three separate adapter items, not one, so dropping one leaves the others.

### Picking the apps in the drawer itself

A list of names is a poor way to choose apps, so the choosing happens where the
icons are. Home settings starts it and the launcher finishes it; both are the
same process, so a plain object carries the state between them.

```
com.android.launcher3.BubbleTextView            // extends TextView
  public void onDraw(android.graphics.Canvas)
  public void getIconBounds(android.graphics.Rect)

android.view.View
  public boolean performClick()

com.android.launcher3.uioverrides.QuickstepLauncher
  public void onStateSetEnd(com.android.launcher3.statemanager.BaseState)

com.android.launcher3.Launcher
  public BaseDragLayer getDragLayer()

com.android.launcher3.statemanager.StateManager
  public void goToState(com.android.launcher3.statemanager.BaseState)
```

- **The tick is drawn by the icon**, in `onDraw`, against `getIconBounds`. The
  drawer recycles its views, so anything hung on a particular view — a badge
  child, a foreground drawable — is handed to a different app on the next
  scroll. Drawing from the view's own item is the only thing that cannot drift.
- **The tap is taken at `performClick`**, which is where a view decides to act
  on being clicked. Returning true there means the launcher's own listener is
  never reached, so it never has to be found or replaced. It is a framework
  method, so it does not move; the guard is that only a `BubbleTextView` whose
  tag is an `AppInfo` answers, which is also what keeps the home screen behind
  the drawer out of it — a workspace icon carries a `WorkspaceItemInfo`.
- **Leaving is a state change.** `onStateSetEnd` says what the launcher settled
  into; anything that is not `ALL_APPS`, after `ALL_APPS` has been reached at
  least once, is a person changing their mind. The first settle has to be seen
  or the one that opens the drawer reads as the one that closed it.

While the choosing lasts the hide filter passes everything, or an app already
hidden could never be recovered. Both entering and leaving therefore rebuild the
list.

### Gotcha: the drag layer rebuilds layout parameters

`BaseDragLayer` accepts only its own `LayoutParams`, and builds them from
another kind by copying width and height — `FrameLayout.LayoutParams(ViewGroup.LayoutParams)`
does not carry gravity across. A confirm button added with
`gravity = BOTTOM|END` therefore lands in the top-left corner. Setting gravity
and margins on the parameters the view *ends up with*, after `addView`, is what
places it.

### Making a change appear

The launcher rebuilds the drawer when the installed apps change and not
otherwise, so a change made in Home settings would sit unseen. `AllAppsStore`
carries the launcher's own way to ask:

```
com.android.launcher3.allapps.AllAppsStore
  public void notifyUpdate()
  public void addUpdateListener(AllAppsStore$OnUpdateListener)
```

The store is reached from the `AlphabeticalAppsList` captured in the `setup`
hook, and `notifyUpdate()` is called from `Launcher.onResume` when the stored
set differs from the one the drawer was last built for — which is the moment a
person returns from having changed it. `getAppsStore()` exists too, but only on
a Dagger component interface, so the field is the shorter route.

Apps are stored by package name. `ItemInfo.getTargetPackage()` is what the
predicate reads, and a package present in both a personal and a work profile is
the same app to the person hiding it.

## The app drawer's search results (Android 17, verified September 8, 2026)

The results are assembled from two sources and merged before anything is drawn,
so filtering them at either source misses the other:

- **The platform's search service.** `com.google.android.apps.nexuslauncher.allapps.n4`
  builds an `android.app.search.SearchContext` with a corpus bitmask and calls
  `SearchSession.query(Query, Executor, Consumer<List<SearchTarget>>)`, which
  streams several batches per keystroke. This carries apps, shortcuts, Settings
  slices, tips, the Play Store group and the Search in Apps group.
- **The Google app.** Web suggestions come over its own binder channel, from
  `com.google.android.apps.search.googleapp.search.suggest.plugins.onesearch.server.OneSearchSuggestService`,
  and the launcher turns those into `SearchTarget`s itself. They never pass
  through `SearchSession.query`.

Both converge on one call, which is what the module hooks:

```
com.android.launcher3.allapps.ActivityAllAppsContainerView
  // CP3A.260905.009
  public void setSearchResults(
      java.util.ArrayList<BaseAllAppsAdapter.AdapterItem>, boolean scrollToTop)
  // CP2A.260805.005
  public void setSearchResults(java.util.ArrayList<BaseAllAppsAdapter.AdapterItem>)
```

The second argument says whether the list is scrolled back to the top, which is
the launcher's call: the filter hands it back untouched.

It is reached from `com.google.android.apps.nexuslauncher.allapps.UniversalSearchInputView`,
which implements `com.android.launcher3.search.SearchCallback`; the two-argument
`onSearchResult` delegates to the three-argument one, whose `int` is a reason
code rather than a count, so the list may be shortened freely.

The items are `AdapterItem` subclasses. The one carrying a search target is
renamed by the shrinker, but its field is the only one on that class whose type
is `android.app.search.SearchTarget`, so the module finds it by type and caches
the answer per item class. An item with no such field — the launcher's own rows
— is never a candidate for hiding.

### Which result is which

Read off a device with `adb shell setprop log.tag.SearchTargetUtil VERBOSE`,
which turns on the launcher's own `SearchTargetUtil` dump of every batch:

| Group | Heading | Rows |
|---|---|---|
| Web Search | `resultType=131072`, `text_header_row` | `resultType=131072` |
| Play Store | `resultType=8388608`, `text_header_row`, `com.android.vending` | `resultType=256` |
| Search in Apps | `resultType=262144`, `text_header_row`, no package | `resultType=512` |

`resultType` is a bit set. `1 << 17` is a web suggestion, `1 << 8` a Play Store
listing, `1 << 9` an offer to run the query inside one app, `1 << 18` a result
that fulfils nothing itself, and `1 << 23` the heading above one app's group.
Apps are `1`, shortcuts `2`, Settings slices `16`, tips `8192`.

Two of those need more than the bit:

- **Play Store's heading** carries `1 << 23`, the same as the YouTube and
  Settings headings, so the package is what separates it. The **Search on Play
  Store** row in Search in Apps also carries that package, but is `1 << 9` and
  not a heading, so hiding one group never empties the other.
- **Search in Apps' heading** carries `1 << 18` — but so does every blank
  separator, `empty_divider`. Only `text_header_row` is the heading.

Separators are left alone. The launcher already emits consecutive ones, so one
left behind by a removed group reads as spacing rather than as a stray line.

### Opening a Web Search result somewhere else

The launcher answers a tapped web suggestion with an intent it builds nowhere
else:

```
com.google.android.apps.nexuslauncher.allapps.c
  public final void a(byte[], String, String, android.view.View, boolean)
      new Intent("com.google.android.PIXEL_SEARCH")
          .setPackage("com.google.android.googlequicksearchbox")
          .putExtra("onesearch_request_type", …)
          .putExtra("onesearch_request", byte[])
```

so that action is what identifies the tap. It reaches the system through

```
com.android.launcher3.uioverrides.QuickstepLauncher
  public RunnableList startActivitySafely(View, Intent, ItemInfo)
```

which is where the module swaps the intent. Three declarations of that method
exist — `ActivityContext`, `Launcher`, `QuickstepLauncher` — and the launcher
activity is a `QuickstepLauncher`, so the most derived one is the one to hook.

The call is also the only place the query is still readable. `onesearch_request`
is a protobuf meant for the Google app, but `ItemInfo.title` on the same call is
the suggestion's own words, which is what a person tapped: typing *weather* and
tapping *weather tomorrow* has to search for the second.

Pressing enter in the search box takes the same path, with the title of the
suggestion the launcher would have opened, so it follows the choice too.

`SearchActionItemInfo.onItemClicked` is **not** this path. It is unobfuscated and
looks like the click handler, but a web suggestion's row carries an `ItemInfo`
tag already, which skips the factory that method belongs to; hooking it catches
no web result.

The replacement is a **link**, `ACTION_VIEW` on
`https://www.google.com/search?q=…`, not `ACTION_WEB_SEARCH` with
`SearchManager.QUERY`. An app handed a query may do what it likes with it:
Chrome answers `ACTION_WEB_SEARCH` by opening its own search box with the words
filled in, so a tap that should have reached the results asks to be tapped
again. A link is opened once by every app that takes links.

### Gotcha: enumerating browsers needs both halves

```
Intent(ACTION_VIEW, Uri.parse("http:")).addCategory(CATEGORY_BROWSABLE)
packageManager.queryIntentActivities(probe, PackageManager.MATCH_ALL)
```

Neither half is optional, and the launcher's `QUERY_ALL_PACKAGES` does not
substitute for either:

| Asked as | Answer on the verification device |
|---|---|
| `https://www.google.com/search?q=…`, flags `0` | LinkSheet only |
| `http:`, flags `0` | LinkSheet only |
| `http:`, `MATCH_ALL` | AdGuard, Chrome, LinkSheet, MiChat |

A real address resolves to whoever verified that address rather than to the
browsers, which is Android 12's web-link behaviour; and the ordinary answer is
narrowed to the app already holding the browser role. `MATCH_ALL` is documented
as "if the platform is doing any filtering of the results, the filtering will
not happen", which is exactly the narrowing to undo.

The Google app is filtered out of the list because it is already the first
choice — the one that means leaving the launcher alone.

What is stored is a package name, not a component: which screen of an app opens
a link is the app's business and moves between versions, so it is resolved
again on every tap. That resolution is also the check that the app is still
there; an app uninstalled after it was chosen leaves the launcher's own answer
working.

### Gotcha: the launcher has its own Web search switch

Home settings → **Search settings** has one, stored as `pref_allowWebResult` in
`com.android.launcher3.prefs`, which clears `1 << 17` from the corpus mask at
session creation. It is not what this module uses: it needs a launcher restart
to take effect, it is one of three groups rather than all three, and driving it
would make the same choice readable in two places that could disagree.

## Where the settings live

They live in the launcher's own data directory, in
`shared_prefs/pixel_launcher_evolved.xml`, and both the screen that writes them
and the features that read them are the launcher process.

That is forced by the settings screen having moved into the launcher's Home
settings. The framework's own store is the obvious place to put shared settings,
but it is read-only on the hooked side:

```
io.github.libxposed.api.XposedInterface
  SharedPreferences getRemotePreferences(String group)      // hooked process, read-only
```

so a switch drawn inside the launcher has nothing it could write to there. A
file the launcher owns has no such problem, is visible to a preference change
listener in the same process immediately, and needs no bridge at all.

The framework's store is still read once, to carry across the settings earlier
versions wrote to it. The marker for that is written whether or not anything was
copied, so a later change made in Home settings is never overwritten by a stale
value the old store still holds.

### Gotcha: the module is loaded before the process has a Context

`onPackageLoaded` runs as the launcher's class loader is created, which is inside
`handleBindApplication` and before the `Application` exists. There is no
`Context` to open a preference file with, and `ActivityThread.getApplication()`
is still null.

Installation therefore intercepts:

```
com.android.launcher3.LauncherApplication extends android.app.Application
  public void onCreate()
```

which is hooked because it is actually declared, so the hook cannot be missed by
a subclass that forgets to call `super`. `Application.onCreate` is the fallback.
Android has attached the base context before this call. The registry installs
before `chain.proceed()`, so launcher startup code cannot build a device profile
before the layout hooks exist.

### The framework service, in the module's own app

```
io.github.libxposed.service.XposedService
  String getFrameworkName()
  long getFrameworkVersionCode()

io.github.libxposed.service.XposedServiceHelper
  static void registerListener(OnServiceListener listener)
```

The framework hands its binder to the app through the `XposedProvider` content
provider contributed by the service AAR, which runs before
`Application.onCreate`. `XposedServiceHelper` caches the binder until a listener
registers, so registering from `Application.onCreate` is safe and cannot miss it.

A framework that is not installed simply never answers. The app therefore waits a
short grace period and then reports the module as inactive rather than waiting
forever. That report is all the app does now; the tweaks themselves are in Home
settings.

## Home settings (Android 17, verified September 7, 2026)

```
com.android.launcher3.settings.SettingsActivity            // exported, no android:process
  intent-filter: android.intent.action.APPLICATION_PREFERENCES

com.android.launcher3.settings.SettingsActivity$LauncherSettingsFragment
    extends androidx.preference.PreferenceFragmentCompat
  protected void onCreatePreferences(Bundle, String)
  public PreferenceScreen getPreferenceScreen()
```

`res/xml/launcher_preferences.xml` ends with

```xml
<SwitchPreference android:key="pref_fixed_landscape_mode" … />
```

as the last child of the root `PreferenceScreen`, so a category appended after
`onCreatePreferences` returns lands directly under **Landscape mode**.
`PreferenceGroup.addPreference` gives a preference the next order when it has
none, which is what makes appending enough.

`onCreatePreferences` is also where the fragment walks its own screen and drops
preferences its `initPreference` refuses. Hooking after it means the added
section is never a candidate for that.

The activity carries no `android:process`, so the screen and the hooks share one
process and one preference file.

### Gotcha: androidx.preference is shrunk

The launcher ships an R8-processed copy. Class names survive, because the
preference XML names them, but the API does not:

| Wanted | State in this build |
|---|---|
| `Preference(Context)` | gone; `(Context, AttributeSet)` and `(Context, AttributeSet, int, int)` remain |
| `setPersistent(boolean)` | gone; field `mPersistent` remains |
| `setOnPreferenceChangeListener` | gone; field `mOnChangeListener` remains |
| `setOnPreferenceClickListener` | gone; field `mOnClickListener` remains |
| `setEnabled`, `setSelectable`, `setIconSpaceReserved` | gone; fields remain |
| `setTitle`, `setSummary`, `setKey`, `setOrder` | present |
| `PreferenceGroup.addPreference`, `TwoStatePreference.setChecked` | present |

The listener interfaces are renamed *and* reshaped — R8 dropped the arguments
the launcher never read:

```
Preference.mOnChangeListener : u4.u   boolean onPreferenceChange(Object)
Preference.mOnClickListener  : u4.v   void    onPreferenceClick(Preference)
```

So the module reads those interface types off the fields rather than naming
them, and implements them with a `java.lang.reflect.Proxy` that answers by
elimination rather than by method name. A change listener that answers `false`
vetoes the change, so a boolean answer is always `true`.

The click path is intact and both fields are consulted:

```java
void performClick(View v) {
    if (!isEnabled() || !mSelectable) return;
    onClick();                                     // TwoStatePreference toggles here
    if (mOnClickListener != null) { mOnClickListener.onPreferenceClick(this); return; }
    …preferenceManager.h.onPreferenceTreeClick(this)…
}

boolean callChangeListener(Object v) {
    return mOnChangeListener == null || mOnChangeListener.onPreferenceChange(v);
}
```

Rows are built with the two-argument constructor and a null `AttributeSet`, so
the style still comes from the theme and an added row looks like the launcher's
own. They are built non-persistent, because otherwise a switch would also write
its value into `com.android.launcher3.prefs`, where nothing reads it. With
`mPersistent` false and no default value, `dispatchSetInitialValue` does nothing,
so the `setChecked` made before the row is added survives being attached.

### Reading the module's own strings from inside the launcher

```
PackageManager.getResourcesForApplication(ApplicationInfo)   // public API
XposedInterface.getModuleApplicationInfo()
```

The `ApplicationInfo` overload builds resources from `sourceDir` and does not
perform a package-visibility lookup, so the launcher can read this module's
`strings.xml` without the launcher declaring a `<queries>` entry. Titles and
summaries therefore stay in one place instead of being duplicated as constants.

## The task menu

```
com.android.quickstep.views.TaskMenuView extends com.android.launcher3.AbstractFloatingView
  private final void addMenuOptions()
  private final void populateAndLayoutMenu()
  private com.android.quickstep.views.RecentsViewContainer recentsViewContainer

com.android.quickstep.views.RecentsViewContainer
  public View getOverviewPanel()

com.android.quickstep.views.RecentsView
  private void dismissAllTasks(android.view.View)

com.android.launcher3.AbstractFloatingView
  public final void close(boolean)
```

`addMenuOptions()` walks `TaskOverlayFactory.getEnabledShortcuts` and calls
`addMenuOption` per entry, so hooking it after gives a menu the launcher has
finished populating. The row layout is `res/layout/task_view_menu_option.xml`:
a `View` with id `icon`, whose *background* carries the glyph, and a `TextView`
with id `text`. They live in `id/menu_option_layout` from `res/layout/task_menu.xml`.

The menu is a floating view rather than a child of the task list, so the recents
view is reached through `recentsViewContainer.getOverviewPanel()`.

`dismissAllTasks` is private and declared on `RecentsView` while the instance is
a `LauncherRecentsView`, so neither `getMethod` nor a single `getDeclaredMethod`
finds it — the lookup has to walk the hierarchy.

The launcher's own menu already has a **Clear** entry, which dismisses that one
task. The added entry is Clear all, and takes the launcher's own
`string/recents_clear_all` so the two read distinctly.

## Applying settings without restarting the launcher

A write and every read of it are in the same process, so `apply()` is enough: a
feature that reads its setting from inside a hook sees the new value on its next
invocation, and Overview lays out again constantly.

One consequence shapes the code:

- **A live feature must restore, not just apply.** Hiding a view on every
  recompute is easy; putting it back when the tweak is switched off means
  remembering the visibility the launcher itself wanted, because the launcher
  hides some of those views on its own.

The launcher process cannot be ended from outside without a privileged
permission, so the restart is the launcher ending itself: the Restart launcher
row calls `Process.killProcess(Process.myPid())`, and Android brings the home app
straight back. Verified on device — the settings screen dies with the process and
the module reloads into the new one within half a second.

## Gotcha: private methods reached by direct calls

`addMenuOptions` is called with `invoke-direct` from `populateAndLayoutMenu`,
which ART may inline. That did not stop the hook here, but if a hook on a small
private method never fires, `XposedInterface.deoptimize` on its *caller* is the
remedy.

## Tablet mode (Android 17, verified September 7, 2026)

The installed launcher uses a shared classifier:

```
com.android.launcher3.display.LauncherDisplayInfo
  public final boolean isLargeScreen(com.android.launcher3.util.WindowBounds)
```

DEX inspection confirms that `DeviceProfile.Builder`, `InvariantDeviceProfile`,
and taskbar code call this method before deriving their dimensions. The module
returns true only when tablet mode was enabled at process startup. It does not
rewrite display density, dimensions, global Configuration, or profile fields.
The registry skips the hook when disabled; both transitions require a restart.
A missing class or signature is contained by the registry's installation guard.

ADB verification on Pixel 8 Pro with Vector build 3080:

- Before: `isTablet:false`, `isPhone:true`, `isTaskbarPresent:false`.
- Enabled and restarted: `isTablet:true`, `isPhone:false`, `isTaskbarPresent:true`.
- Settings survive reopening the app; Overview opens without a launcher crash.
- Disabled and restarted: stock phone classification restored.

This selects tablet layout on the existing physical display; it does not turn
phone System UI into a tablet system. Widgets and labels may become cramped.

## Tablet taskbar only (Android 17, verified September 7, 2026)

The taskbar and the tablet grid are decided together, in one expression inside
`DeviceProfile$Builder.build()`:

```
isTaskbarPresent = LauncherDisplayInfo.isLargeScreen(windowBounds)
                   && WindowManagerProxy.isTaskbarDrawnInProcess()
```

There is a single `isLargeScreen` call, and its result is both the grid's
classification and the taskbar's, so the two cannot be separated there. They
separate one step later: the answer is stored as the only field of

```
com.android.launcher3.deviceprofile.TaskbarConfiguration
  public final boolean isTaskbarPresent
```

which this build reaches by direct field access rather than through a getter.
Setting that field to `true` gives a taskbar while `isLargeScreen`, and
therefore the grid, the app drawer and Recents, stays on phone measurements.

On `CP3A.260905.009` the configuration is reached through the properties the
factory has just answered:

```
com.android.launcher3.deviceprofile.DeviceProperties
  public TaskbarConfiguration taskbarConfiguration
com.android.launcher3.deviceprofile.DeviceProperties$Factory
  public static DeviceProperties createDeviceProperties(
      boolean, WindowBounds, DeviceConfiguration, boolean)
```

`DeviceProfileBuilder.build()` calls the factory and only then reads
`taskbarConfiguration` back out of it to derive the taskbar profile, so a hook
on the factory's return lands between the two.

`DeviceProfile` on this build composes small profile objects —
`DeviceProperties`, `HotseatProfile`, `TaskbarProfile`, `WorkspaceProfile` —
and each is derived from that one boolean:

```
TaskbarProfile$Factory.createTaskbarProfile(Resources, isTransient, isPresent, spec)
```

returns every dimension zeroed when `isPresent` is false, so nothing else has
to be forged.

### Gotcha: one process, one profile

An earlier attempt gave the taskbar window a large-screen profile of its own and
left the launcher on its phone profile. Both windows then drew, but the
launcher's profile reported `taskbarHeight: 0`, `taskbarIconSize: 0` and
`taskbarBottomMargin: 0`, and hotseat alignment reads those numbers from the
launcher's profile rather than the taskbar's. The icons animated towards zero
and the taskbar row landed off the bottom of the screen.
`LauncherTaskbarUIController.onStashedInAppChanged` then rebuilt `TaskbarProfile`
on the launcher's profile, which is how a stray `isTaskbarPresentInApps:true`
appeared on a profile that reported no taskbar at all.

Two profiles in one process is the bug. The rewrite applies to every profile the
process builds.

### Gotcha: an inlined constructor

On `CP2A.260805.005`, `TaskbarConfiguration.<init>` is one field assignment
reached by `invoke-direct`, which ART is free to inline; its caller,
`DeviceProfile$Builder.build()`, was deoptimized before the hook was placed.

`CP3A.260905.009` takes that further: the class has no `<init>` in the dex at
all. The shrinker inlined it into `DeviceProperties$Factory`, which does
`new-instance`, `Object.<init>` and the field write itself. There is nothing
left to hook, which is why the field is now written on the factory's answer and
the deoptimization is gone with the hook that needed it.

### Where the search bar ends up

`DeviceProfile.getQsbOffsetY()` places the search bar from the same boolean:

```java
if (isQsbInline)      return getHotseatBarBottomPadding() - (qsbHeight - cellHeightPx) / 2;
if (isTaskbarPresent) return barSizePx - qsbHeight + qsbShadowHeight;  // top of the hotseat bar
                      return barBottomSpacePx - qsbShadowHeight;       // below the icons
```

So switching the taskbar on moves the search bar above the hotseat icons, which
is where tablet mode puts it too. Measured on a Pixel 8 Pro:

| | stock phone | tablet mode | taskbar only |
|---|---|---|---|
| `isTablet` | false | true | false |
| `numShownHotseatIcons` | 4 | 6 | 4 |
| `isTaskbarPresent` | false | true | true |
| `taskbarHeight` | 0 | 229px | 229px |
| `taskbarIconSize` | 0 | 171px | 171px |
| Search bar within the hotseat | 252–441 | 0–189 | 0–189 |

Tablet mode changes the grid from 4x6 to 6x5, and `ModelDbController` logs
`Cannot migrate from source ... to destination` when the workspace cannot be
carried across. Taskbar only keeps the phone grid and never triggers that
migration.

### Gotcha: there are two device profiles, and they disagree

The launcher process builds one `DeviceProfile` for the launcher window and
another for the taskbar's own window. The app-to-home morph reads from both:

```
com.android.launcher3.taskbar.TaskbarLauncherStateController
  private void onIconAlignmentRatioChanged()
    // X and scale targets come from the launcher's profile
    taskbarViewController.animateChildViews(view, anim, launcherDp, taskbarDp, …)
    // Y comes from the taskbar window's profile
    setFloat(taskbarIconTranslationYForHome,
             -taskbarActivityContext.mDeviceProfile.getTaskbarOffsetY(), interpolator)
```

The taskbar window is only a few hundred pixels tall, and the responsive grid
sizes that profile's workspace icons for the window rather than for the screen,
so the two profiles do not agree on a phone grid:

| | taskbar window profile | launcher profile |
|---|---|---|
| `mWorkspaceProfile.iconSizePx` | 171px | 198px |
| `getHotseatBarBottomPadding()` | 118px | 132px |
| `getTaskbarOffsetY()` | **107px** | **129px** |

`getTaskbarOffsetY()` is, for a transient taskbar,

```java
getHotseatBarBottomPadding()
    + min((hotseat.cellHeightPx - workspace.iconSizePx) / 2,
          workspace.gridVisualizationPaddingY)
    - (taskbar.height - workspace.iconSizePx) / 2
```

so the 27px difference in icon size propagates into a 22px difference in the
offset. The icons therefore settle 22px below the hotseat row and step onto it
when the morph hands over. On a tablet both profiles agree and there is no step.

Answering `getTaskbarOffsetY()` with the launcher's profile removes it. The
launcher's profile is captured from `TaskbarLauncherStateController.getDeviceProfile()`,
which returns `LauncherUiState.deviceProfileRef`.

Measured on a Pixel 8 Pro with `animator_duration_scale` at 20, sampling the
bottom edge of the hotseat icon row through the transition:

| | last animated frames | after handoff | step |
|---|---|---|---|
| Stock offset | 2860px | 2837px | 23px |
| Cell-slack term only | 2852px | 2837px | 15px |
| Launcher's profile | 2837px | 2837px | **0** |

`animator_duration_scale` and `transition_animation_scale` are the only way to
see this over adb; both are set back to 1 afterwards.

Two other explanations were measured and ruled out first. The `FINAL_FRAME`
branch of that interpolator is not taken — `isHotseatIconOnTopWhenAligned()`
logs `true` throughout — and the offset is not being read from a stale profile,
because both profiles are live and each is internally consistent.

The override applies to every `getTaskbarOffsetY()` call made on a profile that
is not the launcher's, which also covers
`NavbarButtonsViewController.addVisibleButtonsRegion`. That matters only in
three-button navigation, which this has not been checked against.
`com.android.launcher3.views.Snackbar` asks the launcher's own profile and is
unaffected.

### Gotcha: the taskbar mirrors fewer icons than the hotseat holds

```
com.android.launcher3.taskbar.TaskbarView
  private int calculateMaxNumIcons()
  private int mIconTouchSize
  private int mItemMarginLeftRight
```

`calculateMaxNumIcons()` divides the taskbar window's width by a slot of
`mIconTouchSize + 2 * mItemMarginLeftRight` and adds the views the taskbar
always carries itself. Logged on this device it answers **5** for a slot of
`171 + 2 * 29 = 229px`, and the taskbar then shows **three** app icons — the
other two slots are the all apps button and the divider. That is where the
constant 2 comes from; it is read off the measurement, not assumed.

A phone hotseat holds four icons and a tablet's holds six, so on either the
taskbar mirrors fewer icons than the hotseat has, and the leftovers have
nothing to morph out of. They appear fully drawn in the frame the transition
ends. Raising the limit to `numShownIcons + 2` gives every hotseat icon a
counterpart; the stock answer stays the floor, so the hook only ever adds
capacity.

Verified by sampling the app-to-home transition at `animator_duration_scale`
20: before, the icon row carried three icons until the last frame and then
four; after, all four leave the stashed handle together and travel to their
hotseat positions.

**Not verified:** the taskbar as it appears *inside* an app, where the all apps
button, the divider and recents share those slots. `input motionevent` and
`input swipe` do not carry enough velocity through the gesture handler to
unstash a transient taskbar, so this could not be reached over adb. Six slots
of 229px come to 1374px against a 1344px screen, so the in-app taskbar is worth
a look by hand for cramped or clipped icons.

### Gotcha: icons are revealed by splitting open across the middle

```
com.android.launcher3.taskbar.TaskbarViewController
  private int mStashedHandleHeight
  void animateIconsForReveal(ViewGroup, AnimatorSet, AnimatorSet, boolean,
                             int, long, android.graphics.Rect, boolean)
```

`TaskbarStashController.createAnimToIsStashed` passes
`StashedHandleViewController.mStashedHandleBounds` as that `Rect`, and each icon
is revealed through a clip that starts as a band across its middle:

```java
Rect iconRect = new Rect(0, 0, child.getWidth(), child.getHeight());
int centerY = iconRect.centerY();
int half    = mStashedHandleHeight / 2;
int top     = centerY - half;
int bottom  = centerY + half;
```

The band is 96px against an icon of `mIconTouchSize` 171px, so a little over
half the icon is shown and the rest opens outwards. On a tablet the icons
hardly move while that happens; on a phone hotseat they are also crossing a
third of the screen and growing, and the split is what the eye follows.

Setting the band to the icon's own height for the duration of that call starts
the reveal at full height, so icons emerge sideways out of the pill instead of
splitting. `TaskbarViewController.mStashedHandleHeight` is written once in
`TaskbarActivityContext.<init>` and read only by this animation, and the
identically named field on `StashedHandleViewController` — which outlines the
pill in `getOutline` — is a different field and is left alone. The value is
restored after the call rather than overwritten.

The same animation builds both directions. Sampled at
`animator_duration_scale` 20, app-to-home now shows whole icons from the first
frame they are visible, and home-to-app is unchanged.

## Tablet Overview only (Android 17, verified September 12, 2026)

Recents is a grid on a large screen and a single row of cards on a phone, and
every part of the launcher decides which from one field:

```
com.android.launcher3.deviceprofile.DeviceProperties
  public final boolean isLargeScreen
```

reached by direct field access, never through a getter. The state answers from
it:

```java
// com.android.launcher3.uioverrides.states.OverviewState
public boolean displayOverviewTasksAsGrid(DeviceProfile dp) {
    return dp.deviceProperties.isLargeScreen;
}
// com.android.quickstep.views.RecentsView
public boolean showAsGrid() {
    return mOverviewGridEnabled
        || (mCurrentGestureEndTarget != null
            && stateFromGestureEndTarget(mCurrentGestureEndTarget)
                   .displayOverviewTasksAsGrid(getDeviceProfile()));
}
```

and so does everything that lays a card out — `BaseContainerInterface`'s
`calculateTaskSize`, `calculateGridSize`, `calculateModalTaskSize` and
`getTaskDimension`, `TaskView.isGridTask`, `updateTaskSize` and `updatePivots`,
a dozen methods of `RecentsView`, `TaskViewSimulator`, and — on
`CP2A.260805.005` only — `OverviewActionsView.updateForIsTablet`.

### Why the field can be rewritten after the profile is built

The same field is what the workspace, the app drawer, the hotseat and the
taskbar are measured from — but they are measured **once**, inside
`DeviceProfile$Builder.build()`, which reads
`LauncherDisplayInfo.isLargeScreen(WindowBounds)` for itself and derives
`WorkspaceProfile`, `AllAppsProfile`, `HotseatProfile` and `TaskbarProfile`
before it returns. Recents reads the stored field again on every layout.

So rewriting `DeviceProfile.deviceProperties.isLargeScreen` to true **after**
`build()` has returned reaches Recents and nothing that was already sized. That
is what separates this from tablet mode, which changes the `isLargeScreen` call
itself and therefore changes the grid with it, and from taskbar only, which
rewrites `TaskbarConfiguration` instead.

The rewrite applies to every profile the process builds, for the reason given
under *one process, one profile* above.

### Gotcha: the grid dimensions are zero on a phone

Grid Overview is not only a different arrangement; it has its own dimensions,
and they live in `OverviewProfile`:

```
com.android.launcher3.deviceprofile.OverviewProfile
  public OverviewProfile(int taskMarginPx, int taskIconSizePx,
      int taskIconDrawableSizePx, int taskIconDrawableSizeGridPx,
      int actionsHeight, int actionsTopMarginPx, int pageSpacing,
      int rowSpacing, int gridSideMargin)
```

constructed only in `DeviceProfile$Builder.build()`, from nine dimension
resources read through a `createConfigurationContext` whose
`smallestScreenWidthDp` is computed from the window bounds. Five of the nine are
qualified, and the three the grid is made of resolve to **nothing** below
`sw600dp`:

| Resource | Field | phone | `sw600dp` | `sw720dp` |
|---|---|---|---|---|
| `overview_grid_side_margin` | `gridSideMargin` | **0dp** | 64dp | — |
| `overview_grid_row_spacing` | `rowSpacing` | **0dp** | 28dp | 36dp |
| `task_thumbnail_icon_drawable_size_grid` | `taskIconDrawableSizeGridPx` | **0dp** | 44dp | — |
| `overview_page_spacing` | `pageSpacing` | 16dp | 36dp | 44dp |
| `overview_task_margin` | `taskMarginPx` | 16dp | 12dp | 16dp |

A grid laid out on the phone's numbers therefore has no space between its rows,
no margin to sit inside and no icon on a card, and the previews are drawn at the
size a single row of full-height cards is measured for. Reading the same nine
against a `smallestScreenWidthDp` of **600** — `#4416` in
`LauncherDisplayInfo.isLargeScreen`, which is 600.0f — and writing them back
over the built `OverviewProfile` is what sizes the previews for the grid.

Only that one value is overridden; density and orientation stay as the launcher
is running, so a dimension with a `land` answer — `overview_actions_top_margin`
— still resolves to it.

### The launcher's own surfaces read the same field

Outside `com.android.quickstep` and Overview's own states, these read
`isLargeScreen` while the launcher runs, and none of them is Recents:

```
com.android.launcher3.Launcher.initDeviceProfile(InvariantDeviceProfile)
com.android.launcher3.DropTargetBar.setInsets(Rect)
com.android.launcher3.Workspace.isSignificantMove(float, int)
com.android.launcher3.QuickstepTransitionManager.getLauncherContentAnimator(int, boolean, boolean)
com.android.launcher3.allapps.ActivityAllAppsContainerView.setInsets(Rect)
com.android.launcher3.model.data.AppPairInfo.isLaunchable(Context)
com.android.launcher3.states.RotationHelper.onDeviceProfileChanged(DeviceProfile)
com.android.launcher3.touch.AbstractStateChangeTouchController.onDragEnd(float)
com.android.launcher3.uioverrides.QuickstepLauncher.getSupportedShortcuts(ItemInfo)
com.android.launcher3.views.AbstractSlideInView.onDragEnd(float)
com.android.launcher3.views.Snackbar.show(ActivityContext, CharSequence, int, Runnable, Runnable)   // CP3A; getDismissTimeout(ActivityContext) on CP2A
com.android.launcher3.widget.LauncherAppWidgetProviderInfo.initSpans(Context, InvariantDeviceProfile)
```

Two of them are why the field cannot simply be left true:
`ActivityAllAppsContainerView.setInsets` zeroes the drawer's left and right
margins on a large screen, and `RotationHelper.onDeviceProfileChanged` sets
`mIgnoreAutoRotateSettings` from it, which would let the home screen rotate
freely. Each is given the phone's answer back for the length of its own call.

### The Overview action row is four separate decisions

A tablet has no Screenshot, Select or Clear all under Overview — it offers those
from the task menu — and the launcher acts on that in four places, none of which
is the state or the alphas:

```
com.android.quickstep.views.RecentsView.setInsets(Rect)
    mActionsView.updateHiddenFlags(HIDDEN_LARGE_SCREEN /* 32 */, isLargeScreen);
com.android.quickstep.views.OverviewActionsView.updateForIsTablet()   // CP2A only
    updateSplitButtonHiddenFlags(FLAG_IS_NOT_TABLET /* 1 */, !isLargeScreen);
com.android.quickstep.views.OverviewActionsView.getBottomMargin()
    isLargeScreen ? taskbarHeight + actionsTopMarginPx
                  : heightPx - mTaskSize.bottom - actionsTopMarginPx - actionsHeight
com.android.quickstep.BaseContainerInterface.calculateGridSize(DeviceProfile, Rect)
    claimedBelow += isLargeScreen ? 0 : actionsTopMarginPx + actionsHeight
```

so keeping the row means answering all four, and each was visible on its own.
On `CP3A.260905.009` the second is no longer one of them: `updateForIsTablet`
and `updateSplitButtonHiddenFlags` are both gone, along with `id/action_split`,
so no build puts a Split button in the row and there is nothing to keep out.

| Left alone | What it looked like |
|---|---|
| `updateHiddenFlags` | the row in the hierarchy at `0,2704 1344x288` with no children |
| `updateSplitButtonHiddenFlags` | a fourth button in the row: it gave up its side margins for the full `0..1344`, and Clear all came out 232px wide against 350 |
| `getBottomMargin` | the row **266px** below the stock one, against the gesture bar, because with no taskbar its large-screen position measures from zero |
| `calculateGridSize` | the cards laid out over the row — this is the rectangle everything is measured inside, and `calculateLargeTileSize` insets it, a grid card being half of that |

Neither the state nor the alphas were ever the cause:
`OverviewState.getVisibleElements` reads `isPhone`, not `isLargeScreen`, and still
carried the actions bit; `animateActionsViewIn` does return early on
`showAsGrid()`, but only for the swipe-up path, and the row was missing coming
from the Recents button too; scrolling the grid changed nothing, so
`getIndexScrollAlpha` was not it either.

Measured against stock Recents afterwards, horizontally exact:

| | `action_buttons` | Screenshot | Select | Clear all |
|---|---|---|---|---|
| stock | `x=98..1245` | `98..498` | `546..847` | `895..1245` |
| Overview only | `x=98..1245` | `98..498` | `546..847` | `895..1245` |

Vertically the row sits directly under the cards in both — a 71px gap under the
last card row — but 36px lower in absolute terms, `y=2546..2690` against
`2510..2654`, because the grid's own rectangle comes out 37px below the phone's
single card. Both are 2094px tall; the grid's is centred 37px further down.

### Gotcha: the screen classification cannot be stepped back inside Overview

The first attempt gave `RecentsView.setInsets` the phone answer for the length of
the call, the way the home surfaces get it, and it worked: it clears the flag,
and because `setInsets` also recomputes Overview's own task rectangle, a phone's
reserved the row's space and the placement came out matching stock exactly.

It also made the app-to-Overview transition jitter, and had to. `setInsets` is
called while the app window is still animating, and the cards are laid out from
the same field on the gesture thread, so every window in which that field reads
phone is a frame of the transition measured as a phone's. The home surfaces are
safe from this only because none of them is measuring while Overview is, which
is not an assumption: logging every entry and exit across a swipe from an app
into Overview counted **zero**.

So inside Overview each decision is answered on its own, deterministically —
a flag forced, a margin computed, a rectangle's bottom edge rewritten — and the
shared field is never moved.

### The app chip is the same size on a card a quarter the width

```
com.android.quickstep.views.IconAppChipView          // R.id.icon on a task card
  public void setMaxWidth(int)
  private void updateChipSize()
  private int maxWidth                 // starts at Integer.MAX_VALUE
  private int collapsedMenuDefaultWidth
  private int minWidthAllowed
  private int appIconSize
com.android.quickstep.views.TaskView
  public void updateTaskSize(Rect, Rect)
  public boolean isGridTask()
  public float getNonGridScale()       // full card width / this card's width
```

The chip — app icon, app name, chevron — is laid out from unqualified
dimensions, so it is the same size on a grid card as on a full-height one. A
tablet gets away with that because its grid cards are wide. Measured here, a grid
card is **451x1005** and the chip **439x156**: 97% of the card's width, against
45% of a full-height card's.

The collapsed width is

```java
getCollapsedBackgroundWidth()
    = min(maxWidth, collapsedMenuDefaultWidth) + backgroundMarginTopStart
```

so `maxWidth` decides nothing until it is lowered below the default — which is
what `setMaxWidth` is for, and what the launcher itself calls for the two halves
of a split card. Dividing `collapsedMenuDefaultWidth` by `getNonGridScale()`
gives the chip the same share of a grid card that it has of a full one, and
brought it to **210x156**, 47% of the card.

`calculateCollapsedTextWidth` gives the app name whatever is left above
`minWidthAllowed`, and at first attempt that was **14px** — one clipped
character, which reads as damage rather than as a name. A title that would come
out narrower than the app icon beside it is therefore dropped, by asking for
`minWidthAllowed` itself, and the chip becomes an icon and a chevron. A wider
grid card keeps its name.

### Gotcha: the thumbnail was never the thing that was wrong

Worth recording because it looked like it was. With the grid on, the previews
measured **451x1005** inside cards of **451x1005** — exactly the screen's 0.449
aspect, filling the card. `calculateGridTaskSize` derives them from
`getTaskDimension`, which is the screen, so they cannot come out any other shape.
What made the cards look wrong was the chip drawn on top of them.

### What the app-to-Overview gesture actually runs through

Worth writing down, because two plausible causes of jitter turned out not to be
causes at all.

**It is not dropped frames.** `dumpsys gfxinfo` across the gesture: 156 frames,
**0 janky**, 50th and 95th percentile 5ms. Anything visible in it is a geometry
step, not a missed deadline.

**The simulator already knows about the grid.** The gesture animates a
`SurfaceControl` through `TaskViewSimulator`, and it does not aim at the
full-height card and then hand over to a grid one:

```java
// TaskViewSimulator.setDp
mIsGridTask = dp.deviceProperties.isLargeScreen && !mIsDesktopTask;
// TaskViewSimulator.calculateTaskSize
if (mIsGridTask) {
    mSizeStrategy.calculateGridTaskSize(mContext, mDp, mFullTaskSize, handler);
    mSizeStrategy.calculateTaskSize(mContext, mDp, mCarouselTaskSize, handler);
} else {
    mSizeStrategy.calculateTaskSize(mContext, mDp, mFullTaskSize, handler);
    mCarouselTaskSize.set(mFullTaskSize);
}
```

so it lands on the grid rectangle, and it reaches it through
`calculateGridTaskSize` → `calculateLargeTileSize` → `calculateGridSize` — the
same call this tweak rewrites for the action row. That rewrite is therefore on
the gesture thread, and every field it reads is resolved once at install rather
than looked up per call.

### The 84px snap: Recents disagrees with itself about being a grid

The task cards jumped sideways on the frame the swipe-up-from-an-app gesture
finished. Measured off a recording, decoded frame by frame and cross-correlated
for a horizontal shift, the tail read

```
f172 -7   f173 -2   f174 0   f175 +84   f176 0   f177 0
```

— deceleration to a dead stop, two still frames, then **84px in one frame**. Band
by band on that frame: both card rows +84, the action row 0, the status bar 0,
nothing vertical. A pager scroll correction and nothing else.

Hooking `PagedView.scrollTo(int, int)` and logging a stack whenever the scroll
moved 40px or more named it outright:

```
SCROLLPROBE d=84 from=5472 to=5556 ::
  PagedView.updateCurrentPageScroll | PagedView.setCurrentPage
  | RecentsView.updateOrientationHandler | RecentsView.onGestureAnimationEnd
  | AbsSwipeUpHandler.setupLauncherUiAfterSwipeUpToRecentsAnimation
```

paired with a `d=-84 from=5556 to=5472` out of `PagedView.onLayout`. Two page
scroll bases, 84px apart, and the gesture's end jumps from one to the other.

They come from the two halves of

```java
public boolean showAsGrid() {
    return mOverviewGridEnabled
        || (mCurrentGestureEndTarget != null
            && stateFromGestureEndTarget(mCurrentGestureEndTarget)
                   .displayOverviewTasksAsGrid(getDeviceProfile()));
}
```

Only the second half is this tweak's. `mOverviewGridEnabled` is a flag the
launcher turns **off** — `LauncherRecentsView.onStateTransitionComplete` clears
it when the state is not a grid, and nothing outside the tablet path sets it — so
a layout with no gesture in flight computes the phone's page scrolls while
`onGestureAnimationEnd` computes the grid's. `PagedView.getPageScrolls` consults
`showAsGrid()`, which is how that reaches the scroll.

Answering it once, `showAsGrid()` forced true, removes the disagreement: probe
silent on three runs, and the settle clean on four recordings afterwards.

### Gotcha: three wrong suspects, and how each was cleared

Worth recording, because each looked convincing:

- **The phone-answer flips.** Logging every `asPhone` entry and exit across the
  gesture counted **zero**. None of the home surfaces runs during it.
- **Dropped frames.** `dumpsys gfxinfo` over the gesture: 156 frames, **0 janky**,
  50th and 95th percentile 5ms.
- **The app chip.** Three versions were built to stop it laying out during the
  transition, and the snap survived all three. Disabling the chip *and* the
  action row and leaving only the core grid still reproduced it, which is what
  finally pointed at `showAsGrid`.

The repro matters too, because the obvious gestures do not produce it: `input
swipe` lands on home, and a slow dwell reaches Overview without ever snapping.
What reproduces it is a **decelerating** fling —

```
input motionevent DOWN 672 2950
  MOVE 672 {2750 2450 2050 1750 1550 1420 1360 1340 1335}
  UP   672 1335
```

— and even then only intermittently, so measure it rather than watch it. Record
with `screenrecord --size 672x1496` to keep the frame rate near 60: a capture
that drops to ~25fps hides a one-frame jump entirely, which cost two rounds of
false negatives.

### Gotcha: touching the app chip while a card is laid out drags the cards sideways

`IconAppChipView.updateChipSize` ends in `setLayoutParams`, and a `requestLayout`
inside a `PagedView` sends it back through its page scrolls. Capping the chip
from `TaskView.updateTaskSize` — which is where the launcher works the ratio out,
and which is inside the pager's own layout — therefore moved the task cards on
the x-axis as the app-to-Overview gesture finished.

Measured off a `screenrecord`, decoded frame by frame and cross-correlated
against the previous frame for a horizontal shift, the tail of that transition
read

```
f408 -13   f409 -8   f410 -3   f411 0   f412 0   f413 +84   f414 0   f415 0 …
```

— a clean deceleration to a dead stop, two still frames, then **84px in one
frame**, and still for good after. Edge tracking agreed: every card edge moved by
the same 84, `326→242`, `419→335`, `455→371`, `666→582`, `791→708`. With the same
gesture and the same build minus the chip and the action row, the tail was
`-23, -16, -12, -8, -2, 0, 0, 0 …` and no jump.

Two smaller versions did not fix it, and it is worth recording why: capping only
when the value changed, and then writing the widths straight onto the layout
parameters without `setLayoutParams` at all. Neither is enough, because any
change to a chip's measurement while its card is in the pager's layout is a
change the pager answers.

`onFinishInflate` is not outside the transition either, which cost another
round: `RecentsView` inflates a task card when it binds a task, and that is part
of Overview opening, so an `updateChipSize` there is a `requestLayout` in the
middle of the gesture like any other. Measured off a recording of the real fling
with the cap moved there, both card rows still moved **+84px in the frame after
the animation came to rest** — and, measured band by band, the action row and the
status bar did not move at all and nothing moved vertically. A pager scroll
correction, and nothing else.

**So the chip is capped in `onFinishInflate` and without asking for a layout even
there.** A view that has not been measured yet has no layout to invalidate, so
the two widths are written straight onto the layout parameters the chip and its
title already carry and its own first measure reads them. Writing them that way
to a chip already on screen would not be safe — that is exactly what the pager
answers.

### Where the chip's ratio comes from without a card to measure

`getNonGridScale()` is what the launcher works out in `updateTaskSize`, and at
inflation there is no card size to work it out from. The device profile has it,
though: a grid card is half of the large tile, less the row spacing, and both
keep the screen's aspect, so

```
gridHeight = (largeTileHeight - rowSpacing) / 2
ratio      = largeTileWidth / gridWidth
           = 2 * largeTileHeight / (largeTileHeight - rowSpacing)
```

which needs only the large tile, and the launcher is asked for that directly:

```
com.android.quickstep.views.RecentsViewContainer
  public static Context containerFromContext(Context)      // -> the launcher
com.android.launcher3.views.ActivityContext
  DeviceProfile getDeviceProfile()
com.android.quickstep.LauncherActivityInterface
  public static final DaggerSingletonObject INSTANCE       // .get(Context)
com.android.quickstep.BaseContainerInterface
  private void calculateLargeTileSize(Context, DeviceProfile, Rect)
```

It is asked once and the answer kept: it is a property of the profile, not of any
card. The cap it produces is **210x156** on a **451x1005** card, the same number
the per-card ratio gave, which is the check that the arithmetic matches the
launcher's own.

A build that no longer offers any of that leaves the chip the size it was drawn.
A wide chip is worth less than a snapping transition.

### Gotcha: the thumbnail was never the thing that was wrong

Worth recording because it looked like it was. With the grid on, the previews
measured **451x1005** inside cards of **451x1005** — exactly the screen's 0.449
aspect, filling the card. `calculateGridTaskSize` derives them from
`getTaskDimension`, which is the screen, so they cannot come out any other shape.
What made the cards look wrong was the chip drawn on top of them.

### What the app-to-Overview gesture actually runs through

Worth writing down, because two plausible causes of jitter turned out not to be
causes at all.

**It is not dropped frames.** `dumpsys gfxinfo` across the gesture: 156 frames,
**0 janky**, 50th and 95th percentile 5ms. Anything visible in it is a geometry
step, not a missed deadline.

**The simulator already knows about the grid.** The gesture animates a
`SurfaceControl` through `TaskViewSimulator`, and it does not aim at the
full-height card and then hand over to a grid one:

```java
// TaskViewSimulator.setDp
mIsGridTask = dp.deviceProperties.isLargeScreen && !mIsDesktopTask;
// TaskViewSimulator.calculateTaskSize
if (mIsGridTask) {
    mSizeStrategy.calculateGridTaskSize(mContext, mDp, mFullTaskSize, handler);
    mSizeStrategy.calculateTaskSize(mContext, mDp, mCarouselTaskSize, handler);
} else {
    mSizeStrategy.calculateTaskSize(mContext, mDp, mFullTaskSize, handler);
    mCarouselTaskSize.set(mFullTaskSize);
}
```

so it lands on the grid rectangle, and it reaches it through
`calculateGridTaskSize` → `calculateLargeTileSize` → `calculateGridSize` — the
same call this tweak rewrites for the action row. That rewrite is therefore on
the gesture thread, and every field it reads is resolved once at install rather
than looked up per call.

### Gotcha: laying the app chip out drags the cards sideways

`IconAppChipView.updateChipSize` ends in `setLayoutParams`, and a `requestLayout`
inside a `PagedView` sends it back through its page scrolls — so capping the chip
while the app-to-Overview gesture is running moves the task cards on the x-axis.

Capping it fewer times was not enough. The first version asked for the chip's
default back whenever `isGridTask()` was false or `getNonGridScale()` had no
answer yet, and a card mid-gesture answers both ways, so the cap flipped between
capped and uncapped and paid for a pager layout each time; instrumented across
one swipe, **58** evaluations and **8** applications. Tightening only, never
restoring, brought that to one per chip — and it still snapped. It is the layout
itself that is not affordable here, not how many of them there are.

So the two widths that method would write are written straight onto the layout
parameters the views already hold, and `setLayoutParams` is never called:

```java
// IconAppChipView.updateChipSize(), collapsed
appTitle.getLayoutParams().width =
    calculateCollapsedTextWidth(getCollapsedBackgroundLtrBounds().width());
appTitle.setLayoutParams(lp);        // <- not called
getLayoutParams().width = getChipWidth();
setLayoutParams(lp);                 // <- not called
```

The pass already running picks the widths up and the pager is never asked to lay
itself out again. Both widths are still the launcher's own, asked of
`getChipWidth`, `getCollapsedBackgroundLtrBounds` and
`calculateCollapsedTextWidth`, so a build that changes how a chip is measured
changes this with it. Only the collapsed widths are written: the expanded chip is
the task menu standing open, which is not something a card is resized underneath,
and the launcher runs its own `updateChipSize` on that transition.

Measured after: chip **210x156** on a **451x1005** card, unchanged.

### Gotcha: the thumbnail was never the thing that was wrong

Worth recording because it looked like it was. With the grid on, the previews
measured **451x1005** inside cards of **451x1005** — exactly the screen's 0.449
aspect, filling the card. `calculateGridTaskSize` derives them from
`getTaskDimension`, which is the screen, so they cannot come out any other shape.
What made the cards look wrong was the chip drawn on top of them.

### What the app-to-Overview gesture actually runs through

Worth writing down, because two plausible causes of jitter turned out not to be
causes at all.

**It is not dropped frames.** `dumpsys gfxinfo` across the gesture: 156 frames,
**0 janky**, 50th and 95th percentile 5ms. Anything visible in it is a geometry
step, not a missed deadline.

**The simulator already knows about the grid.** The gesture animates a
`SurfaceControl` through `TaskViewSimulator`, and it does not aim at the
full-height card and then hand over to a grid one:

```java
// TaskViewSimulator.setDp
mIsGridTask = dp.deviceProperties.isLargeScreen && !mIsDesktopTask;
// TaskViewSimulator.calculateTaskSize
if (mIsGridTask) {
    mSizeStrategy.calculateGridTaskSize(mContext, mDp, mFullTaskSize, handler);
    mSizeStrategy.calculateTaskSize(mContext, mDp, mCarouselTaskSize, handler);
} else {
    mSizeStrategy.calculateTaskSize(mContext, mDp, mFullTaskSize, handler);
    mCarouselTaskSize.set(mFullTaskSize);
}
```

so it lands on the grid rectangle, and it reaches it through
`calculateGridTaskSize` → `calculateLargeTileSize` → `calculateGridSize` — the
same call this tweak rewrites for the action row. That rewrite is therefore on
the gesture thread, and every field it reads is resolved once at install rather
than looked up per call.

### Gotcha: re-capping the app chip drags the cards sideways

`updateChipSize` ends in `setLayoutParams`, and a `requestLayout` inside a
`PagedView` sends it back through its page scrolls — so a chip re-capped on every
pass moves the task cards on the x-axis under the app-to-Overview gesture, which
is exactly what it did.

The cap is applied from `TaskView.updateTaskSize`, which is where the launcher
works the ratio out, and the first version asked for the chip's default back
whenever `isGridTask()` was false or `getNonGridScale()` had not been worked out
yet. A card mid-gesture answers both ways, so the cap flipped between capped and
uncapped and paid for a whole-pager layout each time.

**The cap is therefore only ever tightened.** A card that is not a grid card, or
one without a ratio yet, is left exactly as it is rather than handed its default
back. Instrumented across one swipe from an app into Overview afterwards: **58**
evaluations, **8** applications — one per chip — with the ratio constant at
`2.0864744` throughout, so the answer stops moving after the first pass that
knows it.

Nothing else is asked for either: no `invalidate` on the card, no post.

Sizing it from inside `updateChipSize` instead, so the launcher's own pass does
the work, does not work: the launcher only calls that when the chip opens or
closes, so a chip on a card that has just been resized is never told. Measured,
the chip stayed at its full 439px.

### Gotcha: profiles are built off the UI thread

`DeviceProfile$Builder.build()` was seen running on both the launcher's main
thread and a background thread during one start, so the rewrite and the
put-it-back are guarded rather than assumed to be single-threaded. The surfaces
that are put back are all on the UI thread, and Recents neither lays out nor
runs a gesture while one of them is measuring itself.

## Gotcha: the window manager lends the taskbar to the app (verified September 7, 2026)

Swiping from an app into Overview sometimes drew the taskbar across the bottom
of the shrinking app card, several hundred pixels above where it belongs, until
the transition settled and it snapped back.

The taskbar had not moved. Its own view reports the same place throughout —
sampled every 50ms across the transition, `TaskbarView` sits at y=2691 with
`translationY=0` and only its alpha changes:

```
PROBE y=2691 TaskbarView[ty=0.0 top=206 h=229 a=0.08] TaskbarDragLayer[ty=0.0 top=0 h=507]
PROBE y=2691 TaskbarView[ty=0.0 top=206 h=229 a=1.0 ] TaskbarDragLayer[ty=0.0 top=0 h=507]
```

because `View.getLocationOnScreen` reads the window frame and knows nothing
about a transform applied to the window's surface. `dumpsys SurfaceFlinger` does:

```
                    taskbar frame           app frame
attached            92 2234 1252 2671       92   88 1252 2671
left alone           0 2485 1344 2992       54   27 1328 2863
```

When it goes wrong the taskbar's frame shares the app's left, right and bottom
edge exactly. The layer tree says why: the taskbar's `WindowToken` — type 2019,
`TYPE_NAVIGATION_BAR` — has been reparented from its display-level container
into the transition subtree that carries the app.

That is `RecentsAnimationController.attachNavigationBarToApp()`, the platform
behaviour that lets navigation buttons travel with an app during a recents
animation. It is gated by `config_attachNavBarToAppDuringTransition`, which is
true on a phone and false on a tablet, so a real tablet never sees it and a
stock phone never notices — with gesture navigation that window is empty. Give
the phone a taskbar and the same window is suddenly full of icons.

**It is not caused by either layout tweak.** Measured through the same
transition, tablet mode and tablet taskbar only reparent alike:

```
tablet mode          taskbar=[38 2379 1305 2856]  chrome=[38 37 1305 2856]
tablet taskbar only  taskbar=[28 2409 1316 2894]  chrome=[28 27 1316 2894]
```

It is also intermittent, and reproducibly so: it happens on the first recents
animation after the keyguard is dismissed, and not on the ones after it.

```
first Overview after unlocking   taskbar=[38 2379 1305 2856]   attached
second, same session             taskbar=[ 0 2485 1344 2992]   left alone
third                            taskbar=[ 0 2485 1344 2992]   left alone
```

### Nothing tells the launcher

The recents animation carries no navigation bar for the launcher to put back.
Its targets are the two tasks and the wallpaper, all with `windowType=-1`:

```
onAnimationStart apps=[{windowType=-1 mode=0 taskId=15533}, {windowType=-1 mode=1 taskId=15538}]
                 wallpapers=[{windowType=-1 mode=0 taskId=-1}]
                 transition={c=[{m=TO_FRONT …Task=15533}, {m=TO_BACK …Task=15538}, {m=IS_WALLPAPER …}]}
```

`RemoteAnimationTargets.getNavBarRemoteAnimationTarget()` exists, but the only
thing that reads it is `TaskViewUtils.createRecentsWindowAnimator`, which is the
other direction — launching a task out of Overview.

So the taskbar cannot be corrected. It can be left out of the transition
instead, which is what `TaskbarTransitionFeature` does: alpha 0 on the taskbar
window's root view when `RecentsAnimationCallbacks.onAnimationStart` reports the
animation, and back to 1 when the launcher's own animation for that transition
has ended **and** the window manager has taken the navigation bar back.

### Where the two ends come from

```
com.android.quickstep.RecentsAnimationCallbacks
  public void onAnimationStart(RecentsAnimationControllerCompat, RemoteAnimationTarget[],
                               RemoteAnimationTarget[], Rect, Bundle, TransitionInfo)
  public void onAnimationCanceled(java.util.HashMap)
  public void onAnimationFinished(com.android.quickstep.RecentsAnimationController)

com.android.launcher3.taskbar.TaskbarLauncherStateController
  public Animator applyState(long, boolean)
  public LauncherState mLauncherState

com.android.launcher3.LauncherState
  public boolean isTaskbarAlignedWithHotseat()
```

`applyState` is called once per transition, on the UI thread, immediately after
the animation is reported, and answers both questions at once: the animator it
returns ends when the transition does, and `mLauncherState` says where the
launcher is heading.

`onAnimationFinished` is **not** a usable end: landing in Overview keeps the
recents animation alive, and waiting for it leaves the taskbar invisible for as
long as Overview is open. That was measured before it was designed around.

The way home is deliberately left alone, because its taskbar icons travel to the
hotseat and that hand-off is worth watching. `isTaskbarAlignedWithHotseat()` is
true for that destination and false for Overview, and the check lands in the
same millisecond the animation starts:

```
PROBE hide
PROBE applyState toHotseat=true aligned=true result=AnimatorSet
PROBE show (heading home)
```

### Gotcha: the report arrives off the UI thread

`onAnimationStart` is delivered on a background thread, and `applyState` runs on
the UI thread a millisecond later. A first version set the "hidden" flag inside
a `View.post`, so the flag was still unset when `applyState` ran, the animator
was never listened to, and the taskbar stayed invisible for the whole time
Overview was open. The decision is now made synchronously; only the view is
touched from the UI thread.

### Gotcha: the launcher settles before the window comes back

Waiting only for the launcher's own animation left a flash: a fully drawn
taskbar across the bottom of the settled Overview card, for four or five frames,
before it snapped down to where it belongs. The two moments are not the same
one, and the gap is consistent:

```
PROBE hide              23:39:46.984
PROBE launcher settled  23:39:47.522
PROBE window returned   23:39:47.603     // 81 ms later
```

Three consecutive gestures measured 74, 81, 75 and 75 ms, always in that order.

The hand back is asked for by

```
com.android.quickstep.RecentsAnimationController
  public void detachNavigationBarFromApp(boolean)      // posts to UI_HELPER_EXECUTOR

com.android.systemui.shared.system.RecentsAnimationControllerCompat
  public void detachNavigationBarFromApp(boolean)      // IRecentsAnimationController #5
```

The first only posts the request, so hooking it is still too early. The second
is the call that crosses to the window manager, and it is a plain binder
transaction rather than a one-way: when it returns, the navigation bar has been
put back in its own place and only its fade in is still to come. That return is
the second of the two ends the taskbar waits for.

It is reached on `UI_HELPER_EXECUTOR`, so like `onAnimationStart` it arrives off
the UI thread, and the same rule applies — decide synchronously, touch the view
in a post.

For the way home there is nothing to wait for: that path stands down at
`isTaskbarAlignedWithHotseat()` before either end is reached. Anything that
never reports the hand back — a cancelled gesture, a quick switch to another
app — is covered by `onAnimationCanceled` and `onAnimationFinished`, which show
the taskbar outright, and by the two-second safety net behind them.

## Blurring the wallpaper on the home screen (Android 17, re-verified September 9, 2026)

Read off the launcher on the same device, `CP2A.260805.005`.

```
com.android.quickstep.util.BaseDepthControllerImpl
  protected final int mMaxBlurRadius            // 90 on a Pixel 8 Pro
  protected int mCurrentBlur
  private float mDepth
  public final MultiPropertyFactory$MultiProperty stateDepth
  public final MultiPropertyFactory$MultiProperty widgetDepth
  private void setDepth(float)
  private static float mapDepthToBlur(float)
  public void applyDepthAndBlur()

com.android.launcher3.statehandlers.DepthController extends BaseDepthControllerImpl
com.android.launcher3.statehandlers.LauncherDepthController extends DepthController
```

`mCurrentBlur = shouldBlur() ? (int) (mMaxBlurRadius * mapDepthToBlur(mDepth)) : 0`,
put on the wallpaper surface with `SurfaceProperties.setBackgroundBlurRadius`,
and the same depth passed to `WallpaperManager.setWallpaperZoomOut` — which is
why the launcher's own blur comes with the wallpaper pushed back rather than
only softened.

`mapDepthToBlur` is `clampToProgress(LINEAR, depth, 0f, 0.3f)`, so the blur
reaches the full radius at a depth of `0.3`. The module's `0.15` is half of it.

`shouldBlur()` is `mCrossWindowBlursEnabled && !scrimView.isFullyOpaque() &&
!mPauseBlurs`, so raising a depth still respects the platform switching window
blurs off, and still yields to an opaque scrim.

### Where a state's depth comes from

`mDepth` is the aggregate of several channels. The one the state machine drives
is `stateDepth`, and the number it is driven to is the state's own:

```
DepthController.setState(Object state)
  stateDepth.setValue(state.getDepth(mContainer))

DepthController.setStateWithAnimation(BaseState state, StateAnimationConfig, PendingAnimation p)
  p.setFloat(stateDepth, MULTI_PROPERTY_VALUE, state.getDepth(mContainer), interpolator)
```

```
com.android.launcher3.LauncherState
  public final float getDepth(com.android.launcher3.views.ActivityContext)   // 5 code units
  public float getDepthUnchecked(com.android.launcher3.views.ActivityContext) // returns 0f
  public static final LauncherState NORMAL   // of type LauncherState$3
```

`LauncherState$3` — the home state — overrides only `getTransitionDuration`, so
`NORMAL.getDepth` is the base pair above and answers `0f`.

The call is `invoke-interface BaseState.getDepth`, so grepping a dex dump for
`LauncherState;.getDepth:` finds nothing. There are five call sites:
`BaseDepthControllerImpl.setDepth`, `DepthController.setState`,
`DepthController.setStateWithAnimation`,
`TaskViewUtils.createRecentsWindowAnimator` and
`RecentsView.createAdjacentPageAnimForTaskLaunch`. Only the two on
`DepthController` decide the depth home rests at and the depth it animates
towards; `setDepth` asks only to decide whether to round its argument off.

The module hooks `LauncherState.getDepth` and answers for `NORMAL` alone,
recognised by identity. Every other state keeps its own number, and this
module's number is compared with none of them.

### Gotcha: raising the applied depth desynchronises the state machine

The first version of this tweak held a floor under the depth the launcher ends
up applying, in `setDepth`, rather than changing what the state reports. That is
wrong in a way `dumpsys` states plainly:

```
adb shell dumpsys activity com.google.android.apps.nexuslauncher

    DepthController
    	mMaxBlurRadius=90
    	mStateDepth=0.0      <- what the launcher believes home is
    	mCurrentBlur=44      <- what the wallpaper surface got
```

The launcher animates a state change from the depth it believes it is at, so
believing home is `0.0` it starts every transition out of home from zero. The
blur drops out for the first frames of Overview and of the app drawer, and comes
back only once the next state has settled. Gating the floor on "the launcher is
on home", read off `onStateSetStart` and `onStateSetEnd`, does not help: it
narrows what the floor touches without making the two numbers agree, and it adds
a second failure — `onResume` runs before `onStateSetStart(NORMAL)` does, so a
switch flipped in Home settings was applied while the module still believed it
was somewhere else, and the blur waited for the state after that.

Answered at the state, `mStateDepth` reads `0.15` and `mCurrentBlur` reads `45`.
The launcher and the wallpaper agree, transitions start from the blurred depth,
and neither symptom exists to be gated around.

### Gotcha: the ask is five code units behind an interface call

`getDepth` is small enough for ART to inline past a hook. `DepthController.setState`
and `DepthController.setStateWithAnimation` are deoptimized so the call stays
real. They are the two that matter; an inlined copy inside `setDepth` would only
change whether the depth is rounded to 1/256.

For the record, the setter is also reached through a shrunk static bridge, which
is what an earlier version had to deoptimize instead:

```
BaseDepthControllerImpl$1.setValue(BaseDepthControllerImpl, float)   // the DEPTH FloatProperty
  -> BaseDepthControllerImpl.c(BaseDepthControllerImpl, float)       // static, synthetic
     -> BaseDepthControllerImpl.setDepth(float)                      // private
```

### Gotcha: the launcher blurs its own workspace, not only the wallpaper

```
com.android.launcher3.statehandlers.LauncherDepthController extends DepthController
  public final boolean blurWorkspaceDepthTargets()
  public final void onDepthAndBlurApplied()

com.android.launcher3.LauncherState
  public boolean shouldBlurWorkspace(NexusLauncherActivity, LauncherState)
com.android.launcher3.uioverrides.states.AllAppsState
  public final boolean shouldBlurWorkspace(NexusLauncherActivity, LauncherState)
```

`blurWorkspaceDepthTargets` puts a `RenderEffect` on the launcher's own views:

```java
Object target = stateManager.mConfig.targetState;
if (target == null) target = stateManager.mState;
boolean should = stateManager.mCurrentStableState.shouldBlurWorkspace(launcher, target);
RenderEffect effect = should && mCurrentBlur > 0
        ? RenderEffect.createBlurEffect(mCurrentBlur, mCurrentBlur, tileMode)
        : null;
for (View v : launcher.mDepthBlurTargets) v.setRenderEffect(effect);   // Workspace, Hotseat
```

The receiver is the **stable** state and the argument is the one being headed
to. `LauncherState` answers `other == ALL_APPS`; `AllAppsState` answers
`other == ALL_APPS || other == NORMAL`, which is what blurs the workspace on the
way out of the drawer as well as on the way in. A resource boolean
(`0x7f050012`) switches the whole thing off, and is false on this build.

It is called from one place: `onDepthAndBlurApplied`, which the base calls after
it has applied a depth — and it applies one only when the depth has **moved**.

That last sentence is the trap. On a stock home screen the depth carries on past
the end of the transition to zero, so the effect is recomputed with the settled
state and cleared. With a home screen that rests at `0.15`, the depth reaches
its resting value on the last frame of the transition, while the stable state is
still `AllApps` — so the workspace is blurred, the depth never moves again, and
nothing recomputes it. The icons, their labels and the search bar stay blurred
until something else moves the depth. Only the status bar, a window of its own,
is unaffected.

The fix is to call `blurWorkspaceDepthTargets()` once from
`QuickstepLauncher.onStateSetEnd`, where the stable state is the settled one.
Nothing is decided here: the launcher's own answer is asked for again at the
moment its inputs have changed. Verified in its own log:

```
adb logcat -s BaseDepthController

  shouldBlurWorkspace: true  targetState: Normal currentStableState: AllApps  mCurrentBlur: 45
  shouldBlurWorkspace: false targetState: Normal currentStableState: Normal   mCurrentBlur: 45
```

The second line is the call above, three milliseconds after the transition's
last frame.

### Gotcha: the launcher switches its own blurs off to come home

```
com.android.quickstep.util.BaseDepthControllerImpl
  public void pauseBlursOnWindows(boolean)      // sets mPauseBlurs, then applyDepthAndBlur()
```

`mPauseBlurs` is one of the three things `shouldBlur()` asks, so while it is set
`mCurrentBlur` is 0 whatever the depth says. Six call sites set it, and the ones
that matter here are the two ways home is reached from an app:

| Caller | Gesture |
|---|---|
| `RectFSpringAnim` / `ScalingWorkspaceRevealAnim` | swipe up to home |
| `LauncherBackAnimationController.tryStartBackAnimation`, `.finishAnimation` | swipe to go back |

Each pauses for the length of its animation and unpauses at the end. On a stock
home screen that is invisible, because home rests at no depth and there is no
blur to switch off. On a blurred one it reads as the wallpaper snapping sharp
for the length of the animation and blurring again once it lands.

**The pause cannot be skipped, and does not need to be. Three ways of skipping
it only where it is safe were tried; none holds.** Skipped on a back gesture,
the icons, their labels and the search bar blur along with the wallpaper — that animation follows an app's
window off the screen, which puts the launcher's content under the transition
leash, and `setBackgroundBlurRadius` blurs everything behind the surface it is
set on. Only the status bar, a window of its own, stays sharp.

Both ways home run through one animation, and it is where the pause is raised:

```
com.android.quickstep.util.ScalingWorkspaceRevealAnim
  ScalingWorkspaceRevealAnim(QuickstepLauncher, RectFSpringAnim, RectF, boolean, boolean)
  private final void addBlurLayer()      // insns size: 1 — return-void
  private final void applyBlur(float)    // returns at once: blurLayer is never created
```

The animation was meant to draw its own blur while the controller's are off — it
carries a `blurLayer`, a `BLUR_INTERPOLATOR` and the calls to fill it — but
**`addBlurLayer` is an empty method in this build**, so nothing takes over from
the pause. That is why the pause looks skippable when it is not.

What the wallpaper actually does through these animations is settled by clearing
the workspace effect after every pause, below. With that in place, ten gestures
— swiping up and going back — applied a zero blur on no frame.

What was tried, and why each fails:

- **`mBaseSurfaceOverride`** is null for both gestures at the moment the pause
  is raised, so it separates nothing.
- **What the reveal is built with.** A back gesture is handed a `RectFSpringAnim`;
  a swipe up to home is handed one *sometimes* and nothing the rest of the time,
  so gating on it leaves the flicker in place for most real swipes.
- **Skipping only the pause raised inside the reveal.** Going back usually
  raises its own pause first, from `LauncherBackAnimationController`, so the
  skip lands on an already-paused controller and changes nothing — *usually*.
  It is a race: when the reveal gets there first, the back gesture runs
  unpaused and the whole home screen blurs. Measured both outcomes on the same
  build, minutes apart.

The launcher's own log is the way to see the flicker rather than guess at it,
and `grep -c 'Applying blur: 0 '` over one gesture is the measure of it:

```
adb logcat -s BaseDepthController

  Applying blur: 90 …
  Applying blur: 0  …   <- about 170ms of it
  Applying blur: 90 …
  Applying blur: 45 …
```

### Gotcha: pausing the blurs leaves the workspace effect behind

`pauseBlursOnWindows` applies depth and blur again, which should recompute
`blurWorkspaceDepthTargets` with `mCurrentBlur` at zero and clear the effect. It
does not always: the launcher applies a depth only when the depth has moved, and
a home screen that rests at a depth is the case where it has not. So the
workspace keeps the `RenderEffect` it was given while blurs were on, and the
icons stay smeared for the length of the animation even though the blur behind
them is off. Asking the launcher for that answer again straight after a pause is
what clears it.

### Gotcha: the slider row reserves room for an icon

`Preference.mIconSpaceReserved` is false by default, which is why the switch
rows here need nothing done to them. The theme's slider style sets it, so a
`SeekBarPreference` built the same way lands 56dp right of every switch above
and below it. The field survives the shrinker; writing false to it is the whole
fix.

### Gotcha: SeekBarPreference is renamed all the way down

`androidx.preference.Preference` keeps its member names in this build —
`mPersistent`, `mEnabled`, `mOnChangeListener`, `notifyChanged` are all
there — but `androidx.preference.SeekBarPreference` does not: every field and
method of it is rewritten.

```
androidx.preference.SeekBarPreference
  <init>(Context, AttributeSet)
  c: I   e: I   f: I   g: I        // value, min, max, increment
  c(int, boolean)                  // setValueInternal
```

Nothing there can be asked for by name, and letters change with the next
launcher build. Two things make the row buildable without them:

- **The bounds are the ones it builds itself.** With a null `AttributeSet` the
  constructor reads `min` with a default of 0 and `android:max` with a default
  of 100, so a slider is already 0..100 and `setMin`/`setMax` — both dropped —
  are never wanted. The stored setting carries the same range.
- **The value is set through the only method of that shape.** `c(int, boolean)`
  is the one method the class declares that takes a number and a flag and
  returns nothing, so it is recognised the way the depth bridge is: by shape.

`setEnabled` was dropped as well, so greying the row out writes `mEnabled` on
`Preference` and calls `notifyChanged`.

### Drawing the slider the way Material 3 Expressive draws one

The launcher's theme leaves the row with the platform's thin track and round
knob. Material 3 Expressive wants a 16dp track, a 4dp by 44dp handle that is a
bar, and a 6dp gap holding the track off the handle on both sides.

`onBindViewHolder` keeps its name — it overrides a method of `Preference`, which
is not renamed — so the bar is reached there, and only for rows whose key
carries this module's prefix. The bar itself is the one field of type
`android.widget.SeekBar`.

A `SeekBar` normally clips one drawable over another, which squares off the end
the clip falls on and leaves nowhere to put a gap, so both halves of the track
are drawn by one `Drawable` of this module's own instead. A `ProgressBar` hands
progress to a progress drawable as that drawable's *level* when the drawable is
not a layer list, so the level is what it reads — and because the drawable is
installed after the row already has its value, the first level has to be set by
hand or the track draws empty under a handle that is already halfway across.

Colours are resolved through `android.R.attr.colorAccent`, a framework
attribute. Looking Material attributes up by name does not work here: the
launcher's resource names do not survive its build, `getIdentifier` returns 0,
and the slider comes out white.

### The switch, in Home settings

The switch is a row on the Home Screen page of the launcher's own Home settings,
stored in this module's own preference file beside every other setting. It is
read when the launcher comes back to the front rather than on every call, which
keeps a preference lookup out of every state change: Home settings is the
activity a person leaves to get back to the launcher, so `onResume` is where a
change arrives.

What makes the change visible without waiting for the next state change is
calling `DepthController.setState` again with the state that controller last
applied — the launcher's own path to the wallpaper rather than a second one.
The controllers and their states are collected at that same method, which is the
only place one is handed over. The strength is read there too, so moving the
slider and coming back applies on the same path as switching it on.

Earlier versions put the switch in **Wallpaper & Style** and stored it in
`Settings.Secure` under `pixel_launcher_evolved_home_blur_wallpaper`, because
`com.google.android.apps.wallpaper` does not hold `QUERY_ALL_PACKAGES` and so
cannot resolve this module's content provider. That hook, that scope and that
key are all gone. A value left in secure settings by such a build is ignored and
never read.

## Gotcha: the row is sized by counting children, not visible ones

```
com.android.launcher3.taskbar.TaskbarView extends android.widget.FrameLayout
  public final int getIconLayoutWidth()
  public final int getTotalNumberOfIcons()
  protected int mItemMarginLeftRight
  protected int mIconTouchSize
  public void onLayout(boolean, int, int, int, int)
```

`onLayout` places the icons right to left from

```
right = (left + right + getIconLayoutWidth()) / 2
```

and skips a `GONE` child entirely, so hiding one frees space without moving
anything: the width is unchanged, the right edge is unchanged, and every icon
that is left stays where it was. That is the app drawer button's gap.

`getIconLayoutWidth` is `icons * (2 * mItemMarginLeftRight + mIconTouchSize)`,
less `4 * mItemMarginLeftRight` for a row of more than one, less
`mAllAppsButtonTranslationOffset`. The count is `getTotalNumberOfIcons`, which
counts children. It already discounts the invisible entries of the pinned
container — the launcher's own precedent for this correction — but the app
drawer button and the divider are direct children of the taskbar, so nothing
discounts them.

Measured on a Pixel 8 Pro, with two recents in the row: margin 29px, touch size
171px, so a slot is 229px. The width comes back as 800 either way.

| | icons at | centre |
|---|---|---|
| nothing hidden | 243, 472, 643, 872 | 643 |
| pair hidden, uncorrected | 643, 872 | 843 |
| pair hidden, minus two slots | 414, 643 | 614 |
| pair hidden, minus two slots plus a margin | 443, 672 | **643** |

The row is 1344 wide, so the launcher's own row sits one margin left of the
middle and the corrected row lands on the same place. Two slots less one margin
is the right amount because the launcher lays the divider flush against the icon
after it — see the 643 shared by the divider's right edge and the next icon's
left edge in the uncorrected row — so the pair costs one margin less than two
whole slots.

`getTotalNumberOfIcons` is the tempting hook and the wrong one: `getIconViews`
sizes its array from it, so a smaller count there drops icons from the array
rather than from the width.

## Gotcha: a module update pulls the APK out from under a running process

Wallpaper & Style reads this module's strings through the `ApplicationInfo` the
framework handed over when the process started:

```
android.content.pm.PackageManager$NameNotFoundException:
  Unable to open /data/app/~~_aBzuMpbj5TEKVBqVJFGgA==/…-_HvbwlLGitdyyVBslHqtKA==/base.apk
```

That path stops existing the moment the module is updated, and Wallpaper & Style
outlives an update easily. Reading the strings on every bind meant the row
simply stopped appearing after an update until the app was killed. They are read
once now, the first time the screen is drawn, and kept.

The launcher side was never exposed to this: it reads its `Resources` once at
install and holds it, and an open `Resources` keeps the replaced file alive.


### Gotcha: the two halves of hiding the pair want opposite timing

`applyState` is called when the launcher decides where it is heading, not when
it gets there: the hotseat's morph into the taskbar runs for the whole
transition after it. That makes the timing of the two changes different.

**Removing the pair is free.** The launcher lays the row out right to left from
`(left + right + getIconLayoutWidth()) / 2`, and the app drawer button and the
divider are the leftmost children, so they are placed last. Taking them out
moves none of the icons that are left — only where the row ends on the left —
and at that moment the taskbar is not on screen yet. So it happens at once, and
the button is never seen in Overview.

**Re-centring is not.** It changes `getIconLayoutWidth`, which moves every icon,
and done at the same moment it moves them while the morph is already animating
them somewhere else. Sampled at `animator_duration_scale` 10, the icons held
hotseat spacing for three frames and then appeared grouped inside a pill.
Deferring both halves to `onAnimationEnd` fixed the morph but left the button on
screen for the length of it — measured at 0.8 s in a phone recording — and then
cut the row to its new width in a single frame.

So the two are split: the pair goes at once, and the width closes up over its
own 200 ms animation once the launcher has arrived, driven by a `ValueAnimator`
that asks for a layout pass per frame. Nothing is animated during the morph, and
nothing is left visible that should not be.

The way out changes nothing while it runs. The pair and the width are both put
back from the leaving transition's `onAnimationEnd`, by which time the taskbar
has finished morphing into the hotseat and is not the row on screen.

Both deferred changes are numbered, so a transition overtaken by another cannot
apply its change to the newer one; the last transition always decides.

## The home screen search bar (Android 17, verified September 16, 2026)

```
// CP3A.260905.009: the bar has no host class of its own. It is built by
// OseCustomWidget.createView on the workspace and QsbWidgetFactory.createView
// in the hotseat, and both hand the host view to this one call:
com.android.launcher3.qsb.OseWidgetController
  public static void applyTo(LauncherAppWidgetHostView, boolean)

// CP2A.260805.005:
com.android.launcher3.qsb.OseWidgetView extends
    com.android.launcher3.widget.LauncherAppWidgetHostView

com.android.launcher3.widget.LauncherAppWidgetHostView extends AppWidgetHostView
  public boolean onInterceptTouchEvent(MotionEvent)
  public boolean onTouchEvent(MotionEvent)
  private final CheckLongPressHelper mLongPressHelper

com.android.launcher3.CheckLongPressHelper
  public boolean mHasPerformedLongPress
```

The bar is an app widget, so its taps are the Google app's own `RemoteViews`
`PendingIntent`s. There is no listener on the launcher side to replace, and
replacing one inside the widget would be undone the next time its `RemoteViews`
are applied. The touch is claimed a step earlier instead, at the host view that
sees it before the widget's children do.

`onInterceptTouchEvent` normally returns `mHasPerformedLongPress`, so the
children get every touch until a long press fires:

```java
public boolean onInterceptTouchEvent(MotionEvent ev) {
    if (ev.getAction() == ACTION_DOWN) { …setTouchCompleteListener(this); }
    mLongPressHelper.onTouchEvent(ev);
    return mLongPressHelper.mHasPerformedLongPress;
}
```

Returning true for the bar's own area as well hands the whole gesture to the
host, whose `onTouchEvent` already feeds the same long press helper — so
picking the widget up and moving it keeps working, and the tap is free to mean
something else.

### Which taps belong to the bar and which do not

Read off the widget on a Pixel 8 Pro, the clickable descendants are:

| Bounds | What it is |
|---|---|
| `[105,2417][1238,2585]` | the search field, the full width of the bar |
| `[105,2417][264,2585]` | the Google logo |
| `[788,2417][932,2585]` | first of the right-hand buttons |
| `[932,2417][1076,2585]` | second |
| `[1076,2417][1238,2585]` | Lens |

So a tap is the bar's own only when no clickable descendant narrower than the
bar contains it. Measured: taps at x=180, x=860, x=1000 and x=1150 still reach
`InternalGoogleAppActivityEntrypoint` and `LensActivity`, and only x=500 opens
the drawer.

`mHasPerformedLongPress` has to be consulted on the way up as well. Without it a
long press fires, the launcher offers **Widget settings**, and the finger
lifting still counts as a tap — measured, the drawer opened over the popup.

### Gotcha: the long press is cleared before you can read it

Reading that flag after the launcher's own `onTouchEvent` always answers false:

```java
public void cancelLongPress() {
    mHasPerformedLongPress = false;
    clearCallbacks();
}
```

and `CheckLongPressHelper.onTouchEvent` calls it on both `ACTION_UP` and
`ACTION_CANCEL`. So the flag is read *before* the hooked method proceeds, along
with the action and the pointer position, and the decision is made from that
snapshot afterwards. Reading it after proceed left long press opening the drawer
exactly as a tap did, which is how the bug was found.

### Opening the drawer's search

```
com.android.launcher3.statemanager.StatefulContainer
  StateManager getStateManager()
com.android.launcher3.statemanager.StateManager
  public final void goToState(BaseState, boolean, Animator.AnimatorListener)
com.android.launcher3.LauncherState
  public static final AllAppsState ALL_APPS
com.android.launcher3.views.ActivityContext
  ActivityAllAppsContainerView getAppsView()
com.android.launcher3.allapps.ActivityAllAppsContainerView
  public SearchUiManager mSearchUiManager
com.android.launcher3.allapps.SearchUiManager
  ExtendedEditText getEditText()
com.android.launcher3.ExtendedEditText
  public final boolean requestFocusExplicitly()
  public final void showKeyboard()
```

Every step is the launcher's own, including the focus and keyboard calls the
drawer uses when a search begins any other way. The focus waits for the
`AnimatorListener` the state change takes, because the search box is not on
screen until the transition ends; asking for it earlier leaves the drawer open
with no keyboard.

The widget's context is wrapped, so the launcher behind it is found by
unwrapping `ContextWrapper` until something implements `StatefulContainer`
rather than by casting what the view was handed.

## Naming a settings page

```
com.android.launcher3.settings.SettingsActivity$LauncherSettingsFragment
  public void onCreatePreferences(Bundle, String)
```

The launcher names an open settings page by calling
`Activity.setTitle(preferenceScreen.mTitle)` at the end of `onCreatePreferences`,
once for the page it found under a root key and once for the screen it inflated.
Nothing else writes that title, so a page this module builds in place of that
call has to set both the screen's title and the activity's, or it opens under
the name of the screen it was opened from.

`res/layout-v31/settings_activity.xml` is a `CollapsingToolbarLayout` 226dp tall
over the fragment, so every page of Home settings — the launcher's own included
— shows its name as a large expanded title rather than beside the back arrow.

## Settings palette

Read off a Pixel 8 Pro on Android 17, in dark theme:

| Role | Value | Where the settings app uses it |
|---|---|---|
| `system_surface_bright_dark` | `#2F2B27` | The fill of a settings card |
| `system_surface_container_dark` | `#1C1917` | The screen behind the cards |
| `system_surface_container_high_dark` | `#221F1C` | — |

These are framework resources, so they read the same inside the launcher, which
is what lets this module's rows be filled with the colour the settings app fills
its own with rather than with a copy of it.

## Showing the Overview actions

```
com.android.quickstep.views.OverviewActionsView
  public void updateHiddenFlags(int, boolean)
  private int mHiddenFlags
  private void updateActionButtonsVisibility()
  R.id.action_buttons                 // the LinearLayout holding the buttons
com.google.android.apps.nexuslauncher.overview.NexusOverviewActionsView
  public void onFinishInflate()       // calls super, so a hook on the base runs
```

`mHiddenFlags` is not the edge where the buttons become visible: it is rewritten
on every frame of the Overview transition and reads 0 throughout, including
while Overview is closed. The actions view's own alpha is no better — it also
sits at 1 with Overview closed, because what is not visible then is the view
above it.

What does change is the alpha of `R.id.action_buttons`: the launcher ramps it
from 0 to 1 across the Overview opening, reaching 1 on the frame the task cards
settle — measured at about 340ms for a button press on a Pixel 8 Pro, and longer
or shorter for a gesture depending on how it was thrown.

That ramp is both the signal and the thing worth replacing. It is read as the
progress of the opening and the buttons are placed from it, so their arrival ends
exactly when it does whatever the transition's length; a clock of this module's
own would have to guess that length in advance and would be wrong every time
someone scrubbed the gesture. The alpha is watched with a pre-draw listener
registered in `onFinishInflate`.

Placing them every frame, rather than starting an animator, also covers what the
launcher does in the middle of that ramp: `updateActionButtonsVisibility` adds and
removes buttons there — this module's own Clear all among them — and one arriving
at full opacity beside the others would flicker.

The ramp only happens coming from the home screen. Coming to Overview from an app
the row is put up with its alpha already at 1 on the first frame it is shown, and
late: measured on a Pixel 8 Pro, `TaskView.setFullscreenProgress` reaches 0 — the
card has landed — about 215ms before the row is shown at all. That gap belongs to
the launcher and cannot be closed from here; the row's ancestors are not visible
until it ends.

So the two openings are told apart by `setFullscreenProgress` falling to zero. A
card that has just landed says this is the opening from an app, and the arrival
starts on the first frame the row can be drawn rather than waiting to find out
whether a fade is coming. Without that signal a few opaque frames are waited out
instead, because from the home screen the row is briefly opaque before the
launcher starts its fade.

One more thing about the fade: a button's opacity is its own times the row's. An
arrival spread evenly over the fade therefore does its moving while the row is
still too faint to see it, and what is left reads as a plain fade. The arrival is
mapped onto the part of the fade above 0.3, and each button reaches full opacity
in the first part of its own span, so the movement happens where it can be seen.

## Bringing a card's own buttons up with the app chip

The bubble and split buttons this module injects are children of the task card,
added at inflation and placed on every layout, so they were on screen from the
first frame a card existed — while the launcher's own app chip was still fading
in. The two are the same kind of thing on the same card and should arrive
together.

Nothing needs timing for that. The chip's opacity **is** the launcher's account
of how far Overview has arrived, and it is composed onto the view, so the view's
own alpha is the one place that sees the result of every property writing to it:

```
com.android.quickstep.views.IconAppChipView     // R.id.icon on a task card
  private MultiValueAlpha multiValueAlpha       // composes onto View.setAlpha
```

so a button is given `chip.getAlpha()`, times the fade it already had for a card
growing back into its app. Logged across one swipe into Overview, the chip ramps

```
0.0  0.067  0.142  0.208  0.275  0.35  0.417  0.483  0.558
0.625  0.692  0.767  0.833  0.908  0.975
```

and the buttons now follow it frame for frame, at whatever speed the gesture ran.

`TaskView.setAnimateToIconAlpha` looks like the property to hook instead and is
not: its only callers are `SwipeUpAnimationLogic$SpringAnimationRunner` and
`TaskView.resetViewTransforms`, so it sees the spring path and nothing else.

A card with no chip leaves its buttons as opaque as the card. The follow is a
pre-draw listener, because the opacity moves every frame with no layout to hang
it off — one float read per card per frame, only while the card is in the window
— and a button is created at alpha zero so it cannot flash for the frame before
the chip is first asked about.

## Starting split screen from a card

```
com.android.quickstep.views.TaskView
  public List getTaskContainers()
  public RecentsView getRecentsView()
com.android.quickstep.views.RecentsView
  public void initiateSplitSelect(TaskContainer)
  public void initiateSplitSelect(TaskContainer, int stagePosition, StatsLogManager$EventEnum)
  public RecentsPagedOrientationHandler getPagedOrientationHandler()
com.android.quickstep.orientation.RecentsPagedOrientationHandler
  // CP3A.260905.009
  SplitPositionOption getSplitPositionOption(com.android.launcher3.DeviceProfile)
  // CP2A.260805.005
  List getSplitPositionOptions(com.android.launcher3.DeviceProfile)
com.android.launcher3.util.SplitConfigurationOptions$SplitPositionOption
  public int stagePosition
```

The one-argument overload asks the orientation handler for a default position,
and `PortraitPagedViewHandler` throws `IllegalStateException: Default position
available only for large screens` — so on a phone it is unusable. The launcher's
own menu never calls it: `TaskShortcutFactory$SplitSelectSystemShortcut.onClick`
passes a stage position read from the handler's offered options, along with
`StatsLogManager$LauncherEvent.LAUNCHER_APP_ICON_MENU_SPLIT_LEFT_TOP` or
`…_RIGHT_BOTTOM`. This module does the same, and falls back to the one-argument
call when a build answers with no position. `CP2A.260805.005` answered a list to
take the first of; `CP3A.260905.009` answers the one position directly.

The device profile the handler wants comes from
`RecentsViewContainer.containerFromContext(Context).getDeviceProfile()`, the same
entry point the clear-all action uses to find the recents view.

## Icon packs (Android 17 QPR1, launcher 907, verified September 27, 2026)

Every app icon the launcher shows comes out of one method, and every icon it stores is keyed by
another:

```
IconProvider.getIcon(PackageItemInfo, ApplicationInfo, int)      the artwork (calendar, clock, theme data)
IconProvider.getStateForApp(ApplicationInfo)                     PersistedItemState, the freshness key
PersistedItemState.withAdditionalValues(String[])                adds values to that key
```

`getIcon(ComponentInfo)` and the caching logics end up in the three-argument `getIcon`. Replacing
its result after `proceed()` hands the pack drawable to `BaseIconFactory.createBadgedIconBitmap`, so
normalisation, shape mask, shadow, work badge, colour extraction and bitmap size are the launcher's
own, and the home screen, the drawer, search, predictions, folder previews and the taskbar all read
the one cached bitmap.

The hook runs on the launcher's icon worker, inside the cache's miss path. Binding a list reads the
cached `BitmapInfo` and never reaches it.

### Making a change reach a running launcher

`getStateForApp` gets `ple<format>:<pack>:<version>:<generation>` added (plus a digest for an app with
an override of its own, and `:d<day>` for an app the pack draws as a calendar). The launcher stores
each icon with that key and regenerates the ones whose key changed when the model reloads
(`LauncherAppState.INSTANCE.get(context).model.forceReload(String)`, posted to
`Executors.MODEL_EXECUTOR`). So one override regenerates one app, a pack change regenerates every app,
and switching back to System regenerates them again, all by the launcher's own code. The launcher's
icon database is never edited by this module.

### Gotcha: clearing the memory cache shows placeholders everywhere

`BaseIconCache.cache` answers before the freshness check. Clearing it before `forceReload` makes every
icon on screen a grey placeholder until it is regenerated, a second or more for a few hundred apps.
Leaving it alone is correct: the loader's update pass regenerates stale entries and replaces them in
the memory cache and on screen as it goes, so only the icons that change are redrawn.

### Gotcha: themed icons theme pack artwork too

With themed icons on, `createBadgedIconBitmap` asks the theme controller for a themed layer for every
icon (`IconThemeController.createThemedBitmap(AdaptiveIconDrawable, BitmapInfo, BaseIconFactory,
SourceHint)`), and `MonoIconThemeController` derives one even from artwork without a monochrome
layer, so a pack icon would be drawn as a tinted silhouette. The hook on
`MonoIconThemeController.createThemedBitmap` returns null for a component the pack draws
(`SourceHint.key` is the `ComponentKey`; its `user` is a `UserHandle` whose `hashCode()` is the user
id), which is the result the launcher already uses for an icon it does not theme. Apps the pack does
not map are themed as before. Google's own icon style controller (`t8.x0` in 907, obfuscated) is not
hooked; with that style chosen, pack icons go through it like any other icon.

### Gotcha: packs ship flat artwork

Almost every pack ships bitmaps, edge to edge or as a glyph on nothing. The launcher treats a
non-adaptive drawable as a legacy icon: shrunk and put on a white plate, which hides a white glyph
entirely. Non-adaptive pack artwork is wrapped as an `AdaptiveIconDrawable` with a transparent
background and the artwork inset by `getExtraInsetFraction()`, so it fills the visible shape and the
launcher's own mask applies. An adaptive drawable from the pack is passed through untouched.

### The pack index

`appfilter.xml` (asset first, then `res/xml/appfilter`) is parsed once per pack version on the
feature's own worker (`ple-icons`, one daemon thread, not the model thread: a large pack takes about
a second and the model thread loads the home screen). Component names are FNV-1a hashed into sorted
`long[]` keys with `int[]` resource ids; a key claimed by two different drawables is dropped rather
than guessed. A package-level fallback exists only where every component of that package agreed.
`<calendar prefix="...">` entries resolve 31 day drawables. The index is written to
`ple_icons/<package>.<format>.idx` and read back at launcher start in one read and bulk buffer copies
(about 9 ms for 24,000 components). A lookup is two binary searches and allocates nothing.

### Package and date changes

A receiver for `PACKAGE_ADDED/REPLACED/REMOVED/CHANGED` (ignoring the `REMOVED` half of an update,
`EXTRA_REPLACING`) and `DATE_CHANGED/TIME_CHANGED/TIMEZONE_CHANGED` hands work to the same worker.
Only the chosen pack's own changes matter: an app update is the launcher's own business and its
freshness key already covers it.

### Not done

- **Apply to Home only / drawer only:** both surfaces read the same cached bitmap. Splitting them
  would need a second cache, so there is no such option.
- **Dynamic clocks from packs:** the pack's static clock drawable replaces the stock animated clock
  when the pack maps the clock app. Pixel's own animated clock stays when it does not.
- **Themed pack artwork:** a pack's own monochrome layer is not used for themed icons.
- **Icons from a second pack in per-app icons:** only the active pack is offered; keeping another
  pack's index resident for one choice is not worth it.

## Icon packs in Wallpaper & style (verified September 27, 2026)

The choice moved out of Home settings into Wallpaper & style, beside the picker's own Icons option.
Wallpaper & style (`com.google.android.apps.wallpaper`) is scoped for that alone.

### Where the entry goes

```
CustomizationPickerFragment.initCustomizationOptionEntries(..., View root, Screen screen)   fills a list
CustomizationPickerFragment.updateHeaderHeightConstraints(page, entry, label, listHeight, chip, inset)
```

For `HOME_SCREEN`, one entry inflated from `customization_option_entry_app_icons` goes into
`home_customization_option_container` right after the entry holding `downloading_icon` (the
system's Icons entry), with the middle background. Its own tag keeps it from being added twice.
Its height is taken out of `listHeight` so the previews collapse as on a stock picker, and it is
set `GONE` while the Home screen list is hidden (the picker hides it as `INVISIBLE`, which would
still count toward the shared scroll view's height).

Pixel Lock Screen Evolved hooks the same two methods for the Lock screen list. Each module only
touches its own list and subtracts only its own rows, so both can be on; verified on device with
both active.

### Talking to the launcher

Wallpaper & style cannot see most icon packs (its package visibility is a short `<queries>` list),
and the setting and the icon cache are the launcher's. The launcher's `grid_control` provider
(`LauncherCustomizationProvider`, a `ContentProviderProxy`) is already what the picker calls for its
home preview; `ContentProviderProxy.call` is hooked and answers methods starting `ple_icons_`
(`bridge/IconsBridge.kt`). The caller must be Wallpaper & style, the launcher or the shell.

Pictures cross as PNG bytes drawn by the launcher's own factory:

```
LauncherIcons.Companion.obtain(Context)                  static in 907 (R8); an instance method elsewhere
BaseIconFactory.createBadgedIconBitmap$default(li, d)    -> BitmapInfo
BitmapInfo.newIcon(Context, 0, null)                     -> FastBitmapDrawable in the home shape
```

Gotcha: `BitmapInfo.icon` is a hardware bitmap, which a software `Canvas` refuses. The drawable is
recorded into a `Picture` and rendered with `Bitmap.createBitmap(Picture, w, h, ARGB_8888)`.

Tiles in one answer are capped at 512 KB, well under a Binder transaction.

### The live preview

The same preview the picker's main page shows: `content://…grid_control/preview`, method
`get_preview`, extras `host_token` (the `SurfaceView`'s host token), `display_id`, `width`,
`height`, answer `surface_package`. The workspace surface is drawn above the window
(`setZOrderOnTop`, translucent) over the home wallpaper
(`WallpaperManager.getDrawable(FLAG_SYSTEM)`, which the picker may read). After an apply the page
asks for a new surface package and releases the old one, so the preview shows the launcher's new
icons.

### The tiles

`icon_style_option2`, the picker's own option tile: `OptionItemBackground` (`background`), which
morphs from a circle to a rounded square and between `colorUnselected` and `colorSelected` as its
`progress` field goes from 0 to 1; `app_icon` for the picture, `foreground` for a glyph, `text` for
the label. Selection animates `progress` over 350 ms on the emphasized decelerate curve (instantly
when animations are off). Colours follow the picker's `ColorUpdateViewModel` flows through
`ColorUpdateBinder.bind`, as Pixel Lock Screen Evolved does.

### Apply timing

An apply publishes the source in about 5 ms and waits for `LauncherModel.forceReload`'s
`CompletionStage`; measured 426 and 532 ms from the request to the reloaded model on the Pixel 8
Pro (n = 2). The launcher uses the same full reload itself when the icon theme changes
(`reloadIfActive`). Every pack is indexed ahead of time, when it is installed or updated and when
the picker lists the packs, so choosing a pack never waits on a compile.

## Gotcha: the workspace blur follows the wallpaper's full radius (verified September 27, 2026)

```
LauncherDepthController.blurWorkspaceDepthTargets()
    radius = BaseDepthControllerImpl.mCurrentBlur    while shouldBlurWorkspace(target state)
    RenderEffect.createBlurEffect(radius, radius, DECAL) on every mDepthBlurTargets view
```

Stock home rests at depth 0, so `mCurrentBlur` grows from 0 as the drawer opens and the workspace
blurs in with it. With Blur wallpaper on, home rests at a depth of its own, so on the first frame of
opening the drawer `mCurrentBlur` is already the resting radius and the whole workspace snapped to
it; closing, it stayed there until the last frame and snapped sharp. A screen recording showed
the icons turning into grey blobs on the first frame.

For the length of that one call `mCurrentBlur` reads as the part above the resting radius,
stretched over the whole range (`HomeBlurDepth.workspaceBlur`), then is put back. The wallpaper is
untouched. Re-recorded on device: the workspace now blurs in over the drawer's opening and out over
its closing, as stock does.

## Wallpaper & style's home screen previews (Android 17 QPR1, verified September 29, 2026)

Every preview is a `PreviewSurfaceRenderer(Context, RunnableList, Bundle, int, boolean bitmap)`
built on the Binder thread that asked (`get_preview` for a live surface, `get_preview_bitmap` for
a picture), with its own `PreviewContext`, and so its own `LauncherIconProviderImpl`, icon factory
and `IconCache`. `recreatePreviewRenderer` runs on the main thread inside the constructor (the
constructor waits on it), before any icon loads.

- **Blur.** The picker draws the wallpaper on its own `SurfaceView` under the launcher's. The
  preview's `ViewRootImpl` surface gets `setBackgroundBlurRadius`, the launcher's home radius
  (`max_depth_blur_radius_enhanced` × strength) × preview width / screen width, and the compositor
  blurs the picker's wallpaper inside the card's corners. A bitmap preview has no wallpaper under
  it; the picker blurs its own copy with a `RenderEffect`.
- **Previewing a pack.** The request's `ple_icons_preview_pack` is remembered against the
  renderer, then against its `mPreviewContext` in `recreatePreviewRenderer`. The icon hooks look
  up `IconProvider.mContext` (and `BaseIconFactory.context` for the themed pass). A preview writes
  its icons to the shared icon database with its own freshness token, so the home screen
  regenerates them on its next load; nothing wrong is ever shown.
- **Gotcha: `get_preview_bitmap` never releases its renderer.** Stock leaves a surface host,
  a preview context and a `preview-<uuid>.xml` behind per call. For requests carrying the key,
  `mLifeCycleTracker.executeAllAndDestroy()` is posted to the main thread after the picture is taken.
- **Gotcha: a stopped launcher defers its icon rebind.** A pack applied while Wallpaper & style
  is in front reloads at once, but the home screen's `BubbleTextView.setIcon` calls arrive about
  0.8 s after home resumes, and while stopped the decor view is INVISIBLE, so `isShown` is false.

### Not fixed: the flash before screen off

Sleeping from the unlocked screen (double tap, status bar double tap, power key, from any app)
can dim everything by about 15 to 20% for a few frames, come back to full for one frame, then
play SystemUI's reveal. Neither SystemUI nor the launcher draws it:

- `LightRevealScrim` stays at amount 1.0 through the gap, and SystemUI's `SceneWindowRootView`
  stays INVISIBLE until about 68 ms in, after the dim has started;
- it happens from Settings too, with no launcher on screen;
- about 64 ms after "Going to sleep", system_server creates a `ColorFade` surface: the display
  policy is OFF until the doze dream starts, so `DisplayPowerController` starts the screen-off
  cool-down fade, then dismisses it when the policy becomes DOZE with the screen on for SystemUI's
  unlocked screen off animation.

A fix belongs in system_server (`DisplayPowerController`), which this module is not scoped to, or
in an overlay setting `config_displayColorFadeDisabled`.

## Dock (Android 17 QPR1, launcher 907, verified September 30, 2026)

Hooks, both cold:

```
com.android.launcher3.Hotseat
  public void setInsets(Rect)          // on attach and every profile change; the dock is remembered weakly and shown or hidden
com.android.launcher3.deviceprofile.parser.DisplayOptionSpec
  public DisplayOptionSpec mapTypeIndex(boolean, boolean)   // only while a count is chosen
```

- **Hiding.** `CellLayout.mShortcutsAndWidgets` of the hotseat is set INVISIBLE. The search bar
  (`search_container_hotseat`) is a sibling and stays. The launcher's own
  `Hotseat.isValidDropTarget` already returns false when that container is not VISIBLE, so drops
  are refused with no extra hook. Device: a drag of a workspace icon onto the hidden dock went back
  to its cell; a tap there launched nothing; the four hotseat rows were unchanged in
  `launcher_4_by_6.db`. Live change: the preference listener posts to the remembered hotseat.
- **Taskbar.** Nothing is hidden when `DeviceProfile.deviceProperties.taskbarConfiguration.isTaskbarPresent`,
  because the taskbar mirrors the hotseat and its morph home would land on invisible icons.
  Verified with Taskbar only on: the container stayed VISIBLE with the setting on.
- **Count.** `InvariantDeviceProfile.initGrid` sets `numDatabaseHotseatIcons` from the grid's own
  `DisplayOptionSpec.numShownHotseatIcons`. `DeviceProfileBuilder.build()` takes a copy from
  `mapTypeIndex` (which always returns `copy$default`), and the count is written into that copy
  only, so the database capacity never moves. This is required: a smaller capacity deletes every hotseat row
  whose `screenId` does not fit (`LoaderCursor` at load, verified below; `GridSizeMigrationLogic.migrateHotseat`
  does the same during a grid migration), so raising the capacity would lose apps when the module is removed. Only counts below the grid's are offered.
  Shown below capacity is a stock state (a foldable's outer dock); rows at hidden ranks are not
  bound and are kept. Device: 4 → 3 reflowed the dock to three evenly spaced icons, Camera (rank 3)
  kept its row, and System brought it back.
- **More icons than the grid's (shipped with a move-to-Home guard, verified September 30, 2026).**
  `InvariantDeviceProfile.initGrid` is hooked while a count is chosen: the grid's own capacity is
  recorded and raised to the count. Any lowering (slider, Reset all tweaks, import) goes through the
  `home_dock_icons` preference listener, which takes the bound `ItemInfo`s at slots past the new
  count and writes each to the first free Home cell (`Workspace.getScreenIdForPageIndex`,
  `CellLayout.isOccupied`, `mCountX`/`mCountY`) with `ModelWriter.modifyItemInDatabase(item, -100,
  screen, x, y, 1, 1)`, then `LauncherModel.forceReload`. Device: 5 icons applied; Journal pinned at
  slot 5; the slider back to 4 named Journal, Cancel left the count at 5, Move put Journal at
  page 0 cell (0, 1) and it survived the restart; Reset all tweaks did the same. The favorites
  count stayed 43 throughout. The first experiment, below, is why the guard exists.
- **Live, 1 to 7 icons (verified October 1, 2026).** `InvariantDeviceProfile.onConfigChanged()` is
  the launcher's own path for a grid picked in Wallpaper & style: it re-runs `initGrid`, compares
  `toModelState()` (which holds `numDatabaseHotseatIcons`) and calls every `onIdpChanged(modelChanged)`,
  so a new count rebuilds the profiles and rebinds with no process restart. The capacity and count
  hooks read the setting on every call (cold: once per grid or profile build). Past what fits,
  `DeviceProfileBuilder.build` answers a negative `HotseatProfile.borderSpace` (-7/-39/-62 px at 6/7/8
  icons on the 1149px dock) and the cells overlap; it is held at 8dp, so
  `CellLayout` cells tile at `(width - gap*(n-1))/n`, and each dock `BubbleTextView.mIconSize` is set
  to its cell (then `setIcon` again) at `CellLayout.addViewToCellLayout`. Suggested apps are kept and
  re-bound in place (`PredictedAppIcon.applyFromWorkspaceItemWithAnimation`), so the whole dock is
  refitted after each rebuild, and a `PredictedAppIcon`'s ring size (`mNormalizedIconSize`,
  `updateRingPath`/`updateShapePath`) is scaled with it. Device, launcher pid unchanged throughout:
  7 icons at 143px cells with three suggestions ringed; 6 at 171px; 5 at 198px; 1 centred; Journal
  pinned at slot 6 moved to Home on 6 → 5; 4 → 1 named WhatsApp, Chrome and Camera and moved them to
  page 0 row 1; back to 4 restored the stock 198px icons at 317px steps.
- **Hidden dock row and Move to Home screen (verified October 1, 2026).** `initGrid` sets
  `numRows` from the grid option and then builds every profile itself (`newDPBuilder`, then
  `build`), so the extra row is added at the first `newDPBuilder` of each `initGrid`; adding it after
  `initGrid` left 7 rows squeezed into 6 rows' height. `DeviceGridState(InvariantDeviceProfile)`'s
  `mGridSizeString` is rewritten to the grid's own rows, or the launcher's "strictly taller grid"
  migration moves every item down a row (logged "Migration is not needed" throughout). Each profile
  built with the dock hidden and no taskbar loses the hotseat `cellHeightPx` from
  `HotseatProfile.barSizePx` (567 → 344px) and `workspacePadding.bottom` (582 → 359px); the search
  bar is placed from the bottom and stays. A grid rebuild re-shows the icon container through
  `Hotseat.resetLayout`, so hiding is re-applied after it. Showing the dock reads every Home screen
  item from `LauncherModel.mBgDataModel.itemsIdMap` (under its lock, so Mode-hidden pages count) and
  moves those reaching the extra row. Device: Journal dropped in row 7 (`cellY=6`) moved to (0, 1) on
  Show dock, live, same pid; Move to Home screen off at 3 icons kept Camera pinned at slot 3 with
  `home_dock_kept=4` through a restart, and 4 showed it again; on, 4 → 3 moved Camera with no prompt.
- **Profiles built before the row was added (Pixel 11 Pro, December 6, 2026).** On a fresh launcher
  process the Home screen's own profiles were built on the main thread from a grid neither
  `initGrid` nor `newDPBuilder` had passed through this process yet; the row was added to that
  same grid later, by the loader thread's `initGrid`. The live profile then read `numRows=7` with
  the stock `barSizePx=567`, `workspacePadding.bottom=572` and `cellLayoutHeightSpecification=2004`,
  so the CellLayout (206-2212) gave each row 248px for 295px cells and clipped every label. The row
  is now also added from the `DeviceProfileBuilder.build` hook, through the builder's `inv`, before
  the profile is built: CellLayout 206-2434, `cellLayoutHeightSpecification=2217`, labels whole,
  items in the same cells.
- **First experiment, without the guard.** An experimental build raised
  `numDatabaseHotseatIcons` to 5 after `InvariantDeviceProfile.initGrid` and the shown count to 5.
  The launcher logged "Migration is not needed" (a hotseat-only change does not trigger
  `GridSizeMigrationLogic`); the dock laid out five icons with `borderSpace=39` in a 1149px bar,
  the fifth slot took a Google prediction, and an app dropped there was stored at `screen=4` and
  survived a restart. Going back to a capacity of 4 then deleted that row at the next load:
  `LoaderCursor: Error loading shortcut ItemInfo(id=46 …)` (position out of bounds). Removing,
  disabling or resetting the module is the same capacity drop, so a pinned fifth app is lost with no
  chance to move it. Not shipped for that reason. Device data was restored from a full backup.
- **Not done, and why.** Two rows: hotseat rank is `screenId` with `cellY = 0` across the model,
  migration and prediction code, so it is not offered. Icon size, spacing, a dynamic background and
  "use freed space" would need hotseat metrics recomputed inside `DeviceProfileBuilder.build()`
  (workspace padding and the search bar offset are derived there); not attempted. Suggested apps
  are the stock Home settings switch and are not duplicated.

## Grid & size (Android 17 QPR1, launcher 907, verified October 1, 2026)

Hooks, all cold:

```
com.android.launcher3.deviceprofile.parser.DisplayOption
  public static DisplayOption parseWeightedPredefinedDisplayOption(LauncherDisplayInfo, String, boolean, int)
      // initGrid's grid pick; parses device_profiles afresh each call, so its GridOption can be written
com.android.launcher3.responsive.ResponsiveCellSpecsProvider$Companion
  public static ResponsiveCellSpecsProvider create(ResourceHelper)        // icon size
com.android.launcher3.responsive.ResponsiveSpecsProvider$Companion
  public static ResponsiveSpecsProvider create(ResourceHelper, ResponsiveSpecType)   // gutters, type Workspace
com.android.launcher3.deviceprofile.parser.DisplayOptionSpec
  public DisplayOptionSpec mapTypeIndex(boolean, boolean)                 // All apps columns, per profile copy
com.android.launcher3.InvariantDeviceProfile
  void initGrid(String)                                                   // numDatabaseAllAppsColumns
com.android.launcher3.model.GridMigrationOption$Companion
  public static GridMigrationOption from(int, int)                        // null for any non-Google size
com.android.launcher3.model.GridMigrationOption
  public boolean canMigrate(GridMigrationOption, boolean)
com.android.launcher3.model.GridSizeMigrationLogic
  void migrateGrid(DeviceGridState src, DeviceGridState dest, DatabaseHelper, SQLiteDatabase srcDb, QuickstepModelDelegate)
```

- **Where the grid comes from.** `initGrid` copies `numRows`, `numColumns`, `dbFile`,
  `numSearchContainerColumns` and the `DisplayOptionSpec` from the picked `GridOption`, then builds
  every profile. The phone profile is responsive (`isScalableGrid=true`, `spec_handheld_workspace_4_col`):
  start/end padding and gutter are shares of the available space and the cell is the remainder, so
  any column/row count tiles without overlap; the icon comes from `spec_handheld_workspace_cell_4_col`
  (`iconSize` fixed dp) and `DeviceProfileBuilder.build` shrinks it to the cell
  (`IconSizeSteps.getIconSmallerThan(cellWidth)`, `CellContentDimensions.resizeToFitCellHeight`).
  All apps' cell spec is `spec_all_apps_cell_match_workspace` (`matchWorkspace`), so it follows.
  `DisplayOption.iconSizes` sets `iconBitmapSize` (icon bitmap resolution); it is scaled with the
  icon size so larger icons stay sharp.
- **Grid option only for initGrid.** `createDeviceProfileForSecondaryDisplay` calls the same parse
  with a null grid name; it is left alone. A grid is changed only when the display's device type is
  phone (0), not `isFixedLandscape` and not `mIsDualGrid`.
- **Database and migration.** `ModelDbController.getOpenHelper` opens the database named in
  `LauncherPrefs.DB_FILE` (`migration_src_db_file`); `attemptMigrateDb` compares that state with
  `DeviceGridState(idp)` and, when `GridMigrationOption.from(src)` and `from(dest)` are non-null and
  `canMigrate`, opens the destination and runs `migrateGrid`, which copies the source `favorites` into
  the destination (as `favorites_tmp`, or `favorites` with a `cellY` shift for a strictly taller grid)
  and places items with `solveGridPlacement`. The source database is only read. `from` knows only
  2x2, 3x3, 4x4, 4x5, 4x6, 5x5, 5x6, 6x5, 8x3 and 7x3; for anything else `attemptMigrateDb` logs
  "Cannot migrate" and **keeps the old database open under the new grid**, so `LoaderCursor` deletes
  what lies outside it. The module answers `GridMigrationOption$FourByFour` for its own sizes (sizes it
  applied this process, plus the size in `migration_src_workspace_size` when `migration_src_db_file` is
  one of its databases) and makes the following `canMigrate` on that thread true.
- **What migration drops.** `solveGridPlacement` resizes each item to `minSpanX`/`minSpanY` and drops
  one whose smallest span exceeds the grid; settings refuses such a grid by name first. Items that
  do not fit a page go to new pages after the last. Items present in the destination already keep
  their cells (diff by entry), which is why returning to `launcher_4_by_6.db` restored the original
  layout exactly.
- **Check and rollback.** After `migrateGrid`, distinct (itemType, intent/provider, desktop/dock/
  folder) keys of the source must all be in the destination. If not, `DeviceGridState.writeToPrefs`
  writes the source state back, the columns/rows settings go back to the source's size, and the
  rebuild finds "Migration is not needed" and reopens the untouched source database.
- **Preview.** `LauncherCustomizationProvider.getProxy` requires `BIND_WALLPAPER`, the launcher's
  `GRID_CONTROL` permission or a signature in its allowlist, even for an in-process `ContentResolver`
  call. The page asks `LauncherComponentProvider.get(context).getGridCustomizationsProxy().call(
  "get_preview_bitmap", null, extras)` directly, the object the provider hands permitted calls to.
- **Live.** Every change posts one `InvariantDeviceProfile.onConfigChanged` per main-loop turn (a
  Restore defaults writing six keys rebuilds once). A new `dbFile` changes `toModelState`, so the
  model reloads and migrates; icon size and spacing rebuild the profiles.
- **Measured on Pixel 8 Pro (1344x2992, 480 dpi, 4x6):** `cellLayoutWidthSpecification` 1287,
  `cellLayoutHeightSpecification` 2181, `cellLayoutPaddingPx` 32, gaps 49 x 37 px, `iconTextSizePx` 42;
  with Relaxed gaps (x1.25), 48dp cells and one label line this offers 3–6 columns and 3–8 rows; All
  apps 3–6 columns.

## App labels (Android 17 QPR1, launcher 907, verified October 13, 2026)

```
BubbleTextView.applyIconAndLabel(ItemInfoWithIcon)
  ... setContentDescription(info.contentDescription)          progress level 100
  applyLabel(info.title, info.contentDescription, isInactiveArchive, isDisabled)
      setText(title); contentDescription only reworded when disabled
BubbleTextView.applyFromApplicationInfo(AppInfo) / applyFromWorkspaceItem / applyFromItemInfoWithIcon
  applyIconAndLabel(info); setItemInfo(info)  (tag set AFTER the label); applyDotState(info, false)
BubbleTextView.applyDotState(ItemInfo, boolean)   rewrites the description from info.contentDescription
                                                  or info.title ("X has 1 notification")
BubbleTextView.mDisplay   iconDisplay: workspace 0, all_apps 1, folder 2, widget_section 3,
                          shortcut_popup 4, taskbar 5, search_result_tall 6, _small 7,
                          prediction_row 8, search_result_app_row 9, _inline 10
AlphabeticalAppsList.addAppsWithSections(int, List)   builds every drawer list; renamed apps are moved to
                                              their places in that List first (DrawerOrder.move)
AppInfoComparator.compare(AppInfo, AppInfo)   (called, not hooked) appTitle if non-empty else title, LabelComparator,
                                              then componentName, then user
AppsListData.<init>(AppInfo[], int)           every publication of the drawer's apps (loader,
                                              ModelTaskController.bindApplicationsIfNeeded, ...);
                                              the AppInfo objects are the model's own, not copies
AllAppsList.add                               sectionName = mIndex.computeSectionName(title)
AlphabeticIndexCompat(LocaleList).computeSectionName(CharSequence)
SearchSession.query(Query, Executor, Consumer<List<SearchTarget>>)   app search, answered by ASI (before CP4A.261205)
ActivityAllAppsContainerView.setSearchResults(ArrayList, boolean)    every search path's results; renamed apps added here
o4.d(ItemInfo) (fallback search)              SearchTarget.Builder(1, "icon", "APPLICATION:<user>:<pkg>:<cls>")
                                              .setPackageName.setUserHandle.setExtras({"class": cls})
StringMatcherUtility.matches(String, String, StringMatcher)
```

- The tag is set after the label, so the item comes from `applyIconAndLabel`'s argument and is
  passed to `applyLabel` through a per-thread slot (the taskbar binds on its own thread).
- `ItemInfo.getTargetComponent()` allocates an `Optional` and a lambda; the feature reads
  `AppInfo.componentName`, else `getIntent().getComponent()`, else `mComponentName`.
- Only `itemType == 0` (application) is renamed; deep shortcuts (6) keep their own label.
- `applyLabel` sets the description only for a disabled app, and `applyDotState` rewrites it after
  every bind and dot change, so the description is set after `applyLabel` and again after
  `applyDotState` (replacing the app's own description inside the launcher's dot wording).
- The stock global `pref_workspace_items_label_hidden` (`LauncherPrefs.WORKSPACE_ITEMS_LABEL_HIDDEN`)
  is written by `LoaderTask` only on desktop and feeds `WorkspaceProfile.isItemsLabelHidden`, which
  sizes cells without a label line. Home settings on a phone has no row for it.
- The search service never sees the custom name. A result built like the launcher's own fallback
  app result, put at the head of the list, renders as an ordinary app icon result and launches.
- **Search moved off `SearchSession.query` (Pixel 11 Pro, `CP4A.261205.008.B2`, December 6, 2026).**
  The launcher now asks the Google app through a connector (`ConnectorProvider` logs "Sending new
  GetSearchResultsRequest."; obfuscated `y8.u.b(Query, allapps.e0, y8.w)`), so `SearchSession.query`
  is never called and renamed apps stopped surfacing. The module now adds them at
  `ActivityAllAppsContainerView.setSearchResults(ArrayList, boolean)`, which every search path ends
  in: the typed text from `mSearchUiManager.getEditText()`, the app from `mAllAppsStore.mApps`
  (matched to its label entry by component and user), put first as
  `new BaseAllAppsAdapter$AdapterItem(2)` with `itemInfo` set (the launcher's own on-device app
  entry). An app the service already returned (an application-typed `SearchTarget` of that package,
  or an entry with that `AppInfo`) is not added twice; apps hidden from the drawer are skipped.
  Device: "tick" (Clock renamed Tick) showed Tick first and launched DeskClock; "clock" showed one
  Tick, the service's own result.

### Long-press menu (Compose popup, 907)

```
PopupControllerForAppIcon.show(View)
  getSupportedShortcuts(item) -> SystemShortcut -> PopupItem(iconResId, StringContainer, Function0, PopupCategory)
  PopupContainerWithArrow.showComposePopup(int deepShortcutCount, List<PopupItem>)
PopupContainer.itemInfo                         the item the menu is for
PopupMenuItemsKt.SystemShortcutMenuItem         casts label to StringContainer$ResourceString
```

- The menu renders only `StringContainer$ResourceString(resId)`: a proxy `StringContainer` crashed
  the launcher with a `ClassCastException` (R8 knows one implementation). The row uses the
  launcher's own `string/folder_hint_text` ("Edit Name", translated) and
  `drawable/material_ic_edit_black_24dp`; the action is a proxy of the constructor's third
  parameter type (a shrunk `Function0`).
- Pause app is found by its label's `resId` (`string/pause_app_label`); the row goes after it, or
  last when the app has no Pause app.

## Modes page previews (Android 17 QPR1 `CP3A.261005.005`, launcher 907, verified October 20, 2026)

```
LauncherComponentProvider.get(Context).getGridCustomizationsProxy()
  Bundle call("get_preview_bitmap", null, Bundle)     // "workspace_page_id": one page; "image": the picture
PreviewSurfaceRenderer(Context, RunnableList, Bundle, int, boolean bitmap)
  RunnableList mLifeCycleTracker                       // executeAllAndDestroy() lets the preview go
```

Each page is drawn the way Wallpaper & style asks for its picture, one page per request, on a worker
thread: the launcher answers by building the preview on its main thread while the caller waits.
Awake, a page takes 430–720 ms. `get_preview_bitmap` never releases its preview (surface, context,
preferences); the request carries a marker and the constructor hook remembers that renderer, so it is
released once its picture is taken.

### The wallpaper behind a page

The launcher holds no `READ_WALLPAPER_INTERNAL`, so it cannot read the wallpaper file, and its own
preview draws no wallpaper. Wallpaper & style holds that permission, and the launcher holds
`com.google.android.apps.wallpaper.permission.RECENT_WALLPAPERS_PROVIDER`, the permission of its
`RecentWallpapersProvider` (`com.google.android.apps.wallpaper.recents`). The module answers its own
`call` method there, `ple_home_wallpaper`, for the launcher, the shell and root only:

```
WallpaperManager.getWallpaperFile(FLAG_SYSTEM)                       // null for a live wallpaper
WallpaperManager.getBitmapCrops(List<Point>, int, boolean)           // hidden; [display], FLAG_SYSTEM, false
BitmapRegionDecoder.decodeRegion(crop, inSampleSize)  → JPEG 90, ≤ 1400 px tall
```

- **Gotcha: providers are published before `Application.onCreate`.** Hooked from the application, the
  launcher's first call after Wallpaper & style started cold arrived before the hook and got null.
  The hook is installed when the package loads.
- `/data/system/users/0/wallpaper` is already cropped to `mCropHint`; the display's crop inside it
  (owner's: x 618–2635 of 2635, two screens wide) is what the home screen scrolls across. Shell test:
  `su -c 'content call --uri content://com.google.android.apps.wallpaper.recents --method ple_home_wallpaper --extra width:i:1344 --extra height:i:2992 --extra max_height:i:1400'`.
- A page sits at `i / (max(n, 4) − 1)` across that crop, mirrored for right-to-left, where `i` and
  `n` count the pages home shows with it: its Mode's pages, or the ordinary ones
  (`FocusPlan.shownWith`). `mWallpaperXStep` reads 1/3 even with one page: Launcher3's minimum
  parallax span is 4. Verified with Work on (one page, offset 0) and a two-page ordinary home
  (`mWallpaperX=0.333` on page 2).
- Home zooms the wallpaper in by `config_wallpaperMaxScale` (1.1) less its resting depth (0.15 at 50%
  blur → 1.085), about the screen's centre; the preview does the same, then blurs at home's radius.

### Gotcha: the display capture this replaced

The wallpaper used to be photographed with `ScreenCapture` while the launcher's surface was at alpha
0. That drops the launcher's window focus (`input_focus … reason=NOT_VISIBLE`), so the home screen
blanked for about 160 ms six seconds after every return home, and a picture checked against window
focus was always thrown away. The hidden frame was also still blurred (σ ≈ 20). Don't capture the
display for this again.

## Gotcha: a pre-draw listener outlives its view (verified October 20, 2026)

`view.viewTreeObserver.addOnPreDrawListener` on an attached view registers with the **window's**
observer, which outlives the view. When the launcher recreates itself (theme or dark mode change),
its old Overview row and Recents cards detach, but a listener left on the observer keeps them, and
their activity, alive: `meminfo` Activities went 1 → 3 after two recreates. The heap was dumped from
inside the launcher (`Debug.dumpHprofData`; the launcher is not debuggable, so `am dumpheap` is
refused), converted with `hprof-conv`, and walked from the GC roots. Every listener on a launcher or
picker view now removes itself in `onViewDetachedFromWindow`, where the window's observer is still
reachable, and registers again on attach.

## Widget stacks (Android 17 QPR1 `CP3A.261005.005`, launcher 907, read from the DEX October 22, 2026)

```
LoaderTask.loadAllSurfacesOrdered
  AppWidgetHost.getAppWidgetIds(); "Deleting widget not found in db: appWidgetId="   ghost-widget sweep
LoaderCursor.checkAndAddItem                      GridOccupancy.isRegionVacant, else ") already occupied" -> deleted
ModelDbController.getNewScreenId()                SELECT MAX(screen) FROM favorites WHERE container = -100 AND screen >= 0, + 1
PopupControllerForExtraHomeScreenItems.show(View) every widget long press: PopupDataRepository.getAllSupportedPopupActions
  PopupContainer.showPopupData(int, List<PopupData>) -> showComposePopup(int, List<PopupItem>)   no empty check
PopupContainer.originalView, itemInfo
LauncherAppWidgetHostView.onInterceptTouchEvent   DOWN: dragLayer.requestDisallowInterceptTouchEvent(true) when mIsScrollable;
                                                  mLongPressHelper.onTouchEvent(ev)
Launcher.mItemInflater: ItemInflater.inflateItem$default(inflater, info, null, 6)   as LauncherAccessibilityDelegate.bindItem
WorkspaceLayoutManager.addInScreen(View, int container, int screenId, int x, int y, int spanX, int spanY)
CellLayout.removeView(View) unmarks the view's cells; markCellsAsOccupiedForView(View)
ModelWriter.modifyItemInDatabase(ItemInfo, int, int, int, int, int, int)   sets the item's fields, writes on the model thread
```

- There is no stock widget stack on this launcher and no launcher string for one. Both stock
  routes to a widget that is in the database but not shown destroy it: an `appWidgetId` bound to the
  launcher's host with no row is deleted at load, and an overlapping row is deleted by
  `checkAndAddItem`. So every member stays a real row in a cell of its own. The member on show sits
  where the stack is; each other one sits alone at (0,0) of a page of its own, with an id taken as
  one above every page in the model, so the next page anyone makes (`getNewScreenId`) is above it.
- Those pages are hidden by the Modes pages bind filter (`FocusHomeFeature`), which already filters
  the one call that hands over the whole workspace and the incremental `bindItems`, and keeps new
  apps off pages it reserves. `WidgetStacks.onBind` runs first in that filter with the full item
  map, and only hides a page that holds exactly the one member it expects. Without the filter (Modes
  pages unavailable, Safe Mode, module removed) the pages show, one widget each.
- Swiping moves widgets with the same calls a drag between pages makes: the incoming view is placed
  over the stack's cells with `addInScreen(view, -100, screen, x, y, spanX, spanY)` (which does not
  touch its `ItemInfo`), and on commit the outgoing view is removed (`removeView` unmarks the shared
  cells, so the incoming view's are marked again) and both rows are moved with
  `modifyItemInDatabase`. The outgoing view is kept detached for the next swipe, so the holder's
  view for that `appWidgetId` is reused rather than inflated again; the cache is dropped at each bind.
- The long-press menu is the Compose menu App labels uses. Rows are added at `showComposePopup`,
  on `PopupContainer`'s own method (the widget menu is not a `PopupContainerWithArrow`), with the
  category of the last stock row, or `PopupCategory.SYSTEM_SHORTCUT_FIXED` when a widget has none.
  Their text is answered by `StringContainer$ResourceString.getText` for those two label objects
  only; the resource id they carry (`gadget_setup_text`) is never shown.
- The swipe is vertical. Down on a stack holds off the drag layer's own controllers as the
  launcher does for a scrollable widget, so swiping up on a stack does not open the app drawer.
  The gesture is taken only past the touch slop and only when no view under the finger can scroll
  that way; the widget then gets `ACTION_CANCEL` from the normal intercept path.

### Not done

- Auto-rotate; a resize that checks every member: the stack's span is the member on show's, and a
  member shown after a resize takes that span (and is told it, `WidgetSizeHandler.updateSizeRanges`).

### Fixes (December 18, 2026, read from the DEX of the installed launcher, run on the Pixel 8 Pro)

```
DropTarget$DragObject.dragInfo                      PendingAddWidgetInfo for a widget dragged from the picker
Workspace.acceptDrop(DragObject)                    forced true while a widget is armed over a stack
Launcher.addToWorkspace(ItemInfo, boolean, Consumer) -> LauncherAccessibilityDelegate.addToWorkspace
LauncherAccessibilityDelegate.findSpaceOnWorkspace(ItemInfo, int[])
WorkspaceLayoutManager.EXTRA_EMPTY_SCREEN_IDS       IntSet
```

- The widget picker is its own activity (`QuickstepWidgetPickerActivity`) and drags through system
  drag and drop (`BaseItemDragListener`, `WidgetPickerDragItemListener`), which presets
  `deferDragViewCleanupPostAnimation`. `DragController.endDrag` skips `callOnDragEnd` while it is set,
  so a drop that runs no animation must clear it, or the launcher stays in the drag (seen: stuck on
  Cancel until restart).
- `addToWorkspace` adds only when its own `goToState(NORMAL)` animation succeeds; starting another
  state change cancels it and nothing is added.
- Right after the drag the drag's extra empty page is still there; `findSpaceOnWorkspace` picks it and
  `ItemInfo.onAddToDatabase` throws `Screen id should not be extra empty screen: -201` on the loader
  thread, which kills the launcher (seen once, layout unharmed). The add now waits until the space it
  would use is not in `EXTRA_EMPTY_SCREEN_IDS` (100 ms steps, 3 s at most).
- Device: a contact widget dragged from the picker onto the Tasks stack joined it at 4x3 on a hidden
  page (`50,63,64`); removed again with Edit stack → Remove widget. Smart rotate with no times set
  moved the Calendar stack to Tasks at 19:09 (evening). Seven sideways swipes kept the stored state
  and the screen in step. Not run: the early-dots case (no Mode page switch could be triggered from
  adb) and a reproduction of the vanishing stack (fixed from the code path, not from a repro).

### A widget with a setup screen joining a stack (December 22, 2026)

- `Launcher.completeAddAppWidget` places a widget whose setup activity is still to run; joining the
  stack there took the view off its page, and the launcher's own finish then threw a
  `NullPointerException` on `CellLayout.mDropPending` (the exit info of the restart). `PendingJoin`
  now waits for the add that follows the setup screen.
- The launcher is not resumed yet at that point and settles on page 0 as it comes back, so the stack's
  page is snapped to at once and again after 400 ms.
- Device (EXECUTED 2026-12-22, Pixel 8 Pro): Tasks with its account pick joined from the menu and by a
  drag from the picker, on the same launcher process; a cancelled setup left no database row (an
  empty resize frame stayed on screen; not checked against the stock launcher). A Battery widget
  dragged from the picker onto a plain widget made a stack. Reordering in Edit stack moved only the
  two rows. The layout was compared with its copy from before the tests: 37 items, no difference.

### Dropping a widget on a widget (added October 23, 2026)

```
Workspace.onDragOver(DragObject)
  setDropLayoutForDragObject -> mDragTargetLayout; findNearestArea -> mTargetCell
  ShortcutAndWidgetContainer.getChildAt(x, y) -> mDragOverView; within getFolderCreationRadius: folder modes,
  else setDragMode(0) and the reorder alarm (mReorderAlarm, cleanupReorder cancels it)
Workspace.setCurrentDropLayout(null)   reverts the old layout's temporary reorder, fades its drop outline
Workspace.acceptDrop                   true at once for a drag that started on the workspace
DragController drop: onDragExit (dragComplete = true) -> acceptDrop -> onDrop -> source.onDropCompleted
Workspace.onDropCompleted(target == this, success)   removes nothing; getViewByItemId(original id)
Workspace.onDrop                       DragView.detachContentView(...) before re-adding the widget;
                                       DragLayer.animateViewIntoPosition(DragView, View, int, Workspace);
                                       StateManager.goToState(NORMAL ...) leaves the drag state
CellLayout.getShortcutsAndWidgets()    inlined away; field mShortcutsAndWidgets
```

- `StackDrop` takes the folder path's place for widgets: with the dragged widget's visual centre
  anywhere over another home screen widget, `onDragOver` sets drag mode 0 and the
  current drop layout to null once (no reorder, no outline, items back), shrinks the widget under it
  to 92% and gives `GESTURE_THRESHOLD_ACTIVATE`; moving off gives it back to the launcher
  (`..._DEACTIVATE`). `onDragExit` keeps the hold only when `dragComplete`; `onDrop` then detaches
  the drag view's content back to its cell, stacks the widget at the target's size, lets the drag
  view fly into the target, and goes to `NORMAL`. `onDragEnd` lets go of any hold.
- A first build held only over the inner 70% of a widget. On the device the launcher's reorder
  alarm fired while the drag crossed the outer band, pushing the widget away before the centre got
  inside it, so the whole widget counts now.
- Only drags that started on the home screen (`mDragInfo` set), of a widget not itself in a
  stack, onto a widget whose size the dragged widget's app allows (`ItemInfo.minSpanX/Y`).
- The stacked widget takes the target's span and its app gets `updateSizeRanges`, as after a
  resize. Add to stack in the menu now offers every widget on the home screen it fits.
- Device (October 23, 2026, backup taken first, layout restored after, md5 equal): Tasks stretched
  to 4x3 with the stock handles, Calendar (4x2) dragged onto it: Tasks shrank under the drag, the
  drop flew Calendar into Tasks and left the drag state, `widget_stacks` = `1;0:51,50`, Calendar's
  row moved to its own page as 4x3 and swiping showed it laid out at 4x3 (four days of events).
  Launcher restart kept the stack; no `already occupied` / `Deleting widget`; ids still bound.
  Not run: dragging off a held widget, dropping a widget whose app cannot go that small.
- Velocity-matched settle (the settle is a fixed 380 ms spatial spring), a predictive-back aware
  editor (Edit stack uses this module's dialogs), and accessibility actions on the stack itself
  (Edit stack → Show is the non-swipe way).
- When the widget on show is removed, the stack comes apart at the next bind and the others show
  on their own pages, rather than the next one taking its place.
- A page a stack frees (switch off, Remove from stack, Unstack) is an ordinary page, so while a
  Mode with its own pages is on, that Mode hides it like any other ordinary page; it shows once the
  Mode is off (or with "show the ordinary pages").

### Verified on the device (October 23, 2026, Pixel 8 Pro `CP3A.261005.005`, launcher 907)

Owner's Calendar (made 4x2 with the stock resize handles for the test) and Tasks, on the Work
Mode's page, with a full launcher backup taken first and restored after:

- Long-press menu: **Add to stack** after the launcher's Remove; with no same-size widget it says so.
  **Edit stack** on the stack. Both drawn as launcher rows.
- Add to stack moved Tasks to its own page (screen 8, (0,0)), alone, nothing else moved; the page
  was not shown. `widget_stacks` = `1;0:50,51`.
- Swipe up on Calendar scrolled its event list (the stack yielded); swipe down at the list's top
  switched to Tasks; a held swipe showed both widgets clipped to the stack's cells and the dots;
  release past a third committed. Sideways swipes over the stack did not switch it.
- Launcher force-stopped: the stack and its hidden page came back; no `already occupied` or
  `Deleting widget` in the log; ids 131/132 still bound.
- Edit stack → List → Show switched without a swipe.
- Switch off + restart: both rows stayed valid (Calendar on screen 8, Tasks at the stack's cells),
  ids bound; switch on again: the stack came back and swiped.
- Found and fixed: `CellLayout.getShortcutsAndWidgets()` is inlined away on 907 (Add to stack listed
  nothing); the field `mShortcutsAndWidgets` is read instead. The resize frame stayed on screen
  after Add to stack took the widget away; floating views are now closed first
  (`AbstractFloatingView.closeAllOpenViews`), not yet re-run on the device.

### Feedback and the swipe's look (device, October 23, 2026)

- Neighbours are parked in the `ShortcutAndWidgetContainer`'s `ViewGroupOverlay`, not among its
  children, so reorder/occupancy/`mapOverItems` never see them. Kept INVISIBLE they got no content
  (a blank card slid in); kept VISIBLE at alpha 0 they load and are not drawn. The overlay never
  lays children out again: `forceLayout` on the whole tree, then measure/layout, at each swipe.
- The commit adds the incoming widget with `addInScreen` before the stack's anchor list names it,
  so the `addViewToCellLayout` hook skipped it (no dots, no parking after the first swipe); the
  commit now does both itself.
- Rounded clip: a `ViewOutlineProvider` round rect from the stack's top to bottom in the view's
  own coordinates, radius `system_app_widget_background_radius`; original provider restored after.
  Settle: `EMPHASIZED_DECELERATE`, 300 ms (the spring overshoot opened a gap).
- Dots: drawn in the Workspace overlay (content coordinates, so they scroll with pages) at
  `page.left + container.left + anchor.right + 6dp`; the page's own overlay cut them to the page
  and put them on the widget. Hidden while the page is scaled (drag), faded with the page.
- Verified: dots in the margin at rest; swipe both ways with the incoming widget's content
  showing during the slide and rounded cut edges; dots return after the switch; list still
  scrolls first. Not verified: the drop frame and the pulse (no second widget on the test page;
  the owner's two widgets were already stacked).

### The full feature (October 23, 2026; read from the DEX, then run on the device)

```
WorkspaceLongPressOptions.openWidgetPicker(Context)        static; starts the picker activity (or home with extra_open_widget_picker)
Launcher.completeAddAppWidget(int, ItemInfo, AppWidgetHostView, LauncherAppWidgetProviderInfo, boolean, boolean, Drawable)
Workspace.getWidgetForAppWidgetId(int)
Launcher.getActivityComponent().getItemDeleteHandler()      QuickstepBaseActivityComponent
ItemDeleteHandler.removeItem(ItemInfo, boolean deleteFromDb, String reason)
  LauncherAppWidgetInfo: bindItemRemoved, then ModelWriter.execute(deleteWidgetInfo(info, holder, reason))
ItemDeleteHandler.completeDelete(ItemInfo, String), prepareToUndoDelete(ItemInfo); field activityContext
ResizeManager (Compose resize frame AppWidgetResizeFrameCompose)
  fields widgetView, resizeConstraints (ResizeConstraints: minHSpan, minVSpan, maxHSpan, maxVSpan, cellCountX/Y)
  beginResizeSession(Edge, Edge), runAtomicResizeSession(Edge, int, Function0), finish()
LauncherWidgetHolder.startConfigActivity(BaseActivity, int appWidgetId, int requestCode)
LauncherAppWidgetHostView.onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo); View.performAccessibilityAction(int, Bundle)
```

- A widget picked for a stack is added by the launcher like any other (it binds it, runs its
  configuration, places it where there is room), then `completeAddAppWidget` hands its id and the
  module moves it into the stack. With no room on the home screen the launcher refuses the add and
  nothing joins.
- Deleting goes through `ItemDeleteHandler.removeItem`, which releases the widget id; the stored
  stacks are updated first. The launcher's own Remove on the widget on show is followed at
  `completeDelete` (after any undo has gone), where the next widget is moved into its cells.
- Resizing: before each resize session the frame's minimum spans are raised to the largest any
  member's app needs; when the frame closes, the waiting widgets are moved to the new span and told
  (`updateSizeRanges` on their parked views).
- Widget settings for a waiting widget: `startConfigActivity` with a request code the launcher does
  not handle (0x5157), so the result goes only to the widget's app.
- Device (October 23, 2026, backup taken first, layout restored after, md5 equal, the owner's
  widget ids still bound): on test widgets from the picker, Create stack → Choose from all widgets
  added Weather to Battery at Battery's 4x2 (`2;0:61@0,62@0`); Add widget added a third. Swipes up
  went 1 → 2 → 3 with the dots following; a swipe past the end stayed on the last widget. Edit stack
  listed the three with Move up/down and the one showing; Remove widget asked first, then deleted
  it (`2;1:61@0,62@0`). Restore standalone widgets reported one widget back and cleared the stacks;
  with no room on the stack's page it got a page of its own. Settings page rendered, Swipe sideways
  off.
- Found on the device: with no room on a page, the launcher puts the picked widget on a new page and
  moves to it; once the widget joins the stack that page is empty and stays on screen. Fixed:
  `Workspace.stripEmptyScreens` then `snapToPage` (the stack's page) after the join; re-run, the
  third widget joined with the stack's page kept on screen.
- Owner report after that pass: an up-and-down swipe on a stack could turn the page, and sideways a
  swipe could open the long-press menu. Up and down, only the drag layer was held off once the
  stack took the swipe, so `Workspace`'s paging still intercepted a slightly diagonal swipe
  mid-drag (its angle test runs from the down point) and cancelled it. Sideways, a swipe at either
  end was handed back to the home screen, which paged, and the stack never cancelled the widget's
  `CheckLongPressHelper` on that path (it cancels only when the finger leaves the widget). Fixed:
  once the stack takes a swipe every parent is held off (`requestDisallowInterceptTouchEvent` from
  the widget's parent), and sideways stops at the ends with the same give as up and down; the page
  turns from outside the stack.
- Found on the same device pass: a widget the launcher had placed for the picker came into the stack
  laid out two rows lower, over the icons there, while its row named the stack's cells.
  `WorkspaceLayoutManager.addInScreen` reuses a view's `CellLayoutLayoutParams` and sets
  `mCellX`/`mCellY`/spans, but not `useTmpCoords`; left true from the launcher's placement, the page
  lays the view out at `tmpCellX`/`tmpCellY`. Fixed: the stack clears `useTmpCoords` before
  `addInScreen` (optional contract).
- Device (October 23, 2026, backup taken first, layout restored after, md5 equal, the owner's
  widget ids and own stack still there): test stack Battery + Weather (+ YouTube search) from the
  picker. Sideways: next, past the last widget, past the first widget, and a 1.5 s slow swipe all
  stayed on the page with no long-press menu, the slow one switching. Up and down: back, a swipe
  about 30 degrees off vertical (switched, no page turn), past the end, slow past the end, slow
  back: all PASS. The YouTube widget added afterwards came in at the stack's cells.
- Not run: TalkBack actions, Swipe sideways, Smart rotate, resizing a stack, promotion after the
  launcher's own Remove. A widget whose info has no label (Photos People & pets before setup) shows
  as "Widget" in Edit stack.

## At a Glance (Android 17 `CP4A.261105.040.A1`, launcher 907, read from the DEX November 12, 2026)

At a Glance is not a workspace view any more. It is a model item made in memory:

```
z9.n.a(InvariantDeviceProfile) -> SmartspaceItemInfo     // obfuscated factory, not hooked
  new-instance SmartspaceItemInfo; ItemInfo.<init>()     // the subclass has no constructor
  itemType 14, container -100, screenId 0, cellX 0, cellY 0,
  spanX IDP.numSearchContainerColumns, spanY 1, id R.id.search_container_workspace
AppModule_ProvideSmartspaceItemFactory.get()             // the item set the loader adds
SmartspaceToggledTask (z9.u)                             // the stock switch: adds or removes it,
                                                         // moving items off row 0 of screen 0
com.android.launcher3.util.ItemInflater.inflateItem(ItemInfo, ViewGroup, int)
  instanceof SmartspaceItemInfo -> new SmartspaceViewContainer(BcSmartspaceView, uiSurface "home")
```

`GlanceFeature` hooks the complete bind (`WorkspaceBinding`) twice: at `PRIORITY_HIGHEST` to keep
the original item from the full model, at `PRIORITY_LOWEST` (inside the Mode filter) to add copies
to a second `MutableWorkspaceData`. Copies are allocated with `sun.misc.Unsafe.allocateInstance` and
every inherited instance field is copied, because the class has no constructor to call.

Observed on device: Home settings' At a Glance "Turn off" (home and lock screen) did not remove the
item; the launcher's own view and every copy switched live to the date alone. `GlanceFeature` still
binds again after `BgDataModel.removeItems` or `ModelCallbacks.bindItems` carries a
`SmartspaceItemInfo`, which is what `SmartspaceToggledTask` does when it adds or removes the item.

New apps: `WorkspaceItemSpaceFinder.findSpaceForItem(ArrayList itemsBeingAdded, int, int, IntSet,
WorkspaceItemCoordinates)` lays out each screen from `BgDataModel.itemsIdMap` plus `itemsBeingAdded`.
`GlanceFeature` hands it a new list holding the caller's items and the bound copies, so a copy's cells
count as taken; the caller's list is never changed.

Per-Mode placement: `focus_glance_<modeId>` = `all` | a screen id (an older `main` = the Mode's first page), won by `ModeOverrides` like the other
per-Mode keys. A change saved in settings binds again (`ModeOverrides.onGlanceChanged`); a change with
the Modes that are on rides the Mode pages feature's own bind.

Smartspacer (1.11.5, GPL-3; its `sdk-client` is Apache 2.0): its client grant is kept in its own
database, keyed by the calling package (`SmartspaceManager.checkCallingPermission`), not an Android
permission, so the launcher process could use the client SDK after the person approves it. Its
cards, complications, requirements and plugins have no API for launchers to change. Its Native
Smartspace setting replaces the system Smartspace service, which this launcher's own At a Glance
already reads, so no client SDK is bundled.

### At a Glance content (read from the DEX and tested on device, November 13, 2026)

```
com.google.android.systemui.smartspace.BcSmartspaceView
  onSmartspaceTargetsUpdated(List)                 // public; calls the next with a null Runnable
  onSmartspaceTargetsUpdated(List, Runnable)       // every view, home and copies; called on the
                                                   // main thread and on a background one
com.google.android.systemui.smartspace.w           // the card adapter
  l(List, Runnable)  keeps a target when featureType != 34 and (remoteViews != null, or
                     featureType == 1, or vb.b.a(templateData): templateType not 0 and not 8);
                     else logs "No card can be created for target"
```

`GlanceContentFeature` hooks the two-argument method and hands the view the system targets plus its
own (`GlanceTargets.merge`): cards as pages after the first (or, once `stock` is placed in
`glance_order`, the cards ranked before it ahead of every system page and the rest after them all), extras into the first free
`subtitleItem` / `subtitleSupplementalItem` of the first templated target (the date card, which is
`FEATURE_WEATHER` with template 1). The framework's `SubItemInfo.Builder.build()` throws "SubItem
data is empty" for an item with no text, icon or tap, so such items are left out. The accessibility
label "Page 1 of N" lags behind the pager after a refresh; the page dots are right.

Smartspacer add-ons check `callingPackage == "com.kieronquinn.app.smartspacer"`
(`sdk-plugin` `BaseProvider.verifySecurity`), and their providers need signature permissions
Smartspacer defines, so no other package can host them unchanged.

Calendar: Pixel Launcher holds neither `READ_CALENDAR` nor the right to observe the calendar
provider (`registerContentObserver` on `CalendarContract.CONTENT_URI` from the launcher threw
"Permission Denial: opening provider ... CalendarProvider2", measured on CP4A). Events come from the
module app's `glance.CalendarProvider` (launcher-only caller check, today and tomorrow, at most 512
rows); the launcher reads again on screen on and unlock. Pixel Launcher does hold
`PACKAGE_USAGE_STATS`, which the screen-time sources use in its own process.

Notifications (CP4A): `com.android.launcher3.notification.NotificationListener` keeps no static
instance and no change-listener list (`getInstanceIfConnected`, `addNotificationsChangeListener`
are gone). `NotificationFeed` hooks its `onListenerConnected`, `onListenerDisconnected`,
`onNotificationPosted(StatusBarNotification)` and `onNotificationRemoved(StatusBarNotification)`
once from `GlanceContentFeature`; the system binds that listener only while notification dots are on.

Widget card: a module `AppWidgetHost` with id `0x40000000 | (module package hash & 0xFFFFFF)` (never
Launcher3's 1024) captures each `updateAppWidget(RemoteViews)`; the card hands it to the framework
through `SmartspaceTarget.setRemoteViews`, which the card adapter keeps as its own page.
The adapter stretches those views over the whole pager page (`smartspace_card_pager`, 104 dp high on
CP4A, layout `smartspace_enhanced2`), and `BcSmartspaceView`, a `FrameLayout`, lays the page dots
(`smartspace_page_indicator`, inflated from a `ViewStub`, gravity bottom|start, 16 dp high on the
test phone) over the pager's bottom. So the card measures a live view on each of its layouts (ids by
name, once): it tells the provider the pager's width and height less the dots, and wraps the
widget's views in the module layout `glance_widget_frame` with that bottom padding. A launcher without
those ids measures the whole view and pads nothing.

Long-press menu (CP4A): `SmartspaceViewContainer` builds its menu (Dismiss, Settings, About this
content) as `PopupData` items and calls the static `PopupContainer$Companion.showForMenuItems(
ActivityContext, View, List, Rect)` with the page shown (a card inside the container) as the view.
`GlanceMenu` hooks that call, and only when the view sits inside the container adds one item ("Customize") built
with `PopupData(int id, int icon, StringContainer, PopupCategory, EventEnum, String, action)`: label
a `StringContainer$FixedString`, category, event and type copied from the menu's first item, icon the
launcher's `ic_palette` by name, id from `View.generateViewId()`. The action type is the declared type
of `PopupData.popupAction` (an obfuscated Kotlin `Function3`, `pd.f` on CP4A), implemented with a
`Proxy`; the launcher calls it as `invoke(activityContext, itemInfo, view)`, ignores the answer and
closes the menu itself. Settings preview: `GlanceContentFeature` publishes each list it hands a view
(`GlancePreview`, one identity check and a volatile write per call; a post only while the screen is
open), and `GlancePreviewView` draws it in the settings process, which is the launcher's. Its Try
mode asks the feature for the list at a chosen `GlanceMoment` (`GlancePreview.at`): the system's last
list merged with the sources whose When to show holds at that moment, without Hide after, built on
the main thread only while the preview is open; the home screen's views and state are untouched.

Phone sources (no hook, December 2026): `SystemMeter` gives Charging, Charging speed and Phone
temperature one background thread with one `ACTION_BATTERY_CHANGED` receiver, and Free storage the
same thread's screen-on receiver. `BATTERY_PROPERTY_CURRENT_NOW` and `computeChargeTimeRemaining` are
Binder calls, read every 5 s only while plugged in and the screen is on. The current's sign differs
between devices (Pixel 8 Pro, CP4A: negative while discharging, -121250 µA read), so only its size is
shown and only while `EXTRA_STATUS` is CHARGING; power is that current times `EXTRA_VOLTAGE`, the
battery side only. Phone temperature uses `PowerManager.addThermalStatusListener`; Connection
problems a default network callback (`NET_CAPABILITY_VALIDATED`, `NET_CAPABILITY_CAPTIVE_PORTAL`).
The new When to show conditions read the battery broadcast's `EXTRA_BATTERY_LOW`, the default network,
and `ACTION_POWER_SAVE_MODE_CHANGED`, `ACTION_AIRPLANE_MODE_CHANGED` and
`ACTION_INTERRUPTION_FILTER_CHANGED`. All of these need only the permissions Pixel Launcher holds.

Life sources (no hook, December 2026, `sources/life/`): one shared "ple-glance-life" thread
(`GlanceWorker`, counted users, messages tokened by source) runs every Binder or provider call.
Music: `MediaWatch` calls `MediaSessionManager.getActiveSessions` and
`addOnActiveSessionsChangedListener` with Pixel Launcher's own notification listener component,
found by `NotificationListenerService.SERVICE_INTERFACE` in its package; that listener's access is
what Android checks, so no permission is added. One `MediaController.Callback` per session, on the
main thread; a track snapshot (cover scaled once to 128 px) is built only when a session's state or
metadata changes. A session first seen paused counts as paused at its `lastPositionUpdateTime`.
Now playing and Resume are remote views of `R.layout.glance_music_card`, sized from
`GlanceHost.cardSize` (cover = room height less 12 dp; text in dp, scaled down to fit the cover's
height at the font scale, capped at 1.3). The visualizer: remote views cannot hold a view that draws
each frame, so the layout keeps an empty `glance_music_viz` frame and `MusicVisualizer.attach` adds a
`VisualizerView` to it (no new hook). It searches the At a Glance views 0.1, 0.4, 1 and 2.5 s after
each Now playing publish: neither the view's layout listener nor a global layout listener saw the
card's page being bound (Pixel 8 Pro, CP4A). It walks children by hand: remote views mark their root
as an id namespace, and `findViewById` does not search inside one. The view
binds the module app's `VisualizerService` (`BIND_INCLUDE_CAPABILITIES`, so the bound app may read
audio from the background) only while it is visible; the service runs `Visualizer(0)` (output mix,
`RECORD_AUDIO` + `MODIFY_AUDIO_SETTINGS`) and reads it every 33 ms with `getFft`. Not a
capture listener: Pixel's Now Playing (com.google.android.as) keeps the shared output-mix visualizer
enabled, and then `setDataCaptureListener` returns -5 (invalid operation) and `setCaptureSize`
throws (state 2), while reading works. It folds the FFT into 32 log-spaced bands (+0.4 dB per band
of treble tilt, 8 to 48 dB) into a `SharedMemory` the view
maps read-only (`VisualizerWire`). No privacy dot shows while it runs. Wave and Circle wave are drawn
from those bands, not the raw waveform (1024 samples are 21 ms of sound, which reads as noise): Wave
is the spectrum as one line rising from a baseline at the bottom, read as a frequency response (the
bands run 20 Hz to 20 kHz, log-spaced); Circle wave the same spectrum round a ring, bass at the top,
mirrored on both sides, smoothed over neighbouring bands. Both are a flat line or a plain circle in
silence. (Earlier versions with sine swells, a constantly running Material wavy line as on
PixelLockScreenEvolved's lock icon, and forced flat ends were dropped at the owner's request.) Every style
sweeps in from the bass over 650 ms when its view is added, on accent1 → accent2 → accent3
gradients (cached per size and colour). Title and artist
are marquees with a repeat limit of 1: `MusicVisualizer` selects them after each music card publish
and again when the launcher's window regains focus (`OnWindowFocusChangeListener` on the At a Glance
view), so a long one scrolls once and rests. `MediaWatch.pick` holds a stop or a new title up to
1.5 s (looked at again 600 ms after the last callback): Spotify, skipping, reports itself paused for a
moment and sends the new song with a grey placeholder cover first. Motion (`GlanceMotion`, no new
hook): after each list the `onSmartspaceTargetsUpdated` hook passes on, the next pre-draw compares
each view's page ids and each page's header/base texts, feature type and template type with the last
list; a changed set of pages springs every page in from 0.86 (Expressive fast spatial spring,
damping 0.6, stiffness 800, as a `TimeInterpolator` over the platform's animators), a changed page
(not a music card) fades through, rising 10 dp from 0.96 (default spatial, 0.8 / 380). A music card
whose caption, title or artist changed brings its cover in from 0.6 on the bouncy spring, then the
three texts rise 14 dp 50 ms apart, then the play button pops. The launcher builds a music card's
views again about 33 ms after a change, so a new copy within 250 ms plays it again. Off with the
system's animations off. Frames
allocate nothing; when the levels stop changing the view looks again every 300 ms. Text is white or dark
by the wallpaper's `HINT_SUPPORTS_DARK_TEXT`, read on the worker with an `OnColorsChangedListener`.
A cover is scaled again only after `onMetadataChanged` (Spotify sends a placeholder first).
Resume plays through `transportControls.play()` from a not-exported self-broadcast. Pixel's Now
Playing is matched by a notification channel containing "ambientmusic" and shows its small icon; Live activity takes
`FLAG_PROMOTED_ONGOING` first, then ongoing navigation, call, stopwatch or progress; both use
`NotificationFeed`, so both need notification dots on. Weather, places, birthdays and headphone
battery go through `LifeProvider` in the module app (answers only the launcher; `LifeWire` is the
bundle format): Open-Meteo geocoding and forecast with a 10 s timeout and a generic User-Agent,
`ContactsContract` birthday events, and `BluetoothDevice.getBatteryLevel` (not public: reflection;
a refusal answers no devices). Sunrise and sunset use the NOAA formulas in `LifeLogic.sun`, on the
phone. `glance_option_stock_hide` = `cards` makes `GlanceTargets.merge` return only our cards
(extras on the first with a text template) whenever one shows.
Device (Pixel 8 Pro, CP4A, 2026-12-11) EXECUTED: weather (Kuala Lumpur: "Rain likely at 6:00 PM
(98%)", "27° Cloudy"), note, countdown ("Holiday in 14 days"), world clock (London, +0 vs +8
correct), sunset (7:04 PM), directions, new app with its own icon, birthdays (nearest in 11 days,
Contacts granted for the test), Resume from Spotify's paused session. NOT RUN: Now playing and the
Music extra while playing (Spotify ignored adb play), Pixel's Now Playing and Live activity (dots
off, nothing suitable ongoing), headphone battery (nothing connected), App time.
Later the same day, EXECUTED: the Resume card's cover, text and play button (the button started
Spotify), Now playing with moving bars, the real cover replacing Spotify's placeholder, and Pixel's
pages hidden while a card showed (one page, no dots). Clipboard was removed at the owner's request.
Visualizer, EXECUTED with Spotify playing (Record audio granted for the test, then revoked): Bars,
Mirrored bars, Wave and Dots each change between frames 0.12 s apart; Off leaves the title its full
width; the cover fills the card's height and long titles end in an ellipsis. NOT RUN: dark text on
a light wallpaper, and the settings note asking for Record audio.
Later, EXECUTED: the reworked Wave (broad swells) and Circle wave move with the music; a long title
("I Am More - 2026 Version") scrolled once when its card showed, rested at its start, and scrolled
once more after Settings was opened and Home pressed.
Motion, EXECUTED (screen recordings, frames read back): Wave and Circle wave in the lock screen's
wavy style; skipping a song swaps straight to the new song (no Resume or placeholder in between),
with the cover springing in, the texts rising in turn and the wave sweeping in; pausing fades Now
playing through to Resume and pops the play button. NOT RUN: a change on Pixel's own pages (no
weather or date change happened during the test), cards coming and going other than the music ones.
Later, EXECUTED: Wave's flat ends and swells and Circle wave's bulge with music, a flat line and a
plain circle once paused. The Add sheet (`GlanceAddSheet`, settings only, no hook): rises on a spring,
search ("wea" left Weather), the Time & date chip, adding Clock and Countdown (tick, then the row
folds and the rest slide up), and a drag down closing it. The sheet's window is edge to edge
(`setDecorFitsSystemWindows(false)`, `fitInsetsTypes = 0` and `FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS`;
without the last two a dialog window stops above the navigation bar, or draws a black bar behind it),
and its list is padded by the navigation bar and keyboard insets; EXECUTED: the sheet runs behind the
pill and its last row clears it.

Update check (no hook): `UpdateCheckFeature` waits 15 s after the launcher installs it, then on one
daemon thread calls the module app's `content://<module>.update` (`latest`). `UpdateProvider` sends
`HEAD https://github.com/MrxSiN/PixelLauncherEvolved/releases/latest` with redirects off and answers
the `Location` (`.../releases/tag/vX.Y.Z`). A newer tag registers one activity-lifecycle callback and
shows the dialog on the next resume of the home activity (`CATEGORY_HOME`), then unregisters.

Full-screen pages as Settings screens: `PageHost` starts `com.android.launcher3.settings.SettingsActivity`
with `:settings:fragment_args` = { `androidx.preference.PreferenceFragmentCompat.PREFERENCE_ROOT`:
`ple_host_<n>` } (as `SettingsActivity.onPreferenceStartScreen` / `startPreference` do on CP4A). The
`onCreatePreferences` hook answers that key with an empty screen titled for the page and runs the
page's builder with the new screen's context; `ExpressivePage.show()` then hides the fragment's list
(`android:id/list_container`'s child) and adds a nested-scrolling `ScrollView` in its place, so the
collapsing title bar, transitions and predictive back are the launcher's. A screen whose builder is
gone (process restarted under it) finishes itself. The page saves on finishing (activity lifecycle).
Measured before the switch (screenrecord frames): the dialog page's exit showed a frozen frame for
its whole duration on both key and gesture back, although its animator ran (probe log), while
Settings' own sub-page close is a ~120 ms shared-axis move.

Hide after stores each source's start as `glance_seen_<id>` = `<wall-clock ms>:<fingerprint hash>`,
written only when the start changes or clears, never per list; only a hash of the shown text is
written. It is read back on the next start, so a restart keeps the clock.

## App drawer organization (Android 17 `CP4A.261205.008.B2`, launcher 907, read from the DEX December 19, 2026)

- `AlphabeticalAppsList.addAppsWithSections(int, List)`: the personal list (holder `mType` 0; the
  field is a `byte` on this build, read as a `Number`) is handed an arranged copy for that one call;
  `mApps` is never changed. `ModeDrawerSectionFeature` accepts that copy (`OrganizedList.owns`).
- A folder's row is `new AppInfo(AppInfo)` of its first app with the folder's title, a module
  component, the launcher's own section letter (`AlphabeticIndexCompat.computeSectionName`) and a
  preview bitmap from `BitmapInfo.Companion.fromBitmap`. On this build R8 made `fromBitmap` static
  and never sets `BitmapInfo.Companion` (it reads null), so the call has no receiver; earlier builds
  take the companion instance. The launcher's icons are hardware bitmaps: the preview copies them to
  software once, since a software canvas cannot draw them.
- The folder panel inflates the launcher's `all_apps_icon`, binds with
  `BubbleTextView.applyFromApplicationInfo` and clicks through `ItemClickHandler.INSTANCE`. The view
  takes all the height offered, so each cell is sized from its bound icon and two label lines.
- Chips: a `DrawerChipBar` added to `FloatingHeaderView`; after `updateExpectedHeight` the bar's
  height joins `mFloatingRowsHeight`, and `mMaxTranslation` only while `mFloatingRowsCollapsed` is
  false; `applyVerticalMove` moves it with `mTranslationY`; `setActiveRV` shows it on the personal
  page and ignores page 2 (search).
- Chips and search (read from the DEX 2026-12-22, fix NOT RUN on a device):
  `animateToSearchState` sets `mFloatingRowsCollapsed` for both directions and
  `SearchTransitionController$$ExternalSyntheticLambda0` clears it after the way out.
  `SearchTransitionController.onProgressUpdated(p)` moves the personal list by
  `mFloatingRowsHeight + shift`, and fades and moves the header only when `mTabsHidden` is false;
  without tabs the bar gets `alpha = (p - 0.8) / 0.2` and `translationY = shift` (the return value).
  `onHeightUpdated` calls `setupHeader` whenever the rows are collapsed, and `setupHeader` makes the
  header visible, so the module never calls it then.
- Chip change: `AdapterHolder.setup`'s first argument is the personal `AllAppsRecyclerView`. The
  launcher diffs a rebuilt list against the old one and keeps the old first row in view, so after a
  short tab, All opened far down; `scrollToTop` (fallback `scrollToPosition(0)`) puts it back. A tap
  slides the list out toward the chip (90 ms) and the new list in (220 ms) through the view's own
  `alpha` and `translationX`; the drawer closing, animations off or a hidden list change it at once and
  reset both. A long-press opens a tab's page, or Organize apps for All and categories, through
  `PageHost`, on the Mode's own organization while one applies.
  Device (EXECUTED 2026-12-19, Pixel 8 Pro `CP4A.261205.008.B2`, the owner's organization with smart
  categories): Games, Finance, Social and Productivity each then All open All at its first row; a
  screen recording of Social shows the list fading out by about 90 ms and the new one in, settled by
  about 270 ms, the chip row still; a long-press on Social opens Organize apps and Back returns to the
  drawer on All; on a temporary tab added to a copy of the owner's settings, a long-press opens the
  tab's page and an app removed there is gone from the tab once back in the drawer. The owner's
  settings file was restored byte for byte.
- Chip menu (replaces the long-press opening a page straight away): a `PopupWindow` in the launcher's
  activity, its card grown out of the chip on Material 3's emphasized curve, the drawer dimmed and,
  where `WindowManager.isCrossWindowBlurEnabled`, blurred (`FLAG_BLUR_BEHIND`). Every close (outside
  tap, Back, an action) plays the way out first; `ACTION_OUTSIDE` is caught so a tap outside does not
  close it at once. Its header fans up to four of the chip's apps, counted from the list the launcher
  last gave the plan. The stored `ItemInfoWithIcon.bitmap` has no icon shape: the launcher applies it
  as it draws, so a raw bitmap shows square edges inside its margin. The icons are drawn through
  `BitmapInfo.newIcon(Context, 0, null)` (contract already listed), in the home screen's shape.
  All: sort (applies at once, list fades across), New tab (name, then its app picker), Organize apps.
  A tab: Rename, Choose apps, Move left/right (the menu redraws in place, the chips glide; chip views
  are kept by id), Delete on a second tap. A category: change an app's category, turn smart
  categories off on a second tap, Organize apps. Deleting the chip shown puts the drawer on All.
  Device (EXECUTED 2026-12-19, Pixel 8 Pro, a copy of the owner's settings with one temporary tab):
  each menu opens under its chip with blur; Newest re-sorted the list behind; Delete asked for a
  second tap; New tab made "Tab" and opened its picker; Move left put it before Test and the menu
  offered Move right; deleting it removed the chip and selected All. Installs after the first did
  not reach the running launcher until it was restarted (after Vector's update notice); icons
  checked after that restart. The owner's settings file was restored byte for byte; 40 home items.
- Search: `ActivityAllAppsContainerView.setSearchResults` gets the matched group's apps first, as the
  drawer's own `AdapterItem`s from `AllAppsStore.mApps`.
- Closing: `QuickstepLauncher.onStateSetEnd` with a state other than `ALL_APPS` puts the chips on All
  and dismisses a folder panel.

### Selecting several apps (read from the DEX and run on a Pixel 8 Pro, 2026-12-22)

- `DrawerSelectFeature`: a Select row in `PopupContainerWithArrow.showComposePopup` for a drawer
  `AppInfo`; while selecting, `BubbleTextView.onDraw` draws the tick, `View.performClick` and
  `performLongClick` pick, `onInitializeAccessibilityNodeInfo` says so, `onStateSetEnd` ends it, and
  a `PRIORITY_OVERLAY` back callback closes it.
- Add to home: `Launcher.addToWorkspace(AppInfo, false, Consumer)` (the accessibility add; `AppInfo`
  is a `WorkspaceItemFactory`, so the launcher makes and stores the item). The consumer gets true
  once the item is bound; it is not called if the move home is cancelled, so each add has a 5 s limit.
  `findSpaceOnWorkspace` is asked first and an extra empty page is refused (the -201 trap).
- Uninstall: `ACTION_DELETE` with `EXTRA_USER`, the next one on the launcher's `onResume`;
  `onNewIntent` (Home) drops the rest.
- Written in Kotlin: the owner approved that exception for this feature on 2026-12-22.
- Device (EXECUTED 2026-12-22, Pixel 8 Pro `CP4A.261205.008.B2`): Select row, ticks, count, scrolling;
  Back and the swipe home end it; Add to home of three, then four apps placed each once; Uninstall
  showed the system's dialog per app (both cancelled) and skipped the system app. Search with the
  category chips on: opening, typing and Back, also with a category selected, no jump and no chips over
  the results. Hide apps on three apps took them out of the drawer and stored them. With a test folder
  and tab: two apps added to the folder left the list and showed in its preview beside the one already
  there; two added to the tab showed under its chip and stayed in All. The settings file was restored
  byte for byte. An app with shortcuts gets a compact menu, where Select is the tick at the top.
  NOT RUN: rotation, work and private profiles, TalkBack, Pixel 11 Pro.

### Selection motion and dragging the picked apps home (read from the DEX; EXECUTED 2026-12-22 on the Pixel 8 Pro and Pixel 11 Pro, CP4A.261205.008.B2)

- Motion: all marks are computed in `BubbleTextView.onDraw` from `View.getDrawingTime` and applied to
  that draw's canvas (`DrawerSelectMarks`), so no view holds a scale a recycled icon could keep.
  `postInvalidateOnAnimation` only on icons still moving. Ghosts live in `DragLayer.getOverlay` and
  remove themselves. With animators off everything is instant.
- Lift: `DragController.startDrag(Drawable, View=null, DraggableView, int, int, DragSource,
  ItemInfo=AppInfo, Rect=null, float, float, DragOptions)` directly, not `beginDragShared`, which
  adds the app's popup and replaces the pre-drag condition. `DragOptions.preDragCondition` and
  `DraggableView` are `Proxy` objects. Refused unless `BaseDragLayer.mTouchDispatchState & 1`
  (finger down) and `ItemLongClickListener.canStartAllAppsItemDrag(Launcher)`. Origin is
  `DragController.mMotionDown`. `View.isPressed` is not usable: `CheckLongPressHelper.triggerLongPress`
  calls `performLongClick` only when the view is *not* pressed.
- `callOnDragStart` calls `onPreDragEnd(obj, true)` before any listener; release without moving ends
  in `onPreDragEnd(obj, false)` from `callOnDragEnd`.
- The pile is a sibling view under the `DragView`, not a child: for an `AppInfo` the `DragView` later
  calls `removeAllViewsInLayout` on itself and draws its adaptive icon over `super.draw`.
- Landing: `Workspace.onDrop(DragObject, DragOptions)` (`dragInfo` is then the stored item),
  `FolderIcon.onDrop(ItemInfo, DragObject, Rect, float, int, boolean)` and `Folder.onDrop`; the rest
  are placed after `DragController.callOnDragEnd`. `SecondaryDropTarget.supportsDrop` returns false
  for a drag of several, so Uninstall is not offered.
- An open `Folder` keeps the size it opened with, so it is closed before the others are added.
- Placing: `Folder.addFolderContent(ItemInfo, int, boolean)`, or `AppInfo.makeWorkspaceItem`,
  `ItemInflater.inflateItem`, `ModelWriter.addItemToDatabase`, `Workspace.addInScreenFromBind`, with
  `CellLayout.isOccupied` / `mCountX` / `mCountY` for the drop's page and
  `findSpaceOnWorkspace` after it. An `EXTRA_EMPTY_SCREEN_IDS` id (negative) is retried, never stored.
- If a member is missing, selecting works without the drag and one warning is logged.
- Not done: after Hide apps the remaining icons do not slide into place; on a two-panel (foldable)
  home screen the drop page's free cells are computed without `CellPosMapper`.

### Now playing visualizer without the microphone (EXECUTED 2026-12-23 on the Pixel 11 Pro, CP4A.261205.008.B2)

Replaces the module app's `VisualizerService` and `Visualizer(0)` described above; the drawing is unchanged.

- Capture: `visualizer/PlaybackCapture` in SystemUI, ported from Pixel Lockscreen Evolved. An
  `android.media.audiopolicy.AudioPolicy` with one mix: `ROUTE_FLAG_LOOP_BACK_RENDER`, 16 kHz mono PCM, usages
  media, unknown and game, `allowPrivilegedPlaybackCapture(true)`. SystemUI holds `MODIFY_AUDIO_ROUTING`; Pixel
  Launcher does not. The spectrum ends at 8 kHz (it was 20 kHz).
- Link: the launcher broadcasts `Bridge.VISUALIZER` with a binder (a broadcast refuses file descriptors), SystemUI
  asks that binder for the launcher's `SharedMemory` (`VisualizerWire`) and writes levels until the launcher clears
  `WANTED` or dies.
- Before (0.1.9), YouTube Music playing with the media volume muted: the dots stood still with Microphone access on
  and off. Whether the muted volume alone caused that with access on was not separated.
- After, media volume 2: the dots changed between all screenshots with Microphone access on and off. The capture
  stopped within 5 s of pausing. No privacy dot. `RECORD_AUDIO` was used only by com.google.android.as.
- After a SystemUI restart the phone locks; the visualizer came back on the home screen after unlocking.
- With Pixel Lockscreen Evolved in the same SystemUI, its lock icon visualizer and this one each opened in turn.
- MEASURED: the capture thread used 12 clock ticks in 10 s, about 1.2 % of one core (one sample).
- A new module build reaches SystemUI only when SystemUI restarts; until then the visualizer rests.
- Styles (media volume 1): Bars, Mirrored bars, Wave and Circle wave each changed between four screenshots.
- Media volume 0 (muted): the dots still changed between four screenshots.
- Both captures at once: the launcher was stopped with SIGSTOP so its capture stayed open while the phone was
  locked and woken, as it otherwise ends on locking. For 1.7 s both were open: this one's sequence and levels, read
  from the shared memory, kept changing. In an earlier 4.6 s overlap the lock icon's visualizer moved too. That
  longer stop ended in an ANR that restarted the launcher; the capture closed when its process died.
- NOT RUN: SystemUI asking again (`Bridge.ASK`) with the card on screen, offloaded and MMAP players, Pixel 8 Pro.

### Visualizer styles from Pixel Lockscreen Evolved (EXECUTED 2026-12-23 on the Pixel 11 Pro, CP4A.261205.008.B2)

- Bloom, Spectrum and Circular bars (`bloom`, `spectrum`, `ring_bars` in `glance_option_now_playing_visualizer`),
  from `VisualizerPainter`, without its always-on, unlock and size settings. Drawing only: no new hook, same levels.
  Its rippling Wave was not taken, as that look was dropped from this card earlier.
- Bloom and Circular bars use Circle wave's square frame, Spectrum the bars' strip. Bloom turns only while levels
  move; Spectrum's peaks (`VisualizerPeaks`) hold 350 ms, then fall. In silence the view goes back to its idle polling.
- EXECUTED (YouTube Music, media volume 0, signed CI build): each changed between four screenshots, none clipped.
- MEASURED (`dumpsys gfxinfo`, one run of about 4 s each): Bloom 0 late of 263 frames, p99 6 ms; Spectrum 0 of 257,
  6 ms; Circular bars 0 of 268, 7 ms.
- NOT RUN: Pixel 8 Pro, dark text on a light wallpaper, animations off, allocation counts (none by reading the code).

### Charging power: now, peak, charger (2026-12-23)

Three numbers that differ. MEASURED on a Pixel 8 Pro charging over USB at 62 % (one sitting, six samples):
`max_charging_current` times `max_charging_voltage` from the battery broadcast is 3.0 A at 5.0 V, 15.0 W,
and never moved; the USB port's own reading (`/sys/class/power_supply/usb`, root only) is about 2.1 A at
4.6 V, 9.8 W; `BATTERY_PROPERTY_CURRENT_AVERAGE` times `EXTRA_VOLTAGE` is about 2.05 A at 4.19 V, 8.6 W.
So the first is the charger's limit and only the last is what the battery gets. `SystemMeter` keeps the
highest of the last since plugging in, sampled while the screen is on, and leaves out the first 20 s
after a plug-in: the average still holds the discharge then, and its sign cannot be trusted.

## Smart rotate, a wallpaper per screen, presets (EXECUTED 2026-12-23 on the Pixel 11 Pro, CP4A.261205.008.B2, launcher 907)

### Layers behind the launcher's content

`AttachedSurfaceControl.buildReparentTransaction` puts a layer under the window's `Bounds for - ...`
layer. That layer is over what the window draws, so a child of it covers the icons even with a negative
layer. `ViewRootImpl.getSurfaceControl()` (`VRI-...` in SurfaceFlinger) is the window's own surface: a
child with a negative layer there is behind the icons and over the system wallpaper. `WindowSurface`
reads it; the home preview's blur uses the same.

### Gotcha: a preference listener R8 drops

`SharedPreferences` holds its listeners weakly. A listener kept only in a field that nothing reads is
gone from the release build, because R8 removes the field. The feature object, which its hook keeps,
is the listener itself.

### Gotcha: `resources` inside `View.apply { }`

It is the view's (the launcher's) resources, not the module's, and the module's ids are not in it.

### Checked on the device

- Smart rotate: a charging rule came forward when plugged in (simulated with `dumpsys battery`) and went
  back when unplugged; a Mode rule came forward with its Mode on; no rotation with a long-press menu open.
- Bring forward new content: a player's widget came forward on the next track.
- Wallpapers: picture behind the icons, blurred when Blur wallpaper is on, cross-fading between pages with
  and without a picture; app drawer, Overview, opening and leaving an app, light and dark theme; a Mode's
  picture; Adjust with sliders; Use everywhere and Remove, each with Undo; on, off and every change applied
  without a restart.
- Presets: save, compare, apply, undo, copy the code and add from it. Restore: a file that equals the
  settings says so; one part of a file with two changes changed only that part.
- Compatibility report: no fallback. Font at 150 % with animations off.

### NOT RUN

Places and the location permission, the music and headphones conditions, no rotation while dragging or
resizing, reordering home screens with pictures set, sharing a preset to another app or as a file,
TalkBack and right-to-left layouts, any Pixel other than the 11 Pro.

## Stack swipes that snapped back, and the charging state (2026-12-31)

Launcher 907 on `CP4A.261205.008.B2`, both phones; release APK sha256 `11ca331fc5dff92eeb1e681afff4e6f77173ed02af477c3754b40540c5b912f6`.

### A view parked in an overlay has plain layout params

`ViewGroupOverlay.add` gives a view with none `ViewGroup.LayoutParams`, not `CellLayoutLayoutParams`.
`StackHost.addAt` clears `useTmpCoords` on the params through a kept `Field`; kept from an earlier swipe, it
threw on a freshly parked widget, so nothing was placed and the stack went back. Before the first swipe of a
process nothing is kept, the lookup answers null and the swipe works, which hid it. `StackHost.FieldOf` now
uses the kept field only on an owner that has it (`StackHostTest`).

- EXECUTED, before: Pixel 11 Pro as found, 4 swipes, none kept, `Expected receiver of type
  CellLayoutLayoutParams` in the log. Pixel 8 Pro: 4 of 4 kept, then dark mode off and on, 0 of 4.
- EXECUTED, after: Pixel 8 Pro 4 of 4 fresh and 4 of 4 after dark mode off and on; Pixel 11 Pro 2 of 2 and 2 of 2.

### Charging state

Same sources and rules as PixelLockScreenEvolved's `ChargeState`, read only: secure `charge_optimization_mode`
(1 is Limit to 80%), the battery broadcast's `android.os.extra.CHARGING_STATUS` (4 long life, 5 adaptive),
global `bodega_enabled` (Extreme charging, observed, as it changes with no battery broadcast). The launcher may
read all three. SystemUI and Settings say "Done charging by" beside "Fully charged by", so under the limit the
card says "Done by".

- EXECUTED with `am broadcast -p com.google.android.apps.nexuslauncher` battery broadcasts, limit on: Pixel 8
  Pro 48% long life, 80% held, 90%, full, adaptive at 80%, wireless, not charging, unplugged, Extreme on and off
  while plugged in; Pixel 11 Pro 80% held, 90%, unplugged, Extreme on and off.
- On the Pixel 11 Pro SystemUI clears `bodega_enabled` within 0.3 s while it believes the phone unplugged, so
  a simulated Extreme charge needs the broadcast sent to SystemUI too.
- NOT RUN: a real charger, the real Extreme mode, the "Done by" time (the estimate needs real charging) and
  whether Android's estimate aims at the limit.

## When to show with several conditions (2026-12-31)

No hook. `glance_when_<id>` holds `GlanceWhen` values joined by commas, with `all` first when all have to
hold; one value reads as before. `GlanceRule` parses it once per settings change. An older module version
reads a value with a comma as unknown, which is always. Widget stacks still take one value per widget.

Launcher 907 on `CP4A.261205.008.B2`, Pixel 8 Pro.

- EXECUTED: several times and states picked together and kept over a launcher restart; "all" with Charging
  while unplugged hid the clock on the home screen, "any" in the evening showed it; custom time set; Always
  show removes the key; the tile follows; light and dark theme; font at 130 % (Any or All needs a scroll).
- MEASURED: opening the picker and three picks while recording the screen, 1349 frames, 7 janky (0.52 %), 95th
  percentile 15 ms.
- NOT RUN: animations off, TalkBack, right-to-left layouts, the Pixel 11 Pro, going back to an older version.

### At a Glance scenes and plugins (tested on Pixel 8 Pro, `CP4A.261205.008.B2`, December 31, 2026)

No new hook. A scene card is the remote views of `glance_scene_card.xml` with two empty frames; `GlanceScenes`
adds a `SceneView` to each. The launcher's pager is a `ViewPager2`: a page built while swiping is added by its
recycler without any layout of the At a Glance view or its window, so neither a layout listener on the view nor
`OnGlobalLayoutListener` sees it. `GlanceScenes.watch` therefore also sets an `OnHierarchyChangeListener` on the
view inside that scrolls sideways (found by `canScrollHorizontally`, as its class is renamed); a page bound again
in place does bring a window layout. A `SceneView` draws until its springs settle after it
appears or changes (2.2 s if it holds a rolling wave), then none.

Plugins: `GlanceInbox` registers two exported receivers in the launcher (one filter for the bare action, one with
the `glance` scheme) only while a card that shows plugins is on. Trust is the key, or `getSentFromPackage()` of an
allowed app. Contract: `docs/GLANCE_PLUGINS.md`.

Module app: `LifeProvider` methods `home`, `steps`, `rate`, `air`. Plain http is allowed by the network
configuration only because a Home Assistant address cannot be known in advance; `home` refuses it outside private
networks, and follows no redirects with the token. Health Connect needs `HealthRationaleActivity` in the manifest
before it grants anything, and its permissions asked apart from all others.

EXECUTED: all 13 designs; broadcasts by extras and by address, a wrong key refused; taps on Water, Focus timer and
To-do; readings from a stand-in Home Assistant server over `adb reverse`; real steps and a real USD/EUR month; Deliveries
from two posted notifications; the permission screens; Demo; 130% text. MEASURED: 8 swipes across cards, 1152
frames, 2 janky (0.17%), 95th percentile 7 ms.
NOT RUN: a real Home Assistant, Tasker or MacroDroid; an app allowed by identity; a coin rate; Air quality with real
data (this phone's AdGuard filtering fails the certificate check for its host); dark text on a light wallpaper;
right-to-left; TalkBack; animations off; Pixel 11 Pro.

Every card (same day, same phone): an item may carry a `GlanceScene`; `SceneDraw` turns it into the scene layout as
the cards are merged, for the older sources too. `ChargingCard` replaces its old one-of-many `detail` choice by a
switch per reading and moves a stored choice over once. Devices take their picture from
`BluetoothClass.getDeviceClass`, else from words in the name; before, every device had the laptop picture.

The access note: Health Connect finishes a grant after its screen closes, so the note is read again when the window
gets focus and once 1.5 s later. It now names the cards that wait. A permission refused with no dialog (refused
twice before) opens the app's Settings page; before, only Location did.

EXECUTED: every card's look except those below, on the home screen or in Demo; Contacts allowed in the real prompt,
the note left; option switches and the format dialog; earbuds, a watch and the phone sent by broadcast, each with its
own picture. MEASURED: 6 swipes across cards, 1535 frames, 1 janky (0.07%), 95th percentile 7 ms.
NOT RUN: Weather, Air quality and Rates with real data (AdGuard, as above); the torch, calendar event, no internet, Now
Playing and live update cards on screen; a real Bluetooth device's class; the Settings page after two refusals; light
wallpaper; right-to-left; TalkBack; Pixel 11 Pro.

Customization pages (same day, same phone): `GlanceStudio` opens through `PageHost`, so the page and its transition
are the launcher's own Settings screen; no new hook. `GlancePreview.of` hands it one card's item: the real one, else
`GlanceSource.example()`, made-up content through the same options. An option that would not show now (the night
greeting in the evening) gives its own example (`exampleOf`). The preview is pinned over the scrolling rows on screens
of 600 dp and taller. `ScrollView` leaves its bottom padding out when it reveals a field, so the page scrolls the field
over the keyboard itself (`ExpressivePage.showField`). `Resources.getString(id, *emptyArray)` still formats: a plain
text with a percent sign threw `MissingFormatArgumentException` (Free storage); `string()` formats only with arguments.

EXECUTED: the page of all 47 cards and extras opened, each with a preview; the slider, a step, Reset and Undo; text, a
list and a token (never shown again, cleared); the date, app, calendar and widget pickers; a card switched off there
leaving the list; the page transition recorded. MEASURED: 4 opens and closes, 1621
frames, 12 janky (0.74%), 95th percentile 8 ms.
NOT RUN: a low screen (the preview scrolls there); light theme; right-to-left; TalkBack; animations off; Pixel 11 Pro.
Known: turning the phone on its side closes a module page back to the home screen, as before.

Second pass (same day, same phone): `GlancePreviewView.controls` holds Live/Demo and Demo's controls as a row of the
page, so only the panel is pinned. Rows that come and go move and fade together (`GlanceMotion.reflow`). Devices follows
`ACTION_BATTERY_CHANGED`. EXECUTED: Demo scrolled down and up, both switches, sun and state tiles, Add, When to show and
Plugins opened; the page of each card with its picture; a time format reaching the home screen at once; a faked battery
level on Devices; a stack swipe staying put. NOT RUN: Pixel 11 Pro; real data for the cards listed above.

## More When to show conditions (2027-01-01)

No new hook. `GlanceConditions` watches only what a stored rule names: the battery broadcast and the thermal
status listener, `AudioDeviceCallback`, `OnModeChangedListener`, the default network's capabilities, the
system broadcasts (ringer mode and configuration added), `CameraManager.TorchCallback`,
`ACTION_NEXT_ALARM_CLOCK_CHANGED`, `StatFs` as the screen comes on, the module app's calendar
provider (`CalendarBridge`), the launcher's notification listener (`NotificationFeed`, read at most
twice a second) and, for `place:<id>`, `PlaceAsker` (shared with widget stacks, at most every 5 minutes, or at
once when the places change). `mode:<id>` reads `ModeOverrides.activeModes`, which is only filled while
"Use Mode-specific home screens" is on. An older module version reads a new value as always.

EXECUTED (Pixel 8 Pro, `CP4A.261205.008.B2`), each on a card of its own while the state was flipped: vibrate, silent,
unplugged, below 50%, fully charged, wireless charging and phone hot (faked with `dumpsys battery`), torch, dark theme,
weekdays, weekends, Do Not Disturb, the Do Not Disturb Mode, a Mode that is gone (never holds), and "all" of night,
weekdays and charging. NOT RUN on a device: call, Bluetooth audio, roaming, sign-in needed, low storage, alarm, event,
places, and the four that need notification dots (off on this phone); Pixel 11 Pro.

### Why At a Glance flickered

The launcher builds a card's remote views anew at every update. `GlanceScenes.attach` runs from the window's
global layout listener, after layout and before draw, so a picture added there had no size until the next frame:
one blank frame per update. `GlanceScenes.put` now lays it out at once. The movement is kept per card
(`GlanceScenes.Run`), not per view, so a rebuilt picture goes on instead of starting over; the visualizer does the same
and keeps its link to SystemUI for half a second.
