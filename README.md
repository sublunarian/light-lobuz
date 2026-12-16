# Lobuz

An unofficial Light Phone III tool for Qobuz: your favorites, playlists and
purchases, and the whole Qobuz catalogue.

It is built on [Amp](https://github.com/sublunarian/light-amp), is side-load
only and is not in Light's Tool Library.

## Disclaimer

Lobuz is unofficial. It is not made, endorsed or supported by Qobuz or by
Light. This application uses the Qobuz API but is not certified by Qobuz.

Lobuz is provided as is, with no warranty of any kind. It may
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

Hold a song, album or playlist for its options. Settings is the gear at the top
of the Library page.

## Installing

Lobuz isn't in Light's Tool Library. You install it with Light's Tool Manager,
using a computer and a USB cable.

1. On [dashboard.thelightphone.com](https://dashboard.thelightphone.com), go to
   Phone, choose your Light Phone, then Settings, and turn on Developer Mode.
2. On the phone, go to Settings → Developer and set External Tools to all
   tools. Without this, Lobuz won't show up, because Light hasn't signed it.
3. On the computer, download the latest `lobuz-*.apk` from
   [Releases](../../releases).
4. On the phone, open Settings → Developer → Tool Manager and plug the phone
   into the computer. Open the address the phone shows in the computer's
   browser, and enter the pairing code.
5. Choose Developer → Upload Tools and drop the APK onto the page.
6. Lobuz appears in your tools shortly after. Open it and sign in to Qobuz.

To update, upload the new APK the same way. Don't uninstall first: that deletes
your downloads, sign-in and settings.

To uninstall, open the Tool Manager, choose Developer → Uninstall Tools and
enter `com.sublunar.lobuz`.

## Known issues

- When Qobuz's website is having trouble, signing in can show "502 Bad Gateway"
  or a login button that does nothing. Try again later.

## License

GPL-3.0, like Amp. See LICENSE and NOTICE.
