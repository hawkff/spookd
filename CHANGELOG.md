# [0.1.7](https://github.com/hawkff/spookd/compare/v0.1.6...v0.1.7) (2027-01-01)

### Features

* feat(explore): choose what happens when you tap Explore again in spookd
  settings → Explore. Scroll to the top without refreshing, open search or
  scroll first and tap again to search. You can also open search from other
  tabs, with or without the keyboard. Tap behavior stays unchanged by default.
* feat(explore): pick For you, Not personalized or Remember last in spookd
  settings → Explore → Default Explore feed. For you is the default. The other
  choices work where Instagram offers both feeds.
* feat(explore): turn off grid video autoplay, confirm refreshes or hide
  suggested searches as you type. All three options start off in spookd
  settings → Explore. Carousel badge starts on when you disable autoplay.
* feat(reels): block tab re-taps and auto-scroll in spookd settings → Reels
  limits after you turn on Disable Reels scrolling. Both switches start off.
  You can still change the scrolling switch in Distraction free.
* feat(reels): keep scrolling off across all accounts on this device with
  Commitment lock in Reels limits. Use a timer, a friend's passcode, a 24-hour
  wait or a combination. The lock starts off. Permanent requires a separate
  confirmation. Only clearing Instagram data or uninstalling removes it.
* feat(reels): hide the Liked by and Followed by lines under captions. Hide
  social context starts off in spookd settings → Distraction free.
* feat(media): control speed, seek, play and mute in Instagram's full-screen
  long video viewer. Open the action button or More → spookd actions for
  playback and downloads. Your Reels confirmations and Hold Send to copy link
  settings apply. In spookd settings → Playback, Long video controls is off
  by default.
* feat(media): continue a feed video or Reel where you left off when you use
  Expand and again when you close it. Resume expanded videos starts off in
  spookd settings → Downloads → Action button.
* feat(messages): hold a chat and choose Preview chat to read cached text
  without marking it seen. Chat preview and Scroll in preview start off in
  spookd settings → DM. Preview size defaults to Large. Open chat takes you
  to the conversation and can mark it seen.
* feat(messages): pause other audio for music notes in spookd settings → DM.
  The switch starts off. Some audio apps ignore pause requests.
* feat(messages): get typing and read alerts in groups you share with people
  you select. Both start off in spookd settings → DM → Activity notifications.
  Instagram must be running. Group read alerts need a cached message you sent.
* feat(profile): jump back to the Reel that opened a profile. Tap Just watched
  in the profile's Reels tab or Find Reel to load up to five more pages. Tap
  Cancel to stop. Jump to the Reel you just watched starts off in spookd
  settings → Profile.
* feat(profile): tap Stop scan in spookd settings → Profile → Profile analyzer
  to discard partial results and keep your last completed scan and history.
  Automatic scans remain off by default.

### Bug fixes

* fix(messages): open the chat that triggered an activity notification only
  when its account is active. Hidden, muted and locked chats stay quiet.
* fix(messages): hide Friends Map and Instants in the inbox tile layout when
  their hide switches are on.
* fix(stories): stop an old reaction confirmation or seen button from acting
  on the next story. A reply no longer marks a different story seen.
* fix(downloads): try other high-resolution photos with the same crop before
  falling back to the feed copy when the largest photo fails to download.
* fix(app): prevent an Android 17 verification error when Instagram resets
  a text style with the Custom font patch installed.

### Build and dependencies

* build(app): sign the patch bundle with the spookd GPG key. The signature
  is the .asc file. Patch Instagram 458.0.0.58.163 (arm64-v8a) again in
  Morphe 2.12.0 or newer. Keep the same APK signing key to update in place.
  For Instagram 456.0.0.53.78, use [v0.1.2][v012].
* build(deps): update Piko Patches Library to 0.12.0. See the [exact source][p].

[p]: https://github.com/piko-org/piko-patches-library/archive/41390b8c68.tar.gz

# [0.1.6](https://github.com/hawkff/spookd/compare/v0.1.5...v0.1.6) (2026-12-26)

### Features

* feat(privacy): limit ad ID lookups and logging of installed apps, SIM
  carrier, in-app links and Story metadata. Limit tracking is on by default
  in spookd settings → Privacy. Restart Instagram after changing it. Meta
  can still record activity on its servers.
* feat(uploads): remove location, device and date tags from copies of
  supported JPEG, PNG, MP4 and MOV files. Strip upload metadata is on by
  default in spookd settings → Privacy. If cleaning fails, the upload stops.
  This works on two whole-file upload paths. It leaves originals, streamed
  video, other upload paths and places you tag unchanged.
* feat(browser): block requests to known ad and tracking domains in
  embedded content. In spookd settings → Posts and links, Block ads and
  trackers in the in-app browser is on by default. Turn off Open links
  externally there to use Instagram's browser. The filter does not block
  the page you choose to open.
