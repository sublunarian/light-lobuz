# Lobuz

An unofficial Light Phone III tool for Qobuz: your favorites, playlists and
purchases, and the whole Qobuz catalogue. Lobuz is in beta.

It is built on [Amp](https://github.com/sublunarian/light-amp), is side-load
only and is not in Light's Tool Library.

## Disclaimer

Lobuz is unofficial. It is not made, endorsed or supported by Qobuz or by
Light. This application uses the Qobuz API but is not certified by Qobuz.

Lobuz is beta software, provided as is, with no warranty of any kind. It may
have bugs and may stop working at any time. By installing or using it, you
accept all risk and all responsibility for its use.

Qobuz is a trademark of its owner.

## Features

- Search the Qobuz catalogue by artist, release, track or playlist.
- Artist pages with Most Popular, Latest Release, Critics' Pick and similar artists.
- Your favorites, playlists, purchases and followed artists and labels.
- Like, follow and edit playlists. Changes sync with Qobuz.
- Song radio, and Autoplay when the queue ends.
- Offline downloads.
- Cast to AirPlay and DLNA speakers.
- Synced lyrics from lrclib.net.
- Lossless playback in CD quality.

Full tracks need a Qobuz subscription. Without one, only 30-second previews play.

## Installing

Turn on Developer mode at
[dashboard.thelightphone.com](https://dashboard.thelightphone.com), then set
the phone's Settings → Developer to show all tools.

USB debugging needs to be on, in Android's own settings rather than LightOS's:
**Developer options → USB debugging**. Then take the APK from
[Releases](../../releases) and either drop it on
[Light Phone Manager](https://github.com/greghare/light-phone-manager), or:

```bash
adb install -r lobuz-*.apk
```

Open Lobuz and sign in to Qobuz.

To update, install the new APK the same way. Don't uninstall first: that
deletes your downloads, sign-in and settings.

Hold a song, album or playlist for its options. Settings is the gear at the top
of the Library page.

## Known issues

- When Qobuz's website is having trouble, signing in can show "502 Bad Gateway"
  or a login button that does nothing. Try again later.

## License

GPL-3.0, like Amp. See LICENSE and NOTICE.
