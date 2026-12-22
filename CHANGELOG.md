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
