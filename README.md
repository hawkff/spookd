# spookd

spookd is a set of Morphe patches for Instagram on Android.

It is based on [Piko](https://github.com/crimera/piko) and adds more privacy
controls, a private gallery, confirmations and many small hides.

Patched clients may break Instagram's terms of use. Instagram can restrict
or ban accounts that use them.

## Contents

- [Supported version](#supported-version)
- [What you get](#what-you-get)
  - [Privacy](#privacy)
  - [Messages](#messages)
  - [Downloads and the private gallery](#downloads-and-the-private-gallery)
  - [Confirmations](#confirmations)
  - [Feed, Reels and stories](#feed-reels-and-stories)
  - [Profiles and search](#profiles-and-search)
  - [Interface and tools](#interface-and-tools)
- [Install](#install)
  - [Morphe Manager](#morphe-manager)
  - [Morphe CLI](#morphe-cli)
  - [Clone](#clone)
- [Patches](#patches)
- [Building](#building)
- [Credits](#credits)
- [License](#license)

## Supported version

| App | Version | Architecture |
| --- | --- | --- |
| Instagram | 458.0.0.58.163 | arm64-v8a |

For Instagram 456.0.0.53.78, use
[v0.1.2](https://github.com/hawkff/spookd/releases/tag/v0.1.2).
Other versions may fail to patch or lose features.

## What you get

Most features are options in spookd settings. To open them, hold the Home
tab.

### Privacy

- View stories, live videos and DMs without sending seen receipts. You
  choose the chats and people this applies to, and mark a chat read by hand.
- Read chats without a seen receipt while they still show as read on your
  phone.
- Lock the inbox behind your fingerprint, face or screen lock.
- Move chats into a hidden inbox, and keep them out of the share sheet.
- Show Instagram a saved place instead of your real location.
- Limit ad ID lookups and some device and activity logging. Instagram can
  still record activity on its servers.
- Strip personal metadata from supported JPEG, PNG, MP4 and MOV uploads.
  This covers two whole-file upload paths. It skips streamed video and
  leaves your originals alone.
- Block embedded ads and trackers in Instagram's browser. HaGeZi Multi
  Light comes with the patches. You can add other HaGeZi and OISD lists.
  By default, spookd refreshes selected lists daily on Wi-Fi while
  Instagram is open.

### Messages

- Hold a chat to preview recent text without marking it seen. Turn on Chat
  preview under DM to choose the size and enable scrolling.
- Get activity notifications for people you choose, including typing and
  read alerts in shared groups.
- Keep messages after the sender deletes them, marked as deleted.
- Save received photos, videos and voice messages, view-once included, in
  encrypted storage on your phone.
- Keep Instants you viewed as files.
- Send GIFs from the keyboard, audio files as voice messages, and phone or
  gallery media as Instants.

### Downloads and the private gallery

- Download posts, Reels, stories, highlights, comment media, voice messages
  and profile pictures.
- Saved files go to a private gallery behind your screen lock, or to phone
  storage if you prefer. The gallery has tabs, sorting, filters, favorites,
  import, export and backup.
- Name files with a template: username, post date, download date and more.
- See, cancel and retry downloads in the download history, skip media you
  already downloaded, and copy the links of the media you pick.
- Copy the image or GIF of a comment.
- Save the stories of people you pick as you watch them.

### Confirmations

Ask before likes, double-tap likes, comment likes, follows, unfollows,
follow request answers, reposts, comments, messages, reactions, voice
messages, calls, new group chats, disappearing messages, Instants and pull
to refresh.

### Feed, Reels and stories

- Hide ads, suggested content, Meta AI, Meta promotions, counts, the like,
  share, save, repost and follow buttons, the stories tray and the notes
  tray.
- Stop the home feed from refreshing on its own, and open Reels on
  Following.
- Pick a default playback speed, and use a speed and seek panel in Reels and
  stories.
- Start Reels muted, stop them looping, pause them by holding or hide
  who liked the Reel or followed its creator.
- Stop swipes, pull to refresh, repeated tab taps and auto-scroll in Reels
  limits. Commitment lock can keep the limits on across accounts. A permanent
  lock requires clearing Instagram data or uninstalling the app to remove it.
- Control playback and open the action menu in the long video viewer.
  Resume a video where you left off when you expand it or return to the feed.
- Filter stories by type, hide promo cards between stories, show story
  mentions and poll vote counts, copy story links, and search the viewers of
  your own story.

### Profiles and search

- Exact follower, following and post counts.
- Square profile grids, a Saved tab on your profile, and profile grids
  without Reels.
- Track follows and unfollows with Profile analyzer. Stop a scan without
  losing your previous results.
- Jump to the Reel that opened a profile. Find Reel can load up to five
  more pages at a time.
- Choose what tapping Explore does, confirm refreshes, stop grid videos
  from playing automatically and hide search suggestions. Pick a default
  feed where Instagram offers Not personalized.
- A badge in your following list for people who don't follow you back.

### Interface and tools

- Pick the tabs in the navigation bar, their order, the tab Instagram opens
  on, and what holding each tab does. Add a Saved shortcut to the bar,
  or a Saved button to the Home and Inbox headers.
- Floating tab bar with an optional glass look.
- App icon, custom font and emoji font, AMOLED and Material You themes with
  your own Material You color, and the Classic Explore grid.
- Per-account settings, settings backup and restore, and Focus Lock, which
  blocks Reels and Explore for a time you set.
- Clone installs the patched app next to the official one.

The full list with descriptions is in Morphe Manager when you pick patches.

## Install

### Morphe Manager

spookd needs Morphe 2.12.0 or newer. Add spookd as a patch source in
[Morphe](https://morphe.software):

<a href="https://morphe.software/add-source?github=hawkff/spookd">
  <img src="docs/images/add-to-morphe.svg" alt="Add to Morphe" height="48">
</a>

Then patch Instagram:

1. Tap the Instagram icon in Morphe.
2. Download the original APKM file from APKMirror. Keep it whole, because
   Morphe patches the APKM file itself.
3. Wait for patching to finish, then install.

### Morphe CLI

```sh
java -jar cli.jar patch --patches patches.mpp input.apkm
```

### Clone

The Clone patch installs Instagram as a separate app with the package
`com.instagram.android.spookd` and the label `spookd Instagram`. A clone
patched with these defaults installs as a new app next to any older clone.
Export your settings in the old clone first, then import them in the new
one.

## Patches

[patches-list.json](patches-list.json) has the patches of the latest release.

## Building

Follow the [Morphe documentation](https://github.com/MorpheApp/morphe-documentation).

## Credits

spookd is based on [Piko](https://github.com/crimera/piko).

[Sparkle](https://github.com/efibalogh/sparkle-ig/releases/tag/v1.8.0)
inspired many of spookd's features and ideas.

Thank you to both projects.

## License

[![GNU GPLv3 Image](https://www.gnu.org/graphics/gplv3-127x51.png)](http://www.gnu.org/licenses/gpl-3.0.en.html)

spookd is free software. You can redistribute and modify it under the
[GNU General Public License v3](https://www.gnu.org/licenses/gpl.html) or
any later version.
