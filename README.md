# Lobuz

An unofficial Qobuz player for the Light Phone III, built on
[Amp](https://github.com/sublunarian/light-amp).

<p align="center"><sub>With artwork (default):</sub></p>
<p align="center">
  <img src="docs/screenshots/lobuz-now-playing.png" width="24%" alt="Now playing">
  <img src="docs/screenshots/lobuz-artist.png" width="24%" alt="An artist's page">
  <img src="docs/screenshots/lobuz-release.png" width="24%" alt="A release's page">
  <img src="docs/screenshots/lobuz-search.png" width="24%" alt="Searching Qobuz">
</p>
<p align="center"><sub>Without artwork (Settings → Artwork):</sub></p>
<p align="center">
  <img src="docs/screenshots/lobuz-now-playing-plain.png" width="24%" alt="Now playing, without artwork">
  <img src="docs/screenshots/lobuz-artist-plain.png" width="24%" alt="An artist's page, without artwork">
  <img src="docs/screenshots/lobuz-release-plain.png" width="24%" alt="A release's page, without artwork">
  <img src="docs/screenshots/lobuz-search-plain.png" width="24%" alt="Search results, without artwork">
</p>

## Disclaimer

Lobuz is not made, endorsed or supported by Qobuz or Light. It uses the Qobuz
API but is not certified by Qobuz. It is provided as is and may stop working at
any time.

## Features

- Search all of Qobuz, and browse artist, label, release and playlist pages.
- Your favorites, playlists and purchases, kept in sync with Qobuz.
- Song radio, and Autoplay when the queue ends.
- Synced lyrics.
- Cast to AirPlay and DLNA speakers.
- Lossless playback in CD quality.

Full tracks need a Qobuz subscription. Without one, only 30-second previews play.

## Installing

Lobuz isn't in Light's Tool Library. Install it from a computer with Light's
Tool Manager over USB.

On the computer:

1. On [dashboard.thelightphone.com](https://dashboard.thelightphone.com), go to
   Phone, choose your Light Phone, then Settings, and turn on Developer Mode.
2. Download the latest `lobuz-*.apk` from [Releases](../../releases).

On the phone:

3. Go to Settings → Developer and set External Tools to all tools, or Lobuz
   won't show up.
4. In the same menu, open Tool Manager and plug the phone into the computer.

On the computer:

5. Open the address the phone shows in a browser and enter its pairing code.
6. Choose Developer → Upload Tools and drop the APK onto the page.

On the phone:

7. When the upload finishes, press Disconnect. Open Lobuz from your tools and
   sign in to Qobuz.

To update, upload the new APK the same way, then disconnect. Don't uninstall
first: that deletes your sign-in and settings.

To uninstall, open the Tool Manager, choose Developer → Uninstall Tools and
enter `com.sublunar.lobuz`.

## Known issues

- When Qobuz's website is having trouble, signing in can show "502 Bad Gateway"
  or a login button that does nothing. Try again later.

## License

GPL-3.0, like Amp. See LICENSE and NOTICE.