* feat(browser): choose lists in spookd settings → Posts and links → Browser
  blocklists. HaGeZi Multi Light is the default. Select other HaGeZi lists,
  OISD Small or OISD Big and tap Apply to download them. Each domain counts
  once across all lists. Stricter lists can break parts of sites.
* feat(browser): refresh selected lists from GitHub every 24 hours while
  Instagram is open. Update blocklists automatically and Wi-Fi only are on
  by default in spookd settings → Posts and links. Browser blocklists shows
  the last successful update. Manual downloads can use mobile data.
* feat(stories): find View story mentions, Download options and More options
  by their icons in the ⋯ menu of a story. All three are on by default.
  More options now uses the same icon on posts, Reels and stories.

### Bug fixes

* fix(reels): keep videos above the docked tab bar when Instagram opens on
  a custom startup tab.
* fix(messages): scroll smoothly with the Jump to oldest message icon in
  both chat layouts. The jump no longer stops before the last page appears.
* fix(downloads): reuse a complete cached video when Instagram renews its
  link, even if another cached copy is incomplete.
* fix(instants): skip tutorial samples when Save Instants is on.
* fix(app): show the splash screen as soon as you tap a custom app icon,
  without a sideways slide.
* fix(privacy): keep blocked URLs out of debug logs.

### Build and dependencies

* build(app): sign the patch bundle with the spookd GPG key. The signature
  is the .asc file. Patch Instagram 458.0.0.58.163 (arm64-v8a) again in
  Morphe 2.12.0 or newer. Keep the same APK signing key to update in place.
  For Instagram 456.0.0.53.78, use [v0.1.2][v012].
* build(deps): update the [Morphe libraries][lib] to 2.4.1 and
  [Media3][media] to 1.11.2. Match [ARSCLib][arsc] revision 07bc67108b
  to Morphe Patcher 2.9.1.
* build(deps): include [HaGeZi Multi Light][light] 2026.1226.1504.18 so
  the browser can block listed domains before the first download.

[lib]: https://github.com/MorpheApp/morphe-patches-library/archive/v2.4.1.tar.gz
[media]: https://github.com/androidx/media/archive/1.11.2.tar.gz
[arsc]: https://github.com/MorpheApp/ARSCLib/archive/07bc67108b.tar.gz
[light]: https://github.com/hagezi/dns-blocklists/archive/d4e5583a4777.tar.gz

# [0.1.5](https://github.com/hawkff/spookd/compare/v0.1.4...v0.1.5) (2026-12-22)

### Features

* feat(actionbar): open Saved from the Home and Inbox headers. Pick Saved icon
  in spookd settings → Appearance → Main feed action bar icons or Inbox action
  bar icons, then restart Instagram. It is off by default and needs the
  Customize navigation bar patch.
* feat(stories): open More options from the ⋯ menu of a story. Copy the
  username, full name or media link, or open the photo or video in another
  app. Turn it off in spookd settings → Posts and links → More options. It is
  on by default.
* feat(posts): copy the media link or open the photo or video in another app
  from More options on posts and Reels. Both stay in Download options too.
* feat(reels): pause the Reel or story while Download options, More options or
  the Action button menu is open. Playback resumes when you close it. A Reel
  you paused stays paused.
* feat(media): open photos, videos and voice messages in your default app.
  The app chooser appears if no app can open them.
* feat(flags): browse Recommended flags without tapping Refresh flags first.
  The list for your Instagram version comes with the patches. Find it in
  spookd settings → Developer options → Recommended flags.
* feat(flags): show or hide the X in the corner of stories with Show the close
  button in Stories. It is in Recommended flags → Stories and highlights and
  starts at Default.

### Bug fixes

* fix(messages): open instagram.com/reels/ links in Instagram from View deleted
  messages. They used to open the app chooser.
* fix(messages): mark links as expired in View deleted messages when the link
  has more than one expiry parameter. They used to look available.
* fix(messages): leave hidden chats out of the unread badge when the first
  count runs before your session is ready.
* fix(downloads): keep downloads and links working after an error during app
  start. They used to fail until you restarted Instagram.
* fix(downloads): look up the download button's icon once instead of for each
  post you scroll past.
* fix(app): start with less work. Instagram no longer loads the list of
  applied patches until you open Patches or About.
* fix(instants): delete saved Instants in the background, so a large selection
  no longer freezes the screen.
* fix(app): show spookd's own changelog in Morphe Manager. It used to show
  Piko's.

### Build and dependencies

* build(app): sign the patch file with the spookd GPG key. The signature is the
  .asc file. To update, patch Instagram 458.0.0.58.163 (arm64-v8a) again in
  Morphe 2.12.0 or newer. Keep the same signing key so Android updates the app
  in place. For Instagram 456.0.0.53.78, use [v0.1.2][v012].
