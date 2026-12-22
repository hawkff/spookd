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
