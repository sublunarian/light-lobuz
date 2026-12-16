# Lobuz

An unofficial Light Phone III tool for Qobuz: your favorites, playlists and
purchases, and the whole Qobuz catalogue.

It is built on [Amp](https://github.com/sublunarian/light-amp), is side-load
only and is not in Light's Tool Library.

<p align="center">
  <img src="docs/screenshots/lobuz-search.png" width="24%" alt="Searching Qobuz">
  <img src="docs/screenshots/lobuz-artist.png" width="24%" alt="An artist's page">
  <img src="docs/screenshots/lobuz-release.png" width="24%" alt="A release's page">
  <img src="docs/screenshots/lobuz-now-playing.png" width="24%" alt="Now playing">
</p>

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

On the computer:

1. On [dashboard.thelightphone.com](https://dashboard.thelightphone.com), go to
   Phone, choose your Light Phone, then Settings, and turn on Developer Mode.
2. Download the latest `lobuz-*.apk` from [Releases](../../releases).

On the phone:

3. Go to Settings → Developer and set External Tools to all tools. Without
   this, Lobuz won't show up, because Light hasn't signed it.
4. In the same menu, open Tool Manager and plug the phone into the computer.

On the computer:

5. Open the address the phone shows in a browser and enter its pairing code.
6. Choose Developer → Upload Tools and drop the APK onto the page.

On the phone:

7. Once the upload finishes, press Disconnect in the Tool Manager. Lobuz then
   appears in your tools. Open it and sign in to Qobuz.

To update, upload the new APK the same way, then disconnect. Don't uninstall
first: that deletes your downloads, sign-in and settings.

To uninstall, open the Tool Manager, choose Developer → Uninstall Tools and
enter `com.sublunar.lobuz`.

## Known issues

- When Qobuz's website is having trouble, signing in can show "502 Bad Gateway"
  or a login button that does nothing. Try again later.

## License

GPL-3.0, like Amp. See LICENSE and NOTICE.