* build(deps): update Piko Patches Library to 0.11.0-dev.2. This is the
  [exact source][library] used in this build.

[v012]: https://github.com/hawkff/spookd/releases/tag/v0.1.2
[library]: https://github.com/crimera/piko-patches-library/archive/344d8d39ea82382590a92bbfdfa6ad52eafb6863.tar.gz

# [0.1.4](https://github.com/hawkff/spookd/compare/v0.1.3...v0.1.4) (2026-12-21)

Patches Instagram 458.0.0.58.163 (arm64-v8a), build 386421780. Needs Morphe
2.12.0 or newer.

For Instagram 456.0.0.53.78, use
[v0.1.2](https://github.com/hawkff/spookd/releases/tag/v0.1.2).

### What's Changed

- Hide follow button replaces Hide Reels follow button and Hide story follow
  button. Pick feed posts, Reels, stories or any mix. Your old switches still
  apply until you save a choice.
- New patches: Copy media comment, Disable feed auto-refresh and Open Reels on
  Following.
- Add a Saved shortcut to the navigation bar, with its own hold action.
- Pick your own Material You color. Buttons and the splash screen follow your
  theme.
- Carousel photos download at a higher resolution, and downloads pick the best
  photo and video quality.
- Hide suggested accounts also hides them between stories.
- Custom app icons keep their edge colors in launcher animations.
- Ghost mode switches show as on while Turn on all ghost modes is on.
- Built with Morphe Patcher 2.9.1. Update Morphe to 2.12.0 or newer before you
  patch.

# [0.1.3](https://github.com/hawkff/spookd/compare/v0.1.2...v0.1.3) (2026-12-15)

Patches Instagram 458.0.0.58.163 (arm64-v8a), build 386421780.

For Instagram 456.0.0.53.78, use
[v0.1.2](https://github.com/hawkff/spookd/releases/tag/v0.1.2).

### What's Changed

- All 155 default patches now target Instagram 458.
- Updated how the patches read media, profiles and direct messages.
- Adapted Reels playback controls, tab shortcuts and action confirmations
  to Instagram 458.

# [0.1.2](https://github.com/hawkff/spookd/compare/v0.1.1...v0.1.2) (2026-12-15)

Patches Instagram 456.0.0.53.78 (arm64-v8a). Instagram 458 is not supported yet.

### What's Changed

- Focus Lock saves changes before restarting Instagram. If a save fails,
  it restores the previous lock and shows an error.
- Tapping a feed or Reels caption no longer opens comments when comments
  are disabled.
- Downloads can start while a folder is still loading when you choose
  Rename. Concurrent downloads reserve separate filenames.
- Folder scans do less work, and downloads report failures if Instagram
  loses access to the folder.
- The app icon picker stays hidden when Android can't switch launcher icons.
  Your saved icon choice is preserved.

# [0.1.1](https://github.com/hawkff/spookd/compare/v0.1.0...v0.1.1) (2026-12-11)

Patches Instagram 456.0.0.53.78 (arm64-v8a).

### What's Changed

- New action button for feed posts, Reels, stories, and DM photos and videos.
  It opens one menu with the post's date and spookd's actions: More, Audio,
  Zoom, Copy, Download, and Bulk for posts with several items. Turn it on per
  surface in Downloads › Action button, and reorder, rename or hide its
  sections and actions in Configure actions.
- Settings are grouped under headings: Privacy, Feed and content, Media,
  Interface and Advanced. Long screens have sections, and new Profile and
  Playback screens collect those settings.
- About shows the app and patch versions as plain rows. The list of patches
  moved to its own Patches screen.
- Greyed-out settings say which setting to turn on first.
- The glass tab bar keeps its capsule on Reels, including when the app opens
  on Reels. The selected tab's highlight is see-through on glass, and
  content below the bar fades into it.
- New Glass style screen with a live preview: opacity, blur, rim brightness
  and an option to hide the selected-tab highlight.
- The tab bar slides away and back with smoother motion.

# 0.1.0 (2026-12-10)

First spookd release. It patches Instagram 456.0.0.53.78 (arm64-v8a) and
includes Piko v3.12.0.

### What's Changed

- Ghost modes for stories, live videos and chosen chats, inbox lock, hidden
  chats and a fake location.
- Deleted messages and received DM media kept on your phone, view-once
  included, and Instants kept as files.
- Downloads with a private gallery, file-name templates, download history,
  Cancel, and a skip for media you already downloaded.
- Confirmations for likes, follows, unfollows, reposts, comments, messages,
  reactions, calls and pull to refresh.
- Playback speed and seek for Reels and stories, Reels player options, story
  poll vote counts and many hides for ads, suggestions and Meta AI.
- Navigation bar editor, floating tab bar, app icon, fonts, per-account
  settings and Clone.
